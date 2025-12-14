package com.example.classconnect.teacherdashboard

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.admindashboard.addclass.ClassModel
import com.example.classconnect.models.SubjectModel
import com.example.classconnect.utils.SessionManager
import com.google.android.material.button.MaterialButton
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class TeacherDashboardActivity : AppCompatActivity() {

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
    private val auth: FirebaseAuth = FirebaseAuth.getInstance() // optional; don't sign-out admin unintentionally
    private lateinit var session: SessionManager

    // UI
    private lateinit var tvTeacherName: TextView
    private lateinit var tvTeacherUsername: TextView
    private lateinit var tvQualification: TextView
    private lateinit var tvAdminName: TextView
    private lateinit var tvInstitute: TextView
    private lateinit var btnChangePassword: MaterialButton
    private lateinit var rvClassList: RecyclerView
    private var btnLogoutIcon: ImageButton? = null
    private var btnLogoutFull: MaterialButton? = null

    // data
    private val classSummaries = ArrayList<ClassSummary>()
    private lateinit var adapter: ClassSummaryAdapter

    // firestore listener so we can remove it on destroy
    private var subjectsListener: ListenerRegistration? = null

    data class ClassSummary(
        val classModel: ClassModel,
        val subjects: List<SubjectModel>
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_teacher_dashboard)

        session = SessionManager(this)

        // ensure logged in as teacher
        if (!session.isLoggedIn() || session.getRole() != "teacher") {
            val i = Intent(this, com.example.classconnect.login_user.UserLoginActivity::class.java)
            i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(i)
            finish()
            return
        }

        // find views
        tvTeacherName = findViewById(R.id.tvTeacherName)
        tvTeacherUsername = findViewById(R.id.tvTeacherUsername)
        tvQualification = findViewById(R.id.tvQualification)
        tvAdminName = findViewById(R.id.tvAdminName)
        tvInstitute = findViewById(R.id.tvInstitute)
        btnChangePassword = findViewById(R.id.btnChangePassword)
        rvClassList = findViewById(R.id.rvClassList)

        // optional logout controls (may be present in layout)
        btnLogoutIcon = findViewById<ImageButton?>(R.id.btnLogout)


        // RecyclerView + adapter
        rvClassList.layoutManager = LinearLayoutManager(this)
        adapter = ClassSummaryAdapter(classSummaries) { summary ->
            val i = Intent(this, TeacherClassActivity::class.java)
            i.putExtra("classId", summary.classModel.id)
            i.putExtra("className", summary.classModel.name)
            i.putExtra("classSection", summary.classModel.section)
            // pass teacher username if needed by TeacherClassActivity
            i.putExtra("teacherUsername", session.getUsername())
            startActivity(i)
        }
        rvClassList.adapter = adapter

        // Populate profile fields from session immediately
        tvTeacherName.text = session.getName() ?: "Teacher"
        tvTeacherUsername.text = "Username: ${session.getUsername() ?: "N/A"}"

        // load profile (qualification & admin/institute)
        loadTeacherProfile()

        // wire change password
        btnChangePassword.setOnClickListener { showChangePasswordDialog() }

        // wire logout handlers
        btnLogoutIcon?.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Logout")
                .setMessage("Are you sure you want to logout?")
                .setPositiveButton("Logout") { _, _ -> doLogout() }
                .setNegativeButton("Cancel", null)
                .show()
        }
        btnLogoutFull?.setOnClickListener {
            doLogout()
        }

        // load assigned classes & subjects with listener
        loadAssignedClassesAndSubjects()
    }

    private fun loadTeacherProfile() {
        val username = session.getUsername() ?: return
        db.collection("Teachers").document(username).get()
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    val qual = doc.getString("qualification") ?: ""
                    tvQualification.text = if (qual.isNotEmpty()) "Qualification: $qual" else ""
                    val adminId = doc.getString("adminId")
                    if (!adminId.isNullOrEmpty()) loadAdminInfo(adminId)
                }
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Failed to load teacher profile: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun loadAdminInfo(adminId: String) {
        db.collection("Admins").document(adminId).get()
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    val adminName = doc.getString("adminName") ?: "Admin"
                    val institute = doc.getString("institute") ?: "Institute"
                    tvAdminName.text = "Admin: $adminName"
                    tvInstitute.text = institute // UI has bold styling in XML
                }
            }
            .addOnFailureListener {
                // non-critical
            }
    }

    /**
     * Loads Subjects assigned to this teacher and groups them by classId.
     * Keeps a snapshot listener so UI updates in realtime.
     */
    private fun loadAssignedClassesAndSubjects() {
        val username = session.getUsername() ?: return
        val adminId = session.getAdminId() ?: return

        // remove previous listener if any
        subjectsListener?.remove()

        subjectsListener = db.collection("Subjects")
            .whereEqualTo("assignedTeacherUsername", username)
            .whereEqualTo("adminId", adminId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Toast.makeText(this, "Failed to load subjects: ${err.message}", Toast.LENGTH_SHORT).show()
                    return@addSnapshotListener
                }

                // group subjects by classId
                val subjectsByClass = mutableMapOf<String, MutableList<SubjectModel>>()
                snap?.documents?.forEach { d ->
                    try {
                        val subj = d.toObject(SubjectModel::class.java)
                        if (subj != null) {
                            subj.id = d.id
                            val list = subjectsByClass.getOrPut(subj.classId) { mutableListOf() }
                            list.add(subj)
                        }
                    } catch (_: Exception) { /* ignore doc parse error */ }
                }

                // rebuild classSummaries
                classSummaries.clear()
                if (subjectsByClass.isEmpty()) {
                    // nothing assigned -> update adapter and show logout full button
                    runOnUiThread {
                        adapter.notifyDataSetChanged()
                        btnLogoutFull?.visibility = View.VISIBLE
                    }
                    return@addSnapshotListener
                }

                // hide full logout by default (we have classes)
                runOnUiThread { btnLogoutFull?.visibility = View.GONE }

                // fetch each class doc and add summary
                var remaining = subjectsByClass.size
                subjectsByClass.forEach { (classId, subjList) ->
                    db.collection("Classes").document(classId).get()
                        .addOnSuccessListener { cdoc ->
                            val cls = cdoc.toObject(ClassModel::class.java)
                            if (cls != null) {
                                cls.id = cdoc.id
                                classSummaries.add(ClassSummary(cls, subjList))
                            }
                        }
                        .addOnFailureListener {
                            // ignore missing class doc
                        }
                        .addOnCompleteListener {
                            remaining--
                            if (remaining <= 0) {
                                runOnUiThread {
                                    // sort optional
                                    classSummaries.sortBy { it.classModel.name }
                                    adapter.notifyDataSetChanged()
                                    // safety: if after fetch there are no classSummaries (all failed), show logout button
                                    btnLogoutFull?.visibility = if (classSummaries.isEmpty()) View.VISIBLE else View.GONE
                                }
                            }
                        }
                }
            }
    }

    private fun showChangePasswordDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_change_password, null)
        val etOld = view.findViewById<android.widget.EditText>(R.id.etOldPassword)
        val etNew = view.findViewById<android.widget.EditText>(R.id.etNewPassword)

        AlertDialog.Builder(this)
            .setTitle("Change Password")
            .setView(view)
            .setPositiveButton("Update") { _, _ ->
                val old = etOld.text.toString().trim()
                val nw = etNew.text.toString().trim()
                if (old.isEmpty() || nw.isEmpty()) {
                    Toast.makeText(this, "Fill both fields", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val username = session.getUsername() ?: return@setPositiveButton
                val teacherRef = db.collection("Teachers").document(username)
                teacherRef.get().addOnSuccessListener { doc ->
                    if (!doc.exists()) {
                        Toast.makeText(this, "Teacher record not found", Toast.LENGTH_SHORT).show()
                        return@addOnSuccessListener
                    }
                    val curr = doc.getString("password") ?: ""
                    if (curr != old) {
                        Toast.makeText(this, "Old password incorrect", Toast.LENGTH_SHORT).show()
                        return@addOnSuccessListener
                    }
                    teacherRef.update("password", nw)
                        .addOnSuccessListener { Toast.makeText(this, "Password updated", Toast.LENGTH_SHORT).show() }
                        .addOnFailureListener { e -> Toast.makeText(this, "Failed: ${e.message}", Toast.LENGTH_SHORT).show() }
                }.addOnFailureListener { e -> Toast.makeText(this, "Failed: ${e.message}", Toast.LENGTH_SHORT).show() }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Performs logout of the *teacher session only*:
     * - clears app SessionManager data
     * - does NOT call FirebaseAuth.signOut() because that would affect admin auth
     * - redirects to user login and clears activity stack
     */
    private fun doLogout() {
        session.clearSession()
        // If your app used FirebaseAuth for teachers as well, then call auth.signOut() here.
        val i = Intent(this, com.example.classconnect.login_user.UserLoginActivity::class.java)
        i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(i)
        finish()
    }

    override fun onBackPressed() {
        // move app to background instead of finishing activity (keeps session)
        moveTaskToBack(true)
    }

    override fun onDestroy() {
        super.onDestroy()
        subjectsListener?.remove()
    }
}

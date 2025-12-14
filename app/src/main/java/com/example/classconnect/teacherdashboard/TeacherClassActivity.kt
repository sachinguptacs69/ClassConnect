package com.example.classconnect.teacherdashboard

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.example.classconnect.R
import com.example.classconnect.login_user.UserLoginActivity
import com.example.classconnect.utils.SessionManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class TeacherClassActivity : AppCompatActivity() {

    private lateinit var tvTitle: TextView
    private lateinit var tvTeacherName: TextView
    private lateinit var tvTeacherEmail: TextView
    private lateinit var tvTeacherClass: TextView

    private lateinit var btnAttendance: CardView
    private lateinit var btnUploadNotes: CardView
    private lateinit var btnTimetable: CardView
    private lateinit var btnLogout: CardView

    private lateinit var session: SessionManager

    private var classId: String = ""
    private var className: String = ""
    private var classSection: String = ""
    private var teacherUsername: String = ""

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_teacher_class)

        session = SessionManager(this)

        // Bind views
        tvTitle = findViewById(R.id.tvTeacherDashboardTitle)
        tvTeacherName = findViewById(R.id.tvTeacherName)
        tvTeacherEmail = findViewById(R.id.tvTeacherEmail)
        tvTeacherClass = findViewById(R.id.tvTeacherClass)

        btnAttendance = findViewById(R.id.btnTeacherAttendance)
        btnUploadNotes = findViewById(R.id.btnTeacherUploadNotes)
        btnTimetable = findViewById(R.id.btnTeacherTimetable)
        btnLogout = findViewById(R.id.btnTeacherLogout)

        // Intent data
        classId = intent.getStringExtra("classId") ?: ""
        className = intent.getStringExtra("className") ?: ""
        classSection = intent.getStringExtra("classSection") ?: ""
        teacherUsername = intent.getStringExtra("teacherUsername") ?: session.getUsername().orEmpty()

        // Title
        tvTitle.text = if (className.isNotEmpty() || classSection.isNotEmpty()) {
            "$className - $classSection"
        } else {
            "Class"
        }

        // Attendance button
        btnAttendance.setOnClickListener {
            val i = Intent(this, TeacherAttendanceActivity::class.java)
            i.putExtra("classId", classId)
            i.putExtra("className", className)
            i.putExtra("classSection", classSection)
            i.putExtra("teacherUsername", teacherUsername)
            startActivity(i)
        }

        // ✅ Upload / Manage Notes — open TeacherNotesActivity with context
        btnUploadNotes.setOnClickListener {
            try {
                val intent = Intent(this, TeacherNotesActivity::class.java)
                // pass class/teacher context so teacher sees subjects related to this class quickly
                intent.putExtra("classId", classId)
                intent.putExtra("className", className)
                intent.putExtra("classSection", classSection)
                intent.putExtra("teacherUsername", teacherUsername)
                startActivity(intent)
            } catch (e: Exception) {
                // fallback - show toast
                Toast.makeText(this, "Notes screen not available.", Toast.LENGTH_SHORT).show()
            }
        }

        // Timetable button — open TeacherTimetableActivity with same context
        btnTimetable.setOnClickListener {
            try {
                val intent = Intent(this, TeacherTimetableActivity::class.java)
                intent.putExtra("classId", classId)
                intent.putExtra("className", className)
                intent.putExtra("classSection", classSection)
                intent.putExtra("teacherUsername", teacherUsername)
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this, "Timetable screen not available.", Toast.LENGTH_SHORT).show()
            }
        }

        // Logout button
        btnLogout.setOnClickListener {
            session.clearSession()
            val i = Intent(this, UserLoginActivity::class.java)
            i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(i)
            finish()
        }

        // Teacher info
        populateTeacherInfo()
    }

    private fun populateTeacherInfo() {
        if (teacherUsername.isEmpty()) {
            teacherUsername = session.getUsername().orEmpty()
        }

        if (teacherUsername.isEmpty()) {
            tvTeacherName.text = "Teacher"
            tvTeacherEmail.text = "Email: N/A"
            tvTeacherClass.text = "No class assigned"
            return
        }

        db.collection("Teachers").document(teacherUsername)
            .get()
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    val name = doc.getString("name") ?: teacherUsername
                    val email = doc.getString("email") ?: doc.getString("username") ?: ""
                    tvTeacherName.text = name
                    tvTeacherEmail.text = if (email.isNotEmpty()) "Email: $email" else "Email: N/A"

                    if (classId.isNotEmpty()) {
                        fetchClassNameAndShow(classId)
                    } else {
                        fetchAssignedClassesFromSubjects()
                    }
                } else {
                    tvTeacherName.text = teacherUsername
                    tvTeacherEmail.text = "Email: N/A"
                    fetchAssignedClassesFromSubjects()
                }
            }
            .addOnFailureListener {
                fetchAssignedClassesFromSubjects()
            }
    }

    private fun fetchClassNameAndShow(cid: String) {
        db.collection("Classes").document(cid).get()
            .addOnSuccessListener { cdoc ->
                if (cdoc.exists()) {
                    val cName = cdoc.getString("name") ?: "Class"
                    val cSection = cdoc.getString("section") ?: ""
                    tvTeacherClass.text = if (cSection.isNotEmpty()) "$cName - $cSection" else cName
                } else {
                    tvTeacherClass.text = "Class info unavailable"
                }
            }
            .addOnFailureListener {
                tvTeacherClass.text = "Class info unavailable"
            }
    }

    private fun fetchAssignedClassesFromSubjects() {
        val adminId = session.getAdminId().orEmpty()
        if (teacherUsername.isEmpty() || adminId.isEmpty()) {
            tvTeacherClass.text = "No class assigned"
            return
        }

        db.collection("Subjects")
            .whereEqualTo("assignedTeacherUsername", teacherUsername)
            .whereEqualTo("adminId", adminId)
            .get()
            .addOnSuccessListener { snap ->
                val classIds = snap.documents.mapNotNull { it.getString("classId") }.toSet()
                when (classIds.size) {
                    0 -> tvTeacherClass.text = "No class assigned"
                    1 -> fetchClassNameAndShow(classIds.first())
                    else -> tvTeacherClass.text = "Assigned to ${classIds.size} classes"
                }
            }
            .addOnFailureListener {
                tvTeacherClass.text = "Could not load assigned classes"
            }
    }
}

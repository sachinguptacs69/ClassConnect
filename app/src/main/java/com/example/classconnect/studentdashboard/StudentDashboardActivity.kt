package com.example.classconnect.studentdashboard

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.example.classconnect.R
import com.example.classconnect.login_user.UserLoginActivity
import com.example.classconnect.models.StudentModel
import com.example.classconnect.utils.SessionManager
import com.google.firebase.firestore.FirebaseFirestore

private const val TAG = "StudentDashboard"

class StudentDashboardActivity : AppCompatActivity() {

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
    private lateinit var session: SessionManager

    private lateinit var tvStudentName: TextView
    private lateinit var tvUsername: TextView
    private lateinit var tvRollNo: TextView
    private lateinit var tvClass: TextView
    private lateinit var tvDateOfRoll: TextView
    private lateinit var tvGender: TextView

    private lateinit var btnNotes: CardView
    private lateinit var btnTimetable: CardView
    private lateinit var btnAttendance: CardView
    private lateinit var btnChangePassword: CardView
    private lateinit var btnLogout: CardView

    private var studentUsername: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_student_dashboard)

        session = SessionManager(this)

        // Bind views
        tvStudentName = findViewById(R.id.tvStudentName)
        tvUsername = findViewById(R.id.tvUsername)
        tvRollNo = findViewById(R.id.tvRollNo)
        tvClass = findViewById(R.id.tvClass)
        tvDateOfRoll = findViewById(R.id.tvDateOfRoll)
        tvGender = findViewById(R.id.tvGender)

        btnNotes = findViewById(R.id.btnStudentNotes)
        btnTimetable = findViewById(R.id.btnStudentTimetable)
        btnAttendance = findViewById(R.id.btnStudentAttendance)
        btnChangePassword = findViewById(R.id.btnStudentChangePassword)
        btnLogout = findViewById(R.id.btnStudentLogout)

        // Resolve username
        studentUsername = intent.getStringExtra("username") ?: session.getUsername()

        if (studentUsername.isNullOrBlank()) {
            Toast.makeText(this, "Student identity unavailable. Please login again.", Toast.LENGTH_LONG).show()
            forceLogout()
            return
        }

        // Load profile data
        loadStudentInfo(studentUsername!!)

        // Open NotesActivity
        btnNotes.setOnClickListener {
            try {
                val intent = Intent(this, StudentNotesActivity::class.java)
                intent.putExtra("username", studentUsername)
                intent.putExtra("classId", session.getClassId())
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this, "Notes screen not available.", Toast.LENGTH_SHORT).show()
                Log.w(TAG, "StudentNotesActivity missing: ${e.message}")
            }
        }

        // Open TimetableActivity
        btnTimetable.setOnClickListener {
            try {
                val intent = Intent(this, StudentTimetableActivity::class.java)
                intent.putExtra("username", studentUsername)
                intent.putExtra("classId", session.getClassId())
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this, "Timetable screen not available.", Toast.LENGTH_SHORT).show()
                Log.w(TAG, "StudentTimetableActivity missing: ${e.message}")
            }
        }

        btnAttendance.setOnClickListener {
            try {
                val intent = Intent(this, StudentAttendanceActivity::class.java)
                intent.putExtra("username", studentUsername)
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this, "Attendance screen not available.", Toast.LENGTH_SHORT).show()
                Log.w(TAG, "StudentAttendanceActivity missing: ${e.message}")
            }
        }

        btnChangePassword.setOnClickListener {
            try {
                startActivity(Intent(this, ChangePasswordActivity::class.java))
            } catch (e: Exception) {
                Toast.makeText(this, "Change password screen not available.", Toast.LENGTH_SHORT).show()
                Log.w(TAG, "ChangePasswordActivity missing: ${e.message}")
            }
        }

        btnLogout.setOnClickListener {
            session.clearSession()
            val i = Intent(this, UserLoginActivity::class.java)
            i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(i)
            finish()
        }
    }

    private fun loadStudentInfo(username: String) {
        setLoadingState(true)
        db.collection("Students").document(username)
            .get()
            .addOnSuccessListener { doc ->
                setLoadingState(false)
                if (doc == null || !doc.exists()) {
                    Log.w(TAG, "Student doc not found for username=$username")
                    Toast.makeText(this, "Student record not found", Toast.LENGTH_LONG).show()
                    fillStudentDefaults(username)
                    return@addOnSuccessListener
                }

                try {
                    val s = doc.toObject(StudentModel::class.java)
                    if (s != null) {
                        fillStudentFieldsFromModel(s, username)
                        val cid = s.classId.ifBlank { null }
                        if (!cid.isNullOrEmpty()) fetchAndShowClassName(cid)
                        else tvClass.text = if (s.section.isNotBlank()) "Class : ${s.section}" else "Class : N/A"
                    } else {
                        fillStudentDefaults(username)
                    }
                } catch (ex: Exception) {
                    Log.e(TAG, "Error parsing student doc: ${ex.message}", ex)
                    fillStudentDefaults(username)
                }
            }
            .addOnFailureListener { e ->
                setLoadingState(false)
                Log.e(TAG, "Failed to fetch student doc: ${e.message}", e)
                fillStudentDefaults(username)
            }
    }

    private fun fillStudentFieldsFromModel(s: StudentModel, username: String) {
        val fullName = listOf(s.firstName, s.lastName).joinToString(" ").trim().ifEmpty { username }
        tvStudentName.text = "Student Name : $fullName"
        tvUsername.text = "Username : ${s.username.ifEmpty { username }}"
        tvRollNo.text = "Roll No : ${if (s.rollNo > 0) s.rollNo.toString() else "N/A"}"
        tvClass.text = if (s.section.isNotBlank()) "Class : ${s.section}" else "Class : Loading..."
        tvDateOfRoll.text = "Date of Roll : ${s.dob.ifBlank { "N/A" }}"
        tvGender.text = "Gender : ${s.gender.ifBlank { "N/A" }}"
    }

    private fun fetchAndShowClassName(classId: String) {
        db.collection("Classes").document(classId)
            .get()
            .addOnSuccessListener { doc ->
                if (doc != null && doc.exists()) {
                    val name = doc.getString("name") ?: ""
                    val section = doc.getString("section") ?: ""
                    val classText = when {
                        name.isNotBlank() && section.isNotBlank() -> "$name - $section"
                        name.isNotBlank() -> name
                        section.isNotBlank() -> section
                        else -> classId
                    }
                    tvClass.text = "Class : $classText"
                } else {
                    tvClass.text = "Class : $classId"
                }
            }
            .addOnFailureListener {
                tvClass.text = "Class : $classId"
            }
    }

    private fun fillStudentDefaults(username: String) {
        tvStudentName.text = "Student Name : $username"
        tvUsername.text = "Username : $username"
        tvRollNo.text = "Roll No : N/A"
        tvClass.text = "Class : N/A"
        tvDateOfRoll.text = "Date of Roll : N/A"
        tvGender.text = "Gender : N/A"
    }

    private fun setLoadingState(isLoading: Boolean) {
        val alpha = if (isLoading) 0.6f else 1.0f
        findViewById<View>(R.id.cardStudentInfo)?.alpha = alpha
        if (isLoading) {
            Toast.makeText(this, "Loading student info...", Toast.LENGTH_SHORT).show()
        }
    }

    private fun forceLogout() {
        session.clearSession()
        val i = Intent(this, UserLoginActivity::class.java)
        i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(i)
        finish()
    }
}

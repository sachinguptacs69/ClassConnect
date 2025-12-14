package com.example.classconnect.admindashboard

import android.content.Intent
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.example.classconnect.R
import com.example.classconnect.admindashboard.addclass.CreateClassActivity
import com.example.classconnect.adminlogin.LoginActivity
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class AdminDashboardActivity : AppCompatActivity() {

    private lateinit var tvAdminName: TextView
    private lateinit var tvAdminEmail: TextView
    private lateinit var tvAdminCollege: TextView

    private lateinit var cardCreateClass: CardView
    private lateinit var cardAssignTeacher: CardView
    private lateinit var cardAddStudent: CardView
    private lateinit var cardViewData: CardView
    private lateinit var cardExportAttendance: CardView
    private lateinit var btnLogout: Button

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.admin_dashboard)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        tvAdminName = findViewById(R.id.tvAdminName)
        tvAdminEmail = findViewById(R.id.tvAdminEmail)
        tvAdminCollege = findViewById(R.id.tvAdminCollege)

        cardCreateClass = findViewById(R.id.cardCreateClass)
        cardAssignTeacher = findViewById(R.id.cardAddTeacher)
        cardAddStudent = findViewById(R.id.cardAddStudent)
        cardViewData = findViewById(R.id.cardAddSuject)
        cardExportAttendance = findViewById(R.id.cardExportAttendance) // new
        btnLogout = findViewById(R.id.btnLogout)

        loadAdminProfile()

        cardCreateClass.setOnClickListener {
            startActivity(Intent(this, CreateClassActivity::class.java))
        }
        cardAssignTeacher.setOnClickListener {
            startActivity(Intent(this, AddTeacherActivity::class.java))
        }
        cardAddStudent.setOnClickListener {
            startActivity(Intent(this, AddStudentActivity::class.java))
        }
        cardViewData.setOnClickListener {
            startActivity(Intent(this, AddSubjectActivity::class.java))
        }

        // NEW: wire Export Attendance card
        cardExportAttendance.setOnClickListener {
            try {
                val i = Intent(this, AdminExportAttendanceActivity::class.java)
                startActivity(i)
            } catch (e: Exception) {
                Toast.makeText(this, "Export screen not available: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        btnLogout.setOnClickListener {
            auth.signOut()
            Toast.makeText(this, "Logged out successfully", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }

    private fun loadAdminProfile() {
        val user = auth.currentUser
        if (user != null) {
            tvAdminEmail.text = "Email: ${user.email ?: "Not Available"}"
            val uid = user.uid

            db.collection("Admins").document(uid).get()
                .addOnSuccessListener { document ->
                    if (document.exists()) {
                        val adminName = document.getString("adminName")
                        val instituteName = document.getString("institute")

                        tvAdminName.text = "Admin Name: ${adminName ?: "Unknown"}"
                        tvAdminCollege.text = "Institute: ${instituteName ?: "Not Assigned"}"
                    } else {
                        tvAdminName.text = "Admin Name: Unknown"
                        tvAdminCollege.text = "Institute: Not Assigned"
                    }
                }
                .addOnFailureListener {
                    Toast.makeText(
                        this,
                        "Failed to load profile: ${it.message}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
        } else {
            Toast.makeText(this, "No user logged in", Toast.LENGTH_SHORT).show()
        }
    }
}

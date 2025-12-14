package com.example.classconnect.login_user

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.classconnect.R
import com.example.classconnect.studentdashboard.StudentDashboardActivity
import com.example.classconnect.teacherdashboard.TeacherDashboardActivity
import com.example.classconnect.utils.SessionManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.firestore.FirebaseFirestore

class UserLoginActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var session: SessionManager

    private lateinit var etUsername: TextInputEditText
    private lateinit var etPassword: TextInputEditText
    private lateinit var btnLogin: MaterialButton
    private lateinit var tvLoginForAdmin: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_user_login)

        session = SessionManager(this)

        etUsername = findViewById(R.id.etUsernameUsr)
        etPassword = findViewById(R.id.etPasswordUsr)
        btnLogin = findViewById(R.id.btnLoginUsr)
        tvLoginForAdmin = findViewById(R.id.tvLoginForAdmin)

        btnLogin.setOnClickListener { attemptLogin() }

        tvLoginForAdmin.setOnClickListener {
            // open admin login
            startActivity(Intent(this, com.example.classconnect.adminlogin.LoginActivity::class.java))
        }
    }

    private fun attemptLogin() {
        val username = etUsername.text?.trim()?.toString() ?: ""
        val password = etPassword.text?.toString() ?: ""

        if (username.isEmpty()) {
            etUsername.error = "Enter username"
            etUsername.requestFocus()
            return
        }
        if (password.isEmpty()) {
            etPassword.error = "Enter password"
            etPassword.requestFocus()
            return
        }

        btnLogin.isEnabled = false
        btnLogin.text = "Please wait..."

        // 1) Check Students
        db.collection("Students").document(username).get()
            .addOnSuccessListener { studDoc ->
                if (studDoc.exists()) {
                    val savedPass = studDoc.getString("password") ?: ""
                    if (savedPass == password) {
                        // read profile fields
                        val first = studDoc.getString("firstName") ?: ""
                        val last = studDoc.getString("lastName") ?: ""
                        val fullName = (first + " " + last).trim()
                        val displayName = if (fullName.isNotEmpty()) fullName else username
                        val adminId = studDoc.getString("adminId") ?: ""
                        val classId = studDoc.getString("classId") ?: ""

                        // Save session including classId (new SessionManager signature)
                        session.saveStudentSession(username = username, name = displayName, adminId = adminId, classId = classId)

                        Toast.makeText(this, "Student login successful", Toast.LENGTH_SHORT).show()
                        val i = Intent(this, StudentDashboardActivity::class.java)
                        i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        startActivity(i)
                        finish()
                    } else {
                        Toast.makeText(this, "Invalid password", Toast.LENGTH_SHORT).show()
                    }
                    resetLoginButton()
                    return@addOnSuccessListener
                }

                // 2) Not a student -> check Teachers
                db.collection("Teachers").document(username).get()
                    .addOnSuccessListener { teachDoc ->
                        if (teachDoc.exists()) {
                            val savedPass = teachDoc.getString("password") ?: ""
                            if (savedPass == password) {
                                val name = teachDoc.getString("name") ?: username
                                val adminId = teachDoc.getString("adminId") ?: ""
                                session.saveTeacherSession(username, name, adminId)
                                Toast.makeText(this, "Teacher login successful", Toast.LENGTH_SHORT).show()
                                val i = Intent(this, TeacherDashboardActivity::class.java)
                                i.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                                startActivity(i)
                                finish()
                            } else {
                                Toast.makeText(this, "Invalid password", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(this, "User not found", Toast.LENGTH_SHORT).show()
                        }
                        resetLoginButton()
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "Login failed: ${e.message}", Toast.LENGTH_SHORT).show()
                        resetLoginButton()
                    }
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Login failed: ${e.message}", Toast.LENGTH_SHORT).show()
                resetLoginButton()
            }
    }

    private fun resetLoginButton() {
        btnLogin.isEnabled = true
        btnLogin.text = "LOGIN"
    }
}

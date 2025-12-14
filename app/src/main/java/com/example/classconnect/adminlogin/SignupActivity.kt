package com.example.classconnect.adminlogin

import android.content.Intent
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.example.classconnect.R
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

class SignupActivity : AppCompatActivity() {

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_signup)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        val etIName = findViewById<TextInputEditText>(R.id.etIName)
        val etAdminName = findViewById<TextInputEditText>(R.id.etAdminName)
        val etEmail = findViewById<TextInputEditText>(R.id.etEmail)
        val etPassword = findViewById<TextInputEditText>(R.id.etPassword)
        val etCPassword = findViewById<TextInputEditText>(R.id.etCPassword)
        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val tvLoginAdmin = findViewById<TextView>(R.id.tvLoginAdmin)

        // ---- Signup button ----
        btnLogin.setOnClickListener {
            val institute = etIName.text.toString().trim()
            val adminName = etAdminName.text.toString().trim()
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString().trim()
            val cPassword = etCPassword.text.toString().trim()

            // Validation
            if (institute.isEmpty() || adminName.isEmpty() || email.isEmpty() ||
                password.isEmpty() || cPassword.isEmpty()
            ) {
                Toast.makeText(this, "Please fill all fields", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (password.length < 6) {
                Toast.makeText(this, "Password must be at least 6 characters", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (password != cPassword) {
                Toast.makeText(this, "Passwords do not match", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            // Firebase Auth Signup
            auth.createUserWithEmailAndPassword(email, password)
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        val user = auth.currentUser
                        val uid = user?.uid

                        if (uid != null) {
                            val adminData = hashMapOf(
                                "institute" to institute,
                                "adminName" to adminName,
                                "email" to email,
                                "role" to "admin"
                            )

                            // Firestore write
                            db.collection("Admins").document(uid)
                                .set(adminData, SetOptions.merge())
                                .addOnSuccessListener {
                                    user.sendEmailVerification()
                                        .addOnSuccessListener {
                                            Toast.makeText(
                                                this,
                                                "Verification email sent! Please verify and login.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                            auth.signOut()
                                            startActivity(Intent(this, LoginActivity::class.java))
                                            finish()
                                        }
                                        .addOnFailureListener {
                                            Toast.makeText(
                                                this,
                                                "Failed to send verification email",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                            auth.signOut()
                                        }
                                }
                                .addOnFailureListener {
                                    Toast.makeText(
                                        this,
                                        "Failed to save admin data",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                        }
                    } else {
                        val errorMessage = task.exception?.message ?: "Unknown error"
                        Toast.makeText(
                            this,
                            "Signup Failed: $errorMessage",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
        }

        // ---- Already have account? Login ----
        tvLoginAdmin.setOnClickListener {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
        }
    }
}

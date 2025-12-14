package com.example.classconnect.studentdashboard

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.classconnect.R
import com.example.classconnect.utils.SessionManager
import com.google.android.material.textfield.TextInputEditText
import com.google.firebase.firestore.FirebaseFirestore

private const val TAG = "ChangePasswordCustom"

class ChangePasswordActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var session: SessionManager

    private lateinit var etCurrent: TextInputEditText
    private lateinit var etNew: TextInputEditText
    private lateinit var etConfirm: TextInputEditText
    private lateinit var btnChange: Button
    private lateinit var progress: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_change_password) // layout name above

        session = SessionManager(this)

        etCurrent = findViewById(R.id.etCurrentPassword)
        etNew = findViewById(R.id.etNewPassword)
        etConfirm = findViewById(R.id.etConfirmPassword)
        btnChange = findViewById(R.id.btnChange)
        progress = findViewById(R.id.progress)

        btnChange.setOnClickListener { attemptChangePassword() }
    }

    private fun attemptChangePassword() {
        val username = session.getUsername()
        val role = session.getRole() ?: "student" // fallback

        if (username.isNullOrBlank()) {
            Toast.makeText(this, "No logged-in user found", Toast.LENGTH_SHORT).show()
            return
        }

        val current = etCurrent.text?.toString()?.trim() ?: ""
        val newPw = etNew.text?.toString()?.trim() ?: ""
        val confirm = etConfirm.text?.toString()?.trim() ?: ""

        if (newPw.length < 6) {
            etNew.error = "Password must be at least 6 characters"
            return
        }
        if (newPw != confirm) {
            etConfirm.error = "Passwords do not match"
            return
        }

        setLoading(true)

        // choose collection based on role (admin usually uses different flow; handle common ones)
        val collection = when (role.lowercase()) {
            "teacher" -> "Teachers"
            "student" -> "Students"
            "admin" -> "Admins" // if you store admins differently
            else -> "Students"
        }

        val docRef = db.collection(collection).document(username)
        docRef.get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) {
                    setLoading(false)
                    Toast.makeText(this, "User record not found", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }

                val savedPass = doc.getString("password") ?: ""
                if (savedPass != current) {
                    setLoading(false)
                    Toast.makeText(this, "Current password is incorrect", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }

                // update password field
                docRef.update("password", newPw)
                    .addOnSuccessListener {
                        setLoading(false)
                        Toast.makeText(this, "Password changed successfully", Toast.LENGTH_LONG).show()
                        finish()
                    }
                    .addOnFailureListener { e ->
                        setLoading(false)
                        Log.e(TAG, "Failed to update password: ${e.message}", e)
                        Toast.makeText(this, "Failed to change password: ${e.message}", Toast.LENGTH_LONG).show()
                    }
            }
            .addOnFailureListener { e ->
                setLoading(false)
                Log.e(TAG, "Failed to fetch user doc: ${e.message}", e)
                Toast.makeText(this, "Failed to verify user: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    private fun setLoading(loading: Boolean) {
        progress.visibility = if (loading) View.VISIBLE else View.GONE
        btnChange.isEnabled = !loading
    }
}

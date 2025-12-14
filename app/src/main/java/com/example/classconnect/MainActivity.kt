package com.example.classconnect

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.classconnect.admindashboard.AdminDashboardActivity
import com.example.classconnect.login_user.UserLoginActivity
import com.example.classconnect.teacherdashboard.TeacherDashboardActivity
import com.example.classconnect.utils.SessionManager

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val session = SessionManager(this)
        if (session.isLoggedIn()) {
            when (session.getRole()) {
                "admin" -> startActivity(Intent(this, AdminDashboardActivity::class.java))
                "teacher" -> startActivity(Intent(this, TeacherDashboardActivity::class.java))
                "student" -> startActivity(Intent(this, com.example.classconnect.studentdashboard.StudentDashboardActivity::class.java))
                else -> startActivity(Intent(this, UserLoginActivity::class.java))
            }
        } else {
            startActivity(Intent(this, UserLoginActivity::class.java))
        }
        finish()
    }
}

package com.example.classconnect.utils

import android.content.Context
import android.content.SharedPreferences

class SessionManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("classconnect_session", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_IS_LOGGED_IN = "is_logged_in"
        private const val KEY_ROLE = "role"             // "admin" / "teacher" / "student"
        private const val KEY_USERNAME = "username"     // username/doc-id or uid for admin
        private const val KEY_NAME = "name"             // display name
        private const val KEY_ADMIN_ID = "admin_id"     // owner admin uid (if applicable)
        private const val KEY_CLASS_ID = "class_id"     // for student only
    }

    // base method
    fun saveSession(role: String, username: String?, name: String?, adminId: String?, classId: String? = null) {
        prefs.edit().apply {
            putBoolean(KEY_IS_LOGGED_IN, true)
            putString(KEY_ROLE, role)
            putString(KEY_USERNAME, username)
            putString(KEY_NAME, name)
            putString(KEY_ADMIN_ID, adminId)
            if (!classId.isNullOrEmpty()) putString(KEY_CLASS_ID, classId)
            apply()
        }
    }

    // helpers for clarity
    fun saveAdminSession(uid: String, name: String) {
        saveSession("admin", uid, name, uid, null)
    }

    fun saveTeacherSession(username: String, name: String, adminId: String?) {
        saveSession("teacher", username, name, adminId, null)
    }

    fun saveStudentSession(username: String, name: String, adminId: String?, classId: String?) {
        saveSession("student", username, name, adminId, classId)
    }

    // getters with defaults (non-null)
    fun isLoggedIn(): Boolean = prefs.getBoolean(KEY_IS_LOGGED_IN, false)
    fun getRole(): String = prefs.getString(KEY_ROLE, "") ?: ""
    fun getUsername(): String = prefs.getString(KEY_USERNAME, "") ?: ""
    fun getName(): String = prefs.getString(KEY_NAME, "") ?: ""
    fun getAdminId(): String = prefs.getString(KEY_ADMIN_ID, "") ?: ""
    fun getClassId(): String = prefs.getString(KEY_CLASS_ID, "") ?: ""   // ✅ NEW

    // role helpers
    fun isAdmin(): Boolean = getRole() == "admin"
    fun isTeacher(): Boolean = getRole() == "teacher"
    fun isStudent(): Boolean = getRole() == "student"

    // combined info
    data class UserInfo(
        val role: String,
        val username: String,
        val name: String,
        val adminId: String,
        val classId: String
    )
    fun getUserInfo(): UserInfo {
        return UserInfo(
            getRole(),
            getUsername(),
            getName(),
            getAdminId(),
            getClassId()
        )
    }

    // clear session
    fun clearSession() {
        prefs.edit().clear().apply()
    }
}

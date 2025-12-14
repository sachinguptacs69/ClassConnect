package com.example.classconnect.models

data class StudentModel(
    var firstName: String = "",
    var lastName: String = "",
    var fatherName: String = "",
    var rollNo: Int = 0,
    var dob: String = "",
    var gender: String = "",
    var classId: String = "",
    var section: String = "",
    var username: String = "",
    var password: String = "",
    var adminId: String = "",
    // NEW: Variable to track attendance status in the UI
    var attendanceStatus: Boolean = false
)
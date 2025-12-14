package com.example.classconnect.models

data class TeacherModel(
    var name: String = "",
    var qualification: String = "",
    var username: String = "",
    var password: String = "",
    var adminId: String = ""   // 👈 new field
)

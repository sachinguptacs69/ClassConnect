package com.example.classconnect.admindashboard.addclass

import com.example.classconnect.models.SubjectModel

data class ClassModel(
    var id: String = "",
    var name: String = "",
    var section: String = "",
    var branch: String = "",
    var adminId: String = "",
    var subjects: List<SubjectModel> = emptyList(),
    var students: List<Map<String, Any>> = emptyList()   // NEW: student references summary array
)

package com.example.classconnect.models

data class SubjectModel(
    var id: String = "",
    var subjectName: String = "",
    var classId: String = "",                 // optional but helpful
    var section: String = "",
    var assignedTeacherUsername: String = "", // teacher username (doc id)
    var assignedTeacherName: String = "",     // readable name
    var adminId: String = ""                  // owner admin uid
)

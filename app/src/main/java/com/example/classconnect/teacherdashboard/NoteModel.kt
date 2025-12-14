package com.example.classconnect.models

import com.google.firebase.Timestamp

data class NoteModel(
    var id: String = "",
    var adminId: String = "",
    var classId: String = "",
    var className: String = "",
    var subjectId: String = "",
    var subjectName: String = "",
    var uploadedByUsername: String = "",
    var uploadedByName: String = "",
    var fileUrl: String = "",
    var storagePath: String = "",   // NEW: path in Firebase Storage (e.g. "notes/adminId/.../file")
    var fileName: String = "",
    var fileType: String = "", // e.g. "application/pdf" or "image/jpeg"
    var createdAt: Timestamp? = null
)

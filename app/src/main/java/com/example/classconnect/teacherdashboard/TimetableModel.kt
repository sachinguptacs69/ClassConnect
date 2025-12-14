package com.example.classconnect.models

import com.google.firebase.Timestamp

data class TimetableModel(
    var id: String = "",
    var adminId: String = "",
    var classId: String = "",
    var className: String = "",
    var uploadedByUsername: String = "",
    var uploadedByName: String = "",
    var fileUrl: String = "",
    var storagePath: String = "",
    var fileName: String = "",
    var fileType: String = "", // e.g. "application/pdf" or "image/jpeg"
    var timetableType: String = "", // "regular" | "internal" | "external"
    var createdAt: Timestamp? = null
)

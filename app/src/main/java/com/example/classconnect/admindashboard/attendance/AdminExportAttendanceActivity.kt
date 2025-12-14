package com.example.classconnect.admindashboard

import android.app.DatePickerDialog
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.example.classconnect.R
import com.example.classconnect.admindashboard.addclass.ClassModel
import com.example.classconnect.models.SubjectModel
import com.example.classconnect.utils.SessionManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import jxl.Workbook
import jxl.write.Label
import jxl.write.Number
import jxl.write.WritableCellFormat
import jxl.write.WritableFont
import jxl.write.WritableSheet
import jxl.write.WritableWorkbook
import java.text.SimpleDateFormat
import java.util.*
import kotlin.collections.ArrayList
import kotlin.collections.HashMap

private const val TAG = "AdminExportAttendance"

class AdminExportAttendanceActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private lateinit var sm: SessionManager

    private lateinit var spClass: Spinner
    private lateinit var btnStartDate: Button
    private lateinit var btnEndDate: Button
    private lateinit var btnExport: Button
    private lateinit var prog: ProgressBar

    // local caches
    private val classes = ArrayList<ClassModel>()
    private var classIdSelected: String = ""

    // date selection
    private var startDateMillis: Long? = null
    private var endDateMillis: Long? = null
    private val displayDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    private val sessionDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())

    // pending data to write after user selects file location
    private var pendingStudents: List<StudentRow>? = null
    private var pendingSubjects: List<SubjectModel>? = null
    private var pendingPresentCounts: Map<String, Map<String, Int>>? = null
    private var pendingSubjectTotals: Map<String, Int>? = null
    private var pendingClassDisplay: String? = null

    // SAF create doc launcher for .xls
    private val createFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.ms-excel")
    ) { uri: Uri? ->
        if (uri == null) {
            Toast.makeText(this, "Save cancelled", Toast.LENGTH_SHORT).show()
            prog.visibility = View.GONE
            btnExport.isEnabled = true
            return@registerForActivityResult
        }
        // write using pending data
        val students = pendingStudents
        val subjects = pendingSubjects
        val presentCounts = pendingPresentCounts
        val subjectTotals = pendingSubjectTotals
        val classDisplay = pendingClassDisplay
        if (students == null || subjects == null || presentCounts == null || subjectTotals == null || classDisplay == null) {
            Toast.makeText(this, "No data to export", Toast.LENGTH_SHORT).show()
            prog.visibility = View.GONE
            btnExport.isEnabled = true
            return@registerForActivityResult
        }
        buildAndWriteXlsToUri(uri, students, subjects, presentCounts, subjectTotals, classDisplay)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin_export_attendance)

        sm = SessionManager(this)

        spClass = findViewById(R.id.spExportClass)
        btnStartDate = findViewById(R.id.btnStartDate)
        btnEndDate = findViewById(R.id.btnEndDate)
        btnExport = findViewById(R.id.btnExport)
        prog = findViewById(R.id.progExport)

        btnStartDate.setOnClickListener { pickDate(true) }
        btnEndDate.setOnClickListener { pickDate(false) }
        btnExport.setOnClickListener {
            if (classIdSelected.isBlank()) {
                Toast.makeText(this, "Select a class first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            generateExcelAndAskSave()
        }

        loadClasses()
    }

    private fun loadClasses() {
        var adminId = sm.getAdminId().orEmpty().trim()
        Log.d(TAG, "loadClasses: SessionManager adminId='$adminId'")

        if (adminId.isBlank()) {
            val authUid = auth.currentUser?.uid.orEmpty().trim()
            Log.d(TAG, "loadClasses: SessionManager adminId blank, FirebaseAuth uid='$authUid'")
            if (authUid.isNotBlank()) adminId = authUid
        }

        if (adminId.isBlank()) {
            Toast.makeText(this, "Admin ID not found in session or auth. Please login again.", Toast.LENGTH_LONG).show()
            spClass.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("No classes"))
            classIdSelected = ""
            Log.w(TAG, "Admin id blank — cannot query Classes collection.")
            return
        }

        db.collection("Classes")
            .whereEqualTo("adminId", adminId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.e(TAG, "loadClasses listener error: ${err.message}", err)
                    Toast.makeText(this, "Failed to load classes: ${err.message}", Toast.LENGTH_LONG).show()
                    spClass.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("Load failed"))
                    classIdSelected = ""
                    return@addSnapshotListener
                }

                if (snap == null) {
                    Log.w(TAG, "loadClasses: snapshot is null")
                    spClass.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("No classes"))
                    classIdSelected = ""
                    return@addSnapshotListener
                }

                classes.clear()
                for (doc in snap.documents) {
                    try {
                        val cid = doc.id
                        val name = doc.getString("name") ?: ""
                        val section = doc.getString("section") ?: ""
                        classes.add(ClassModel(id = cid, name = name, section = section))
                    } catch (ex: Exception) {
                        Log.w(TAG, "Skipping malformed class doc ${doc.id}: ${ex.message}")
                    }
                }

                runOnUiThread {
                    if (classes.isEmpty()) {
                        Log.d(TAG, "No classes found for admin")
                        spClass.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("No classes"))
                        classIdSelected = ""
                        Toast.makeText(this, "No classes found for this admin.", Toast.LENGTH_SHORT).show()
                    } else {
                        val display = classes.map { "${it.name} - ${it.section}" }
                        spClass.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, display)
                        spClass.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                                try {
                                    val selected = classes[pos]
                                    classIdSelected = selected.id
                                    Log.d(TAG, "Class selected: id=${selected.id}, display=${selected.name} - ${selected.section}")
                                } catch (ex: Exception) {
                                    Log.w(TAG, "onItemSelected error: ${ex.message}", ex)
                                }
                            }
                            override fun onNothingSelected(parent: AdapterView<*>?) {}
                        }
                        classIdSelected = classes[0].id
                        Log.d(TAG, "Default class selected: $classIdSelected")
                    }
                }
            }
    }

    private fun pickDate(isStart: Boolean) {
        val cal = Calendar.getInstance()
        val dlg = DatePickerDialog(this, { _, y, m, d ->
            val c = Calendar.getInstance()
            c.set(y, m, d, if (isStart) 0 else 23, if (isStart) 0 else 59, if (isStart) 0 else 59)
            c.set(Calendar.MILLISECOND, 0)
            if (isStart) {
                startDateMillis = c.timeInMillis
                btnStartDate.text = "Start: ${displayDateFormat.format(Date(c.timeInMillis))}"
            } else {
                endDateMillis = c.timeInMillis
                btnEndDate.text = "End: ${displayDateFormat.format(Date(c.timeInMillis))}"
            }
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH))
        dlg.show()
    }

    private fun generateExcelAndAskSave() {
        prog.visibility = View.VISIBLE
        btnExport.isEnabled = false

        // Step 1: Load students
        db.collection("Students").whereEqualTo("classId", classIdSelected).get()
            .addOnSuccessListener { sSnap ->
                val students = sSnap.documents.map { sd ->
                    val username = sd.id
                    val first = sd.getString("firstName") ?: ""
                    val last = sd.getString("lastName") ?: ""
                    val roll = sd.getLong("rollNo")?.toInt() ?: sd.getString("rollNo")?.toIntOrNull() ?: 0
                    StudentRow(username, "$first $last".trim(), roll)
                }

                // Step 2: subjects
                val adminId = sm.getAdminId().orEmpty().ifBlank { auth.currentUser?.uid.orEmpty() }
                db.collection("Subjects").whereEqualTo("classId", classIdSelected).whereEqualTo("adminId", adminId).get()
                    .addOnSuccessListener { subjSnap ->
                        val subjects = subjSnap.documents.mapNotNull { d -> d.toObject(SubjectModel::class.java)?.apply { id = d.id } }

                        // Step 3: sessions
                        db.collection("AttendanceSessions").whereEqualTo("classId", classIdSelected).whereEqualTo("adminId", adminId).get()
                            .addOnSuccessListener { sessSnap ->
                                val sessionsAll = sessSnap.documents.map { d ->
                                    val id = d.id
                                    val sid = d.getString("subjectId") ?: ""
                                    val createdTs = d.getTimestamp("createdAt")
                                    val createdMillis = createdTs?.seconds?.times(1000L) ?: 0L
                                    AttendanceSessionBrief(id, sid, createdMillis)
                                }

                                val filteredSessions = sessionsAll.filter { s ->
                                    val okStart = startDateMillis?.let { s.createdMillis >= it } ?: true
                                    val okEnd = endDateMillis?.let { s.createdMillis <= it } ?: true
                                    okStart && okEnd
                                }

                                val sessionsBySubject = HashMap<String, MutableList<AttendanceSessionBrief>>()
                                filteredSessions.forEach { s -> sessionsBySubject.computeIfAbsent(s.subjectId) { ArrayList() }.add(s) }

                                // compute classDisplay to pass into Excel
                                val classDisplay = classes.find { it.id == classIdSelected }?.let { "${it.name} - ${it.section}" } ?: ""

                                fetchAllPresentListsForExcel(sessionsBySubject, students, subjects, classDisplay)
                            }
                            .addOnFailureListener { e ->
                                prog.visibility = View.GONE; btnExport.isEnabled = true
                                Toast.makeText(this, "Failed to load sessions: ${e.message}", Toast.LENGTH_LONG).show()
                                Log.e(TAG, "load sessions fail", e)
                            }
                    }
                    .addOnFailureListener { e ->
                        prog.visibility = View.GONE; btnExport.isEnabled = true
                        Toast.makeText(this, "Failed to load subjects: ${e.message}", Toast.LENGTH_LONG).show()
                        Log.e(TAG, "load subjects fail", e)
                    }
            }
            .addOnFailureListener { e ->
                prog.visibility = View.GONE; btnExport.isEnabled = true
                Toast.makeText(this, "Failed to load students: ${e.message}", Toast.LENGTH_LONG).show()
                Log.e(TAG, "load students fail", e)
            }
    }

    // internal models
    data class StudentRow(val username: String, val displayName: String, val roll: Int)
    data class AttendanceSessionBrief(val id: String, val subjectId: String, val createdMillis: Long)

    private fun fetchAllPresentListsForExcel(
        sessionsBySubject: Map<String, List<AttendanceSessionBrief>>,
        students: List<StudentRow>,
        subjects: List<SubjectModel>,
        classDisplay: String
    ) {
        val allSessionIds = sessionsBySubject.values.flatten().map { it.id }

        // presentCounts: student -> (subject -> count)
        val presentCounts = HashMap<String, HashMap<String, Int>>()
        // presentDates: student -> (subject -> list of date strings)  (not used in Excel but computed if needed)
        val presentDates = HashMap<String, HashMap<String, MutableList<String>>>()
        students.forEach {
            presentCounts[it.username] = HashMap()
            presentDates[it.username] = HashMap()
        }

        val subjectTotals = HashMap<String, Int>()
        subjects.forEach { subjectTotals[it.id] = sessionsBySubject[it.id]?.size ?: 0 }

        if (allSessionIds.isEmpty()) {
            // directly prepare workbook by setting pending variables and launch SAF
            pendingStudents = students
            pendingSubjects = subjects
            pendingPresentCounts = presentCounts
            pendingSubjectTotals = subjectTotals
            pendingClassDisplay = classDisplay
            pendingLaunchSave()
            return
        }

        // pre-build sessionId->createdMillis and map session->subjectId for quick lookup
        val sessionCreatedMap = HashMap<String, Long>()
        val sessionToSubject = HashMap<String, String>()
        sessionsBySubject.forEach { (subj, list) ->
            list.forEach { s ->
                sessionCreatedMap[s.id] = s.createdMillis
                sessionToSubject[s.id] = subj
            }
        }

        var pending = allSessionIds.size
        for (sid in allSessionIds) {
            db.collection("AttendanceSessions").document(sid).collection("present").get()
                .addOnSuccessListener { pSnap ->
                    val createdMillis = sessionCreatedMap[sid] ?: 0L
                    val dateStr = try {
                        sessionDateFormat.format(Date(createdMillis))
                    } catch (ex: Exception) {
                        ""
                    }

                    pSnap.documents.forEach { pd ->
                        val uname = pd.getString("username") ?: pd.id
                        val subjId = sessionToSubject[sid]
                        if (subjId == null) return@forEach
                        // increment count
                        val sMap = presentCounts.getOrPut(uname) { HashMap() }
                        sMap[subjId] = (sMap[subjId] ?: 0) + 1
                        // append date (optional)
                        val dMap = presentDates.getOrPut(uname) { HashMap() }
                        val lst = dMap.getOrPut(subjId) { ArrayList() }
                        if (dateStr.isNotBlank() && !lst.contains(dateStr)) lst.add(dateStr)
                    }

                    pending--
                    if (pending <= 0) {
                        // after all reads complete, sort dates lists if needed
                        for ((_, subjMap) in presentDates) {
                            subjMap.values.forEach { it.sortBy { ds -> parseDateForSort(ds) } }
                        }
                        // save pending and launch SAF
                        pendingStudents = students
                        pendingSubjects = subjects
                        pendingPresentCounts = presentCounts
                        pendingSubjectTotals = subjectTotals
                        pendingClassDisplay = classDisplay
                        pendingLaunchSave()
                    }
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "failed read present for session $sid: ${e.message}", e)
                    pending--
                    if (pending <= 0) {
                        pendingStudents = students
                        pendingSubjects = subjects
                        pendingPresentCounts = presentCounts
                        pendingSubjectTotals = subjectTotals
                        pendingClassDisplay = classDisplay
                        pendingLaunchSave()
                    }
                }
        }
    }

    private fun pendingLaunchSave() {
        // trigger SAF CreateDocument for .xls - filename default
        val fileName = "attendance_${classIdSelected}_${System.currentTimeMillis()}.xls"
        createFileLauncher.launch(fileName)
    }

    private fun parseDateForSort(ds: String): Long {
        return try {
            val d = sessionDateFormat.parse(ds)
            d?.time ?: 0L
        } catch (ex: Exception) {
            0L
        }
    }

    // Build and write .xls using JExcelAPI
    private fun buildAndWriteXlsToUri(
        uri: Uri,
        students: List<StudentRow>,
        subjects: List<SubjectModel>,
        presentCounts: Map<String, Map<String, Int>>,
        subjectTotals: Map<String, Int>,
        classDisplay: String
    ) {
        prog.visibility = View.VISIBLE
        try {
            contentResolver.openOutputStream(uri)?.use { out ->
                val workbook: WritableWorkbook = Workbook.createWorkbook(out)
                val sheet: WritableSheet = workbook.createSheet("Attendance", 0)

                // Styles
                val boldFont = WritableFont(WritableFont.ARIAL, 10, WritableFont.BOLD)
                val boldFormat = WritableCellFormat(boldFont)

                // Row indexes: keep simple
                var row = 0
                // Row 0: Class name
                sheet.addCell(Label(0, row, "Class: $classDisplay", boldFormat))
                row++

                // Row 1: Date Range
                val startText = startDateMillis?.let { displayDateFormat.format(Date(it)) } ?: "ALL"
                val endText = endDateMillis?.let { displayDateFormat.format(Date(it)) } ?: "ALL"
                sheet.addCell(Label(0, row, "Date Range: $startText to $endText"))
                row++

                // Row 2: Subject headers
                var col = 0
                sheet.addCell(Label(col++, row, "Name", boldFormat))
                sheet.addCell(Label(col++, row, "Roll", boldFormat))
                for (s in subjects) {
                    sheet.addCell(Label(col++, row, s.subjectName, boldFormat))
                    sheet.addCell(Label(col++, row, "", boldFormat)) // paired empty header to make two columns
                }
                sheet.addCell(Label(col++, row, "Overall Present %", boldFormat))
                sheet.addCell(Label(col, row, "Overall Absent %", boldFormat))
                row++

                // Row 3: subheaders
                col = 0
                sheet.addCell(Label(col++, row, ""))
                sheet.addCell(Label(col++, row, ""))
                for (s in subjects) {
                    sheet.addCell(Label(col++, row, "Present Count", boldFormat))
                    sheet.addCell(Label(col++, row, "Absent Count", boldFormat))
                }
                sheet.addCell(Label(col++, row, ""))
                sheet.addCell(Label(col, row, ""))
                row++

                // Data rows
                for (st in students) {
                    col = 0
                    sheet.addCell(Label(col++, row, st.displayName))
                    sheet.addCell(Number(col++, row, st.roll.toDouble()))

                    var sumPresent = 0
                    var sumSessions = 0

                    for (s in subjects) {
                        val subjTotal = subjectTotals[s.id] ?: 0
                        val studentMap = presentCounts[st.username] ?: emptyMap()
                        val pcount = studentMap[s.id] ?: 0
                        val acount = (subjTotal - pcount).coerceAtLeast(0)

                        sheet.addCell(Number(col++, row, pcount.toDouble()))
                        sheet.addCell(Number(col++, row, acount.toDouble()))

                        sumPresent += pcount
                        sumSessions += subjTotal
                    }

                    val overallPresentPercent = if (sumSessions == 0) 0.0 else (sumPresent.toDouble() * 100.0 / sumSessions.toDouble())
                    val overallAbsentPercent = 100.0 - overallPresentPercent

                    sheet.addCell(Number(col++, row, String.format(Locale.getDefault(), "%.2f", overallPresentPercent).toDouble()))
                    sheet.addCell(Number(col, row, String.format(Locale.getDefault(), "%.2f", overallAbsentPercent).toDouble()))
                    row++
                }

                workbook.write()
                workbook.close()
            }

            Toast.makeText(this, "Excel (.xls) exported successfully", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Log.e(TAG, "write xls failed", e)
            Toast.makeText(this, "Failed to export .xls: ${e.message}", Toast.LENGTH_LONG).show()
        } finally {
            prog.visibility = View.GONE
            btnExport.isEnabled = true
            // clear pending
            pendingStudents = null
            pendingSubjects = null
            pendingPresentCounts = null
            pendingSubjectTotals = null
            pendingClassDisplay = null
        }
    }
}

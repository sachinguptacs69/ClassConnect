package com.example.classconnect.teacherdashboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.admindashboard.addclass.ClassModel
import com.example.classconnect.models.SubjectModel
import com.example.classconnect.utils.SessionManager
import com.google.android.gms.location.LocationServices
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.text.SimpleDateFormat
import java.util.*
import kotlin.random.Random

private const val TAG = "TeacherAttendance"

class TeacherAttendanceActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var sm: SessionManager

    // header
    private lateinit var tvHeaderClass: TextView
    private lateinit var tvHeaderTeacher: TextView
    private lateinit var tvHeaderSubject: TextView
    private lateinit var tvHeaderTotal: TextView
    private lateinit var tvOverallPercent: TextView

    // inputs
    private lateinit var etOtpLength: EditText
    private lateinit var etRadius: EditText
    private lateinit var etValidity: EditText
    private lateinit var btnGenerate: Button
    private lateinit var cbAllowLocation: CheckBox

    // sessions list
    private lateinit var rvSessions: RecyclerView
    private lateinit var sessionsAdapter: SessionsAdapter
    private val sessionList = ArrayList<AttendanceSessionUi>()

    // helper state
    private val classes = ArrayList<ClassModel>()
    private val subjects = ArrayList<SubjectModel>()

    // selection state
    private var selectedClassId = ""
    private var selectedClassName = ""
    private var selectedClassSection = ""
    private var selectedSubjectId = ""
    private var selectedSubjectName = ""

    // preselection (optional)
    private var preselectClassId: String? = null
    private var preselectSubjectId: String? = null

    private lateinit var spClass: Spinner
    private lateinit var spSubject: Spinner

    // location client
    private val fusedClient by lazy { LocationServices.getFusedLocationProviderClient(this) }

    // permission launcher
    private val requestLocationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Log.d(TAG, "Teacher granted location permission")
            pendingCreateParams?.let { params ->
                pendingCreateParams = null
                createSessionWithLocation(params)
            }
        } else {
            Log.w(TAG, "Teacher denied location permission")
            Toast.makeText(this, "Location permission required to save teacher location for sessions.", Toast.LENGTH_LONG).show()
            btnGenerate.isEnabled = true
        }
    }

    private var pendingCreateParams: CreateParams? = null

    // Firestore listener refs
    private var sessionsListener: ListenerRegistration? = null
    private val marksListeners = HashMap<String, ListenerRegistration>()

    data class CreateParams(
        val otp: String,
        val classId: String,
        val className: String,
        val classSection: String,
        val subjectId: String,
        val subjectName: String,
        val expires: Timestamp,
        val now: Timestamp,
        val radiusMeters: Long,
        val allowLocation: Boolean
    )

    data class AttendanceSessionUi(
        val id: String,
        val otp: String,
        val classId: String?,
        val subjectId: String?,
        val createdAt: Timestamp?,
        val otpExpiresAt: Timestamp?,
        val radius: Long?,
        var presentCount: Int = 0,
        var totalStudents: Int = 0
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_teacher_attendance_updated)

        sm = SessionManager(this)

        // read preselection from Intent (if TeacherClassActivity passed classId)
        preselectClassId = intent.getStringExtra("classId")
        preselectSubjectId = intent.getStringExtra("subjectId")

        // bind header
        tvHeaderClass = findViewById(R.id.tvHeaderClass)
        tvHeaderTeacher = findViewById(R.id.tvHeaderTeacher)
        tvHeaderSubject = findViewById(R.id.tvHeaderSubject)
        tvHeaderTotal = findViewById(R.id.tvHeaderTotalStudents)
        tvOverallPercent = findViewById(R.id.tvOverallPercent)

        tvOverallPercent.text = "Overall Present%: 0%"
        tvHeaderTeacher.text = "Teacher: ${sm.getName().orEmpty()}"

        // bind inputs
        etOtpLength = findViewById(R.id.etOtpLength)
        etRadius = findViewById(R.id.etRadiusMeters)
        etValidity = findViewById(R.id.etValidityMinutes)
        btnGenerate = findViewById(R.id.btnGenerateOtp)
        cbAllowLocation = findViewById(R.id.cbAllowLocation)

        spClass = findViewById(R.id.spClassAttendance)
        spSubject = findViewById(R.id.spSubjectAttendance)

        etOtpLength.setText("6")
        etValidity.setText("5")
        etRadius.setText("100")
        etOtpLength.filters = arrayOf(InputFilter.LengthFilter(2))
        etOtpLength.inputType = InputType.TYPE_CLASS_NUMBER

        // sessions list
        rvSessions = findViewById(R.id.rvSessions)
        rvSessions.layoutManager = LinearLayoutManager(this)
        sessionsAdapter = SessionsAdapter(sessionList,
            onOpen = { sid, cid ->
                val i = Intent(this, AttendanceStudentListActivity::class.java)
                i.putExtra("sessionId", sid)
                if (!cid.isNullOrEmpty()) i.putExtra("classId", cid)
                startActivity(i)
            },
            onFinalize = { sid, cid -> confirmFinalizeSession(sid, cid) },
            onDelete = { sid -> confirmDeleteSession(sid) }
        )
        rvSessions.adapter = sessionsAdapter

        // load teacher's subjects -> builds class spinner
        loadTeacherSubjects()

        btnGenerate.setOnClickListener { onGenerateClicked() }
    }

    // ---------------- LOAD SUBJECTS / CLASSES ----------------
    private fun loadTeacherSubjects() {
        val teacherUsername = sm.getUsername() ?: return
        db.collection("Subjects")
            .whereEqualTo("assignedTeacherUsername", teacherUsername)
            .whereEqualTo("adminId", sm.getAdminId())
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Toast.makeText(this, "Error loading subjects: ${err.message}", Toast.LENGTH_SHORT).show()
                    return@addSnapshotListener
                }
                subjects.clear()
                snap?.documents?.forEach { d ->
                    val s = d.toObject(SubjectModel::class.java)
                    if (s != null) {
                        s.id = d.id
                        subjects.add(s)
                    }
                }
                populateClassSpinnerFromSubjects()
            }
    }

    private fun populateClassSpinnerFromSubjects() {
        val ids = subjects.mapNotNull { it.classId }.toSet()
        classes.clear()
        if (ids.isEmpty()) {
            updateHeaderClass("", "")
            updateSubjectSpinnerWithPreselection(emptyList(), emptyList())
            // no classes -> detach session listener
            listenTeacherSessionsForClass(null, null)
            computeAndShowOverallPercent()
            return
        }

        // load each class doc, then when all loaded update spinner
        val remaining = ids.toMutableSet()
        ids.forEach { cid ->
            db.collection("Classes").document(cid).get().addOnSuccessListener { cd ->
                val name = cd.getString("name") ?: ""
                val section = cd.getString("section") ?: ""
                classes.add(ClassModel(id = cid, name = name, section = section))
                remaining.remove(cid)
                if (remaining.isEmpty()) runOnUiThread { updateClassSpinnerWithPreselection() }
            }.addOnFailureListener { e ->
                Log.w(TAG, "Failed load class $cid : ${e.message}", e)
                remaining.remove(cid)
                if (remaining.isEmpty()) runOnUiThread { updateClassSpinnerWithPreselection() }
            }
        }
    }

    private fun updateClassSpinnerWithPreselection() {
        val display = classes.map { "${it.name} - ${it.section}" }
        spClass.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, display)
        spClass.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p0: AdapterView<*>?, p1: View?, pos: Int, id: Long) {
                if (pos < 0 || pos >= classes.size) return
                val chosen = classes[pos]
                selectedClassId = chosen.id
                selectedClassName = chosen.name
                selectedClassSection = chosen.section
                updateHeaderClass(selectedClassName, selectedClassSection)

                val subjFor = subjects.filter { it.classId == selectedClassId }
                val subjNames = subjFor.map { it.subjectName ?: it.id }
                updateSubjectSpinnerWithPreselection(subjFor, subjNames)

                if (subjFor.isNotEmpty()) {
                    if (selectedSubjectId.isBlank()) {
                        selectedSubjectId = subjFor[0].id
                        selectedSubjectName = subjFor[0].subjectName ?: ""
                        updateHeaderSubject(selectedSubjectName)
                    }
                } else {
                    selectedSubjectId = ""
                    selectedSubjectName = ""
                    updateHeaderSubject("")
                }

                // update header total students
                db.collection("Students").whereEqualTo("classId", selectedClassId).get().addOnSuccessListener { sSnap ->
                    tvHeaderTotal.text = "Total students: ${sSnap.size()}"
                }.addOnFailureListener {
                    tvHeaderTotal.text = "Total students: -"
                }

                // IMPORTANT: listen sessions for selected class and currently selected subject (if any)
                listenTeacherSessionsForClass(selectedClassId, selectedSubjectId)
            }

            override fun onNothingSelected(p0: AdapterView<*>?) {}
        }

        // preselect class if provided via Intent
        val idx = classes.indexOfFirst { it.id == preselectClassId }
        if (idx >= 0) {
            spClass.setSelection(idx)
        } else {
            if (classes.isNotEmpty()) spClass.setSelection(0)
        }
    }

    private fun updateSubjectSpinnerWithPreselection(subjFor: List<SubjectModel>, subjNames: List<String>) {
        spSubject.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, subjNames)
        spSubject.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, view: View?, pos: Int, id: Long) {
                if (pos < 0 || pos >= subjFor.size) {
                    selectedSubjectId = ""
                    selectedSubjectName = ""
                    updateHeaderSubject("")
                    // re-attach listener (class-level only)
                    listenTeacherSessionsForClass(selectedClassId, selectedSubjectId)
                    return
                }
                selectedSubjectId = subjFor[pos].id
                selectedSubjectName = subjFor[pos].subjectName ?: ""
                updateHeaderSubject(selectedSubjectName)

                // *** KEY CHANGE: now we re-attach session listener filtering by class+subject
                listenTeacherSessionsForClass(selectedClassId, selectedSubjectId)
            }

            override fun onNothingSelected(parent: AdapterView<*>) {}
        }

        // preselect subject if possible
        val preIdx = subjFor.indexOfFirst { it.id == preselectSubjectId }
        if (preIdx >= 0) {
            spSubject.setSelection(preIdx)
            selectedSubjectId = subjFor[preIdx].id
            selectedSubjectName = subjFor[preIdx].subjectName ?: ""
            updateHeaderSubject(selectedSubjectName)
            // attach listener for preselected subject
            listenTeacherSessionsForClass(selectedClassId, selectedSubjectId)
            return
        }

        val selIdx = subjFor.indexOfFirst { it.id == selectedSubjectId }
        if (selIdx >= 0) {
            spSubject.setSelection(selIdx)
            // attach with selection already
            listenTeacherSessionsForClass(selectedClassId, selectedSubjectId)
            return
        }

        if (subjFor.isNotEmpty()) {
            spSubject.setSelection(0)
            selectedSubjectId = subjFor[0].id
            selectedSubjectName = subjFor[0].subjectName ?: ""
            updateHeaderSubject(selectedSubjectName)
            // attach listener for first subject
            listenTeacherSessionsForClass(selectedClassId, selectedSubjectId)
        } else {
            selectedSubjectId = ""
            selectedSubjectName = ""
            updateHeaderSubject("")
            // attach class-only listener (no subject)
            listenTeacherSessionsForClass(selectedClassId, selectedSubjectId)
        }
    }

    private fun updateHeaderClass(name: String, section: String) {
        tvHeaderClass.text = if (name.isBlank() && section.isBlank()) "Class: -" else "Class: $name - $section"
    }

    private fun updateHeaderSubject(subject: String) {
        tvHeaderSubject.text = if (subject.isBlank()) "Subject: -" else "Subject: $subject"
    }

    // ---------------- CREATE SESSION ----------------
    private fun onGenerateClicked() {
        val classId = selectedClassId
        val subjectId = selectedSubjectId
        if (classId.isBlank() || subjectId.isBlank()) { toastShort("Select class & subject"); return }

        val otpLen = etOtpLength.text.toString().toIntOrNull() ?: 6
        val radiusMeters = etRadius.text.toString().toLongOrNull() ?: 100L
        val validityMinutes = etValidity.text.toString().toLongOrNull() ?: 5L
        val allowLocation = cbAllowLocation.isChecked

        val otp = generateOtpOfLength(otpLen)
        val now = Timestamp.now()
        val expires = Timestamp(now.seconds + validityMinutes * 60, 0)

        val params = CreateParams(otp, classId, selectedClassName, selectedClassSection, subjectId, selectedSubjectName, expires, now, radiusMeters, allowLocation)
        btnGenerate.isEnabled = false

        if (allowLocation) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                createSessionWithLocation(params)
            } else {
                pendingCreateParams = params
                requestLocationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        } else {
            createSessionWithoutLocation(params)
        }
    }

    private fun generateOtpOfLength(len: Int): String {
        val safeLen = len.coerceIn(3, 9)
        val min = Math.pow(10.0, (safeLen - 1).toDouble()).toInt()
        val max = Math.pow(10.0, safeLen.toDouble()).toInt() - 1
        return try {
            Random.nextInt(min, max).toString()
        } catch (e: Exception) {
            Random.nextInt(100000, 999999).toString()
        }
    }

    private fun createSessionWithoutLocation(p: CreateParams) {
        val newRef = db.collection("AttendanceSessions").document()
        val map = hashMapOf<String, Any>(
            "id" to newRef.id,
            "adminId" to sm.getAdminId().orEmpty(),
            "teacherUsername" to sm.getUsername().orEmpty(),
            "teacherName" to sm.getName().orEmpty(),
            "classId" to p.classId,
            "className" to p.className,
            "classSection" to p.classSection,
            "subjectId" to p.subjectId,
            "subjectName" to p.subjectName,
            "otp" to p.otp,
            "otpExpiresAt" to p.expires,
            "createdAt" to p.now,
            "allowLocation" to false,
            "locationRadiusMeters" to p.radiusMeters,
            "finalized" to false
        )
        newRef.set(map).addOnSuccessListener {
            toastShort("Session created (OTP: ${p.otp})")
            btnGenerate.isEnabled = true
            // UI sessions will update because our listener is attached with class+subject filter
        }.addOnFailureListener { e ->
            btnGenerate.isEnabled = true
            toastShort("Failed to create session: ${e.message}")
            Log.e(TAG, "create session failed", e)
        }
    }

    private fun createSessionWithLocation(p: CreateParams) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
            && ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            toastShort("Location permission missing")
            btnGenerate.isEnabled = true
            return
        }

        fusedClient.lastLocation.addOnSuccessListener { loc: Location? ->
            val newRef = db.collection("AttendanceSessions").document()
            val now = p.now
            val expires = p.expires
            val map = hashMapOf<String, Any>(
                "id" to newRef.id,
                "adminId" to sm.getAdminId().orEmpty(),
                "teacherUsername" to sm.getUsername().orEmpty(),
                "teacherName" to sm.getName().orEmpty(),
                "classId" to p.classId,
                "className" to p.className,
                "classSection" to p.classSection,
                "subjectId" to p.subjectId,
                "subjectName" to p.subjectName,
                "otp" to p.otp,
                "otpExpiresAt" to expires,
                "createdAt" to now,
                "allowLocation" to (loc != null),
                "locationRadiusMeters" to p.radiusMeters
            )
            if (loc != null) {
                map["locationLat"] = loc.latitude
                map["locationLng"] = loc.longitude
            }
            newRef.set(map).addOnSuccessListener {
                val msg = if (loc != null) "Session created with location (OTP: ${p.otp})" else "Location unavailable — created session (OTP: ${p.otp})"
                toastShort(msg)
                btnGenerate.isEnabled = true
            }.addOnFailureListener { e ->
                btnGenerate.isEnabled = true
                toastShort("Failed to create session: ${e.message}")
                Log.e(TAG, "create session with loc failed", e)
            }
        }.addOnFailureListener { e ->
            btnGenerate.isEnabled = true
            toastShort("Failed to fetch location: ${e.message}")
            Log.e(TAG, "fetch location failed", e)
        }
    }

    // ---------------- SESSIONS LISTENING / COUNTS ----------------

    /**
     * Listen sessions created by this teacher, optionally filtered by classId and subjectId.
     * If subjectId provided (non-blank) the query will include subject filter so sessions only for that subject appear.
     */
    private fun listenTeacherSessionsForClass(classId: String?, subjectId: String?) {
        // remove previous sessions listener
        sessionsListener?.remove()
        sessionsListener = null

        // clear UI list & marks listeners
        sessionList.clear()
        sessionsAdapter.notifyDataSetChanged()
        marksListeners.values.forEach { it.remove() }
        marksListeners.clear()
        computeAndShowOverallPercent()

        val teacher = sm.getUsername().orEmpty()
        val adminId = sm.getAdminId().orEmpty()
        if (teacher.isBlank() || adminId.isBlank()) return

        var q = db.collection("AttendanceSessions")
            .whereEqualTo("teacherUsername", teacher)
            .whereEqualTo("adminId", adminId)

        if (!classId.isNullOrBlank()) {
            q = q.whereEqualTo("classId", classId)
        }

        if (!subjectId.isNullOrBlank()) {
            // IMPORTANT: filter by subject so sessions created for some other subject don't appear
            q = q.whereEqualTo("subjectId", subjectId)
        }

        sessionsListener = q.addSnapshotListener { snap, err ->
            if (err != null) { Log.e(TAG, "listen sessions err: ${err.message}", err); return@addSnapshotListener }
            sessionList.clear()
            snap?.documents?.forEach { d ->
                val id = d.id
                val otp = d.getString("otp") ?: ""
                val cid = d.getString("classId")
                val sid = d.getString("subjectId")
                val created = d.getTimestamp("createdAt")
                val expires = d.getTimestamp("otpExpiresAt")
                val radius = d.getLong("locationRadiusMeters")
                val ui = AttendanceSessionUi(id, otp, cid, sid, created, expires, radius, 0, 0)
                sessionList.add(ui)
            }
            sessionList.sortByDescending { it.createdAt?.seconds ?: 0L }
            sessionsAdapter.notifyDataSetChanged()
            attachCountListeners()
        }
    }

    private fun attachCountListeners() {
        // cleanup old present listeners
        marksListeners.values.forEach { it.remove() }
        marksListeners.clear()

        sessionList.forEach { sUi ->
            val sid = sUi.id
            val sessionRef = db.collection("AttendanceSessions").document(sid)
            val reg = sessionRef.collection("present").addSnapshotListener { snap, err ->
                if (err != null) { Log.e(TAG, "present listen err: ${err.message}", err); return@addSnapshotListener }
                val presentCount = snap?.size() ?: 0
                val classIdForSession = sUi.classId
                if (classIdForSession.isNullOrBlank()) {
                    sUi.presentCount = presentCount
                    sUi.totalStudents = 0
                    val idx = sessionList.indexOfFirst { it.id == sid }
                    if (idx >= 0) sessionsAdapter.notifyItemChanged(idx) else sessionsAdapter.notifyDataSetChanged()
                    computeAndShowOverallPercent()
                    return@addSnapshotListener
                }
                db.collection("Students").whereEqualTo("classId", classIdForSession).get().addOnSuccessListener { tSnap ->
                    sUi.presentCount = presentCount
                    sUi.totalStudents = tSnap.size()
                    val idx = sessionList.indexOfFirst { it.id == sid }
                    if (idx >= 0) sessionsAdapter.notifyItemChanged(idx) else sessionsAdapter.notifyDataSetChanged()
                    computeAndShowOverallPercent()
                }.addOnFailureListener { e ->
                    Log.e(TAG, "failed students count: ${e.message}", e)
                    sUi.presentCount = presentCount
                    sUi.totalStudents = 0
                    val idx = sessionList.indexOfFirst { it.id == sid }
                    if (idx >= 0) sessionsAdapter.notifyItemChanged(idx) else sessionsAdapter.notifyDataSetChanged()
                    computeAndShowOverallPercent()
                }
            }
            marksListeners[sid] = reg
        }
        computeAndShowOverallPercent()
    }

    private fun computeAndShowOverallPercent() {
        var sumPresent = 0
        var sumTotal = 0
        sessionList.forEach { s ->
            if (s.totalStudents > 0) {
                sumPresent += s.presentCount
                sumTotal += s.totalStudents
            }
        }
        val percent = if (sumTotal <= 0) 0 else ((sumPresent * 100.0 / sumTotal).toInt())
        tvOverallPercent.text = "Overall Present%: $percent%"
    }

    // ---------------- SESSION ACTIONS ----------------
    private fun confirmDeleteSession(sessionId: String) {
        AlertDialog.Builder(this)
            .setTitle("Delete session")
            .setMessage("Delete this attendance session and all its marks? This cannot be undone.")
            .setPositiveButton("Delete") { _, _ -> deleteSessionAndMarks(sessionId) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteSessionAndMarks(sessionId: String) {
        val sessionRef = db.collection("AttendanceSessions").document(sessionId)
        sessionRef.collection("present").get().addOnSuccessListener { snapPresent ->
            sessionRef.collection("absent").get().addOnSuccessListener { snapAbsent ->
                val batch = db.batch()
                snapPresent.documents.forEach { d -> batch.delete(d.reference) }
                snapAbsent.documents.forEach { d -> batch.delete(d.reference) }
                batch.delete(sessionRef)
                batch.commit().addOnSuccessListener {
                    toastShort("Session deleted")
                    // re-attach to refresh (use current selection)
                    listenTeacherSessionsForClass(selectedClassId, selectedSubjectId)
                }.addOnFailureListener { e ->
                    toastShort("Failed to delete session: ${e.message}")
                    Log.e(TAG, "delete session failed", e)
                }
            }.addOnFailureListener { e ->
                toastShort("Failed to fetch absent docs: ${e.message}")
                Log.e(TAG, "delete session fetch absent failed", e)
            }
        }.addOnFailureListener { e ->
            toastShort("Failed to fetch present docs: ${e.message}")
            Log.e(TAG, "delete session fetch present failed", e)
        }
    }

    private fun confirmFinalizeSession(sessionId: String, classId: String?) {
        if (classId.isNullOrBlank()) {
            toastShort("Class info missing; cannot finalize.")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Finalize attendance")
            .setMessage("This will compute the absent students list and save it to the session (for reporting). Continue?")
            .setPositiveButton("Finalize") { _, _ -> finalizeSession(sessionId, classId) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun finalizeSession(sessionId: String, classId: String) {
        val studentsRef = db.collection("Students").whereEqualTo("classId", classId)
        val marksRef = db.collection("AttendanceSessions").document(sessionId).collection("present")

        studentsRef.get().addOnSuccessListener { sSnap ->
            marksRef.get().addOnSuccessListener { mSnap ->
                val presentSet = mSnap.documents.mapNotNull { it.getString("username") ?: it.id }.toSet()

                val absentList = ArrayList<Map<String, Any>>()
                sSnap.documents.forEach { sd ->
                    val uname = sd.getString("username") ?: sd.id
                    if (!presentSet.contains(uname)) {
                        val first = sd.getString("firstName") ?: ""
                        val last = sd.getString("lastName") ?: ""
                        val roll = try {
                            val r = sd.get("rollNo")
                            when (r) {
                                is Long -> r.toInt()
                                is Int -> r
                                is Double -> r.toInt()
                                is String -> r.toString().trim().toIntOrNull() ?: Int.MAX_VALUE / 2
                                else -> Int.MAX_VALUE / 2
                            }
                        } catch (e: Exception) { Int.MAX_VALUE / 2 }
                        val entry = mapOf(
                            "username" to uname,
                            "firstName" to first,
                            "lastName" to last,
                            "rollNo" to roll
                        )
                        absentList.add(entry)
                    }
                }

                absentList.sortWith(compareBy<Map<String, Any>>({ (it["rollNo"] as? Int) ?: Int.MAX_VALUE / 2 }, { (it["firstName"] as? String) ?: "" }))

                val sessionDocRef = db.collection("AttendanceSessions").document(sessionId)
                val updateMap = hashMapOf<String, Any>(
                    "absentCount" to absentList.size,
                    "absentList" to absentList,
                    "finalizedAt" to Timestamp.now(),
                    "finalized" to true
                )
                sessionDocRef.update(updateMap).addOnSuccessListener {
                    toastShort("Finalized: absentCount=${absentList.size}")
                }.addOnFailureListener { e ->
                    Log.e(TAG, "Failed to save absent list: ${e.message}", e)
                    sessionDocRef.set(updateMap, com.google.firebase.firestore.SetOptions.merge()).addOnSuccessListener {
                        toastShort("Finalized and saved (merge).")
                    }.addOnFailureListener { ee ->
                        toastShort("Failed to finalize: ${ee.message}")
                    }
                }
            }.addOnFailureListener { e ->
                toastShort("Failed to read present marks: ${e.message}")
            }
        }.addOnFailureListener { e ->
            toastShort("Failed to read students: ${e.message}")
        }
    }

    private fun toastShort(s: String) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show() }

    override fun onDestroy() {
        super.onDestroy()
        // cleanup listeners
        sessionsListener?.remove()
        marksListeners.values.forEach { it.remove() }
    }

    // Adapter for session cards (Finalize + Delete)
    inner class SessionsAdapter(
        private val items: List<AttendanceSessionUi>,
        private val onOpen: (sessionId: String, classId: String?) -> Unit,
        private val onFinalize: (sessionId: String, classId: String?) -> Unit,
        private val onDelete: (sessionId: String) -> Unit
    ) : RecyclerView.Adapter<SessionsAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvOtp: TextView = v.findViewById(R.id.tvCardOtp)
            val tvCounts: TextView = v.findViewById(R.id.tvCardCounts)
            val tvPercent: TextView = v.findViewById(R.id.tvCardPercent)
            val tvCreated: TextView = v.findViewById(R.id.tvCardCreated)
            val btnOpen: Button = v.findViewById(R.id.btnCardOpen)
            val btnFinalize: Button = v.findViewById(R.id.btnCardFinalize)
            val btnDelete: Button = v.findViewById(R.id.btnCardDelete)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_session_card, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val s = items[position]
            holder.tvOtp.text = "OTP: ${s.otp}"
            val present = s.presentCount
            val total = s.totalStudents
            val absent = (total - present).coerceAtLeast(0)
            val percent = if (total > 0) (present * 100 / total) else 0
            holder.tvCounts.text = "Present: $present   Absent: $absent"
            holder.tvPercent.text = "Present%: $percent%"
            holder.tvCreated.text = "Created: ${formatTs(s.createdAt)}  Expires: ${formatTs(s.otpExpiresAt)}"

            holder.btnOpen.setOnClickListener { onOpen(s.id, s.classId) }
            holder.btnFinalize.setOnClickListener { onFinalize(s.id, s.classId) }
            holder.btnDelete.setOnClickListener { onDelete(s.id) }
            holder.itemView.setOnClickListener { onOpen(s.id, s.classId) }
        }

        override fun getItemCount(): Int = items.size
    }

    private fun formatTs(ts: Timestamp?): String {
        if (ts == null) return "-"
        val sdf = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
        return sdf.format(Date(ts.seconds * 1000))
    }
}

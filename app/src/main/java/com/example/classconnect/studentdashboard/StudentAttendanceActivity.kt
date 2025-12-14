package com.example.classconnect.studentdashboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.models.SubjectModel
import com.example.classconnect.utils.SessionManager
import com.google.android.gms.location.LocationServices
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import kotlin.math.roundToInt

private const val TAG = "StudentAttendance"

class StudentAttendanceActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var session: SessionManager

    private lateinit var rvSubjects: RecyclerView
    private lateinit var btnEnterOtp: Button
    private lateinit var progOverall: ProgressBar
    private lateinit var tvOverallPercent: TextView

    private val subjects = ArrayList<SubjectModel>()
    private lateinit var adapter: SubjectsAdapter

    private var username = ""
    private var adminId = ""
    private var classId = ""

    private val fusedClient by lazy { LocationServices.getFusedLocationProviderClient(this) }

    // pending mark if we need to request permission first
    private data class PendingMark(val sessionId: String, val username: String)
    private var pendingMark: PendingMark? = null

    private val requestLocationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                pendingMark?.let {
                    val sid = it.sessionId
                    val uname = it.username
                    pendingMark = null
                    // continue with location validation & mark (reads session coords internally)
                    validateLocationAndMark(sid, uname)
                }
            } else {
                Toast.makeText(this, "Location permission required for geo sessions", Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_student_attendance)

        session = SessionManager(this)
        username = intent.getStringExtra("username") ?: session.getUsername()
        adminId = session.getAdminId()
        classId = session.getClassId()

        progOverall = findViewById(R.id.prog_overall)
        tvOverallPercent = findViewById(R.id.tv_overall_percent)
        rvSubjects = findViewById(R.id.rvStudentSubjects)
        btnEnterOtp = findViewById(R.id.btnEnterOtp)

        rvSubjects.layoutManager = LinearLayoutManager(this)
        adapter = SubjectsAdapter(subjects) { subj -> openSubjectSessions(subj) }
        rvSubjects.adapter = adapter

        btnEnterOtp.setOnClickListener { showOtpDialog() }

        // keep button visible above system nav bar and preserve centered label
        val rootView: View = findViewById(R.id.student_att_root)
        val extra = (8 * resources.displayMetrics.density).toInt() // 8dp extra gap
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            val sysBarInsets = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            rootView.updatePadding(bottom = sysBarInsets.bottom)
            val lp = btnEnterOtp.layoutParams
            if (lp is ViewGroup.MarginLayoutParams) {
                lp.bottomMargin = sysBarInsets.bottom + extra
                btnEnterOtp.layoutParams = lp
            }
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(rootView)

        loadSubjectsForStudent()
    }

    // open sessions list for subject
    private fun openSubjectSessions(subj: SubjectModel) {
        val intent = Intent(this, SubjectSessionsActivity::class.java)
        intent.putExtra("subjectId", subj.id)
        intent.putExtra("subjectName", subj.subjectName)
        startActivity(intent)
    }

    private fun loadSubjectsForStudent() {
        if (username.isBlank()) {
            Toast.makeText(this, "Student missing, please login again", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        if (classId.isNotBlank() && adminId.isNotBlank()) {
            loadSubjectsForClass(classId, adminId)
            return
        }

        db.collection("Students").document(username).get()
            .addOnSuccessListener { sd ->
                val cid = sd.getString("classId") ?: ""
                val aid = sd.getString("adminId") ?: ""
                classId = cid
                adminId = aid
                if (cid.isNotBlank() && aid.isNotBlank()) {
                    loadSubjectsForClass(cid, aid)
                } else {
                    Toast.makeText(this, "Class info not found for student", Toast.LENGTH_LONG).show()
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Failed read student: ${e.message}", e)
                Toast.makeText(this, "Failed to load student info", Toast.LENGTH_LONG).show()
            }
    }

    private fun loadSubjectsForClass(cid: String, aid: String) {
        db.collection("Subjects")
            .whereEqualTo("classId", cid)
            .whereEqualTo("adminId", aid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.e(TAG, "Subjects listener err: ${err.message}", err)
                    Toast.makeText(this, "Failed to load subjects", Toast.LENGTH_SHORT).show()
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
                adapter.notifyDataSetChanged()
                computeOverallProgress()
            }
    }

    private fun computeOverallProgress() {
        progOverall.progress = 0
        tvOverallPercent.text = "0%"

        if (subjects.isEmpty()) return

        var overallPresent = 0
        var overallTotal = 0
        var pendingSubjects = subjects.size

        if (classId.isBlank() || adminId.isBlank()) return

        subjects.forEach { subj ->
            db.collection("AttendanceSessions")
                .whereEqualTo("subjectId", subj.id)
                .whereEqualTo("classId", classId)
                .whereEqualTo("adminId", adminId)
                .get()
                .addOnSuccessListener { sSnap ->
                    val sessions = sSnap.documents
                    val totalSessions = sessions.size
                    if (totalSessions == 0) {
                        pendingSubjects--
                        if (pendingSubjects <= 0) updateOverallUi(overallPresent, overallTotal)
                        return@addOnSuccessListener
                    }
                    var studentPresents = 0
                    var pendingSess = totalSessions
                    sessions.forEach { sd ->
                        val sid = sd.id
                        db.collection("AttendanceSessions").document(sid)
                            .collection("present").document(username)
                            .get().addOnSuccessListener { pdoc ->
                                if (pdoc.exists()) studentPresents++
                                pendingSess--
                                if (pendingSess <= 0) {
                                    overallPresent += studentPresents
                                    overallTotal += totalSessions
                                    pendingSubjects--
                                    if (pendingSubjects <= 0)
                                        updateOverallUi(overallPresent, overallTotal)
                                }
                            }.addOnFailureListener {
                                pendingSess--
                                if (pendingSess <= 0) {
                                    overallPresent += studentPresents
                                    overallTotal += totalSessions
                                    pendingSubjects--
                                    if (pendingSubjects <= 0)
                                        updateOverallUi(overallPresent, overallTotal)
                                }
                            }
                    }
                }
        }
    }

    private fun updateOverallUi(overallPresent: Int, overallTotal: Int) {
        val percent =
            if (overallTotal == 0) 0 else ((overallPresent * 100.0 / overallTotal).roundToInt())
        runOnUiThread {
            progOverall.progress = percent
            tvOverallPercent.text = "$percent%"
        }
    }

    private fun showOtpDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_enter_otp, null)
        val etOtp = view.findViewById<EditText>(R.id.etOtpInput)
        AlertDialog.Builder(this)
            .setTitle("Enter Attendance OTP")
            .setView(view)
            .setPositiveButton("Submit") { _, _ ->
                val otp = etOtp.text?.toString()?.trim() ?: ""
                if (otp.isNotEmpty()) attemptMarkByOtp(otp)
                else Toast.makeText(this, "Enter OTP", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Lookup OTP scoped to this class/admin, check expiry and (if required) location,
     * then mark present only if all checks pass.
     */
    private fun attemptMarkByOtp(otp: String) {
        if (username.isBlank() || adminId.isBlank() || classId.isBlank()) {
            Toast.makeText(this, "Session info missing. Re-login.", Toast.LENGTH_LONG).show()
            return
        }
        db.collection("AttendanceSessions")
            .whereEqualTo("otp", otp)
            .whereEqualTo("classId", classId)
            .whereEqualTo("adminId", adminId)
            .get().addOnSuccessListener { snap ->
                if (snap.isEmpty) {
                    Toast.makeText(this, "Invalid OTP", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }
                // take first match (should be unique)
                val doc = snap.documents.first()
                val sessionId = doc.id
                val expires = doc.getTimestamp("otpExpiresAt")
                val allowLocation = doc.getBoolean("allowLocation") ?: false
                val lat = doc.getDouble("locationLat")
                val lng = doc.getDouble("locationLng")
                val radiusMeters = when {
                    doc.getLong("locationRadiusMeters") != null -> doc.getLong("locationRadiusMeters")!!
                    doc.getDouble("locationRadiusMeters") != null -> doc.getDouble("locationRadiusMeters")!!.toLong()
                    else -> 0L
                }

                // expiry check
                val now = Timestamp.now()
                if (expires != null && now.seconds > expires.seconds) {
                    Toast.makeText(this, "OTP expired", Toast.LENGTH_SHORT).show()
                    return@addOnSuccessListener
                }

                if (allowLocation) {
                    // if session stored no anchor, fallback to allowing OTP (log), else validate
                    if (lat == null || lng == null) {
                        Log.w(TAG, "Session requires location but teacher didn't save lat/lng — allowing OTP as fallback")
                        markPresentInSession(sessionId, username)
                        return@addOnSuccessListener
                    }

                    // need permission to read device location
                    if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                        pendingMark = PendingMark(sessionId, username)
                        requestLocationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                        return@addOnSuccessListener
                    }

                    // have permission -> validate location (use coords we just read)
                    validateLocationAndMark(sessionId, username, lat, lng, radiusMeters)
                } else {
                    // no location required -> mark directly (expiry already checked)
                    markPresentInSession(sessionId, username)
                }
            }.addOnFailureListener { e ->
                Log.e(TAG, "OTP lookup failed: ${e.message}", e)
                Toast.makeText(this, "Failed to verify OTP: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    /**
     * Overload that reads session doc first (used when permission was just granted).
     * We fetch session doc and then call the coords-based validator.
     */
    private fun validateLocationAndMark(sessionId: String, username: String) {
        db.collection("AttendanceSessions").document(sessionId).get().addOnSuccessListener { doc ->
            if (!doc.exists()) {
                Toast.makeText(this, "Session not found", Toast.LENGTH_SHORT).show()
                return@addOnSuccessListener
            }
            val lat = doc.getDouble("locationLat")
            val lng = doc.getDouble("locationLng")
            val radiusMeters = when {
                doc.getLong("locationRadiusMeters") != null -> doc.getLong("locationRadiusMeters")!!
                doc.getDouble("locationRadiusMeters") != null -> doc.getDouble("locationRadiusMeters")!!.toLong()
                else -> 0L
            }
            if (lat == null || lng == null) {
                // fallback to mark
                markPresentInSession(sessionId, username)
                return@addOnSuccessListener
            }
            validateLocationAndMark(sessionId, username, lat, lng, radiusMeters)
        }.addOnFailureListener { e ->
            Log.e(TAG, "Failed reading session for location check: ${e.message}", e)
            Toast.makeText(this, "Failed to validate session location", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Fetches device lastLocation and checks distance to (lat,lng). Marks present on success.
     * If device location unavailable, user is informed and marking is not performed.
     */
    private fun validateLocationAndMark(sessionId: String, username: String, lat: Double, lng: Double, radiusMeters: Long) {
        fusedClient.lastLocation.addOnSuccessListener { loc: Location? ->
            if (loc == null) {
                Toast.makeText(this, "Device location unavailable. Enable location and try again.", Toast.LENGTH_LONG).show()
                return@addOnSuccessListener
            }
            val results = FloatArray(1)
            android.location.Location.distanceBetween(lat, lng, loc.latitude, loc.longitude, results)
            val distance = results.getOrNull(0) ?: Float.MAX_VALUE
            Log.d(TAG, "Distance to session anchor = $distance m, allowed = $radiusMeters m")

            if (distance <= radiusMeters + 5.0f) { // small tolerance
                val data = hashMapOf(
                    "username" to username,
                    "markedAt" to Timestamp.now(),
                    "method" to "otp",
                    "locationLat" to loc.latitude,
                    "locationLng" to loc.longitude,
                    "classId" to classId
                )
                db.collection("AttendanceSessions").document(sessionId)
                    .collection("present").document(username)
                    .set(data)
                    .addOnSuccessListener {
                        Toast.makeText(this, "Marked present", Toast.LENGTH_SHORT).show()
                        computeOverallProgress()
                        adapter.notifyDataSetChanged()
                    }.addOnFailureListener { e ->
                        Log.e(TAG, "Failed to set present with location: ${e.message}", e)
                        Toast.makeText(this, "Failed to mark present: ${e.message}", Toast.LENGTH_LONG).show()
                    }
            } else {
                Toast.makeText(this, "You are outside the allowed area for this session", Toast.LENGTH_LONG).show()
            }
        }.addOnFailureListener { e ->
            Log.e(TAG, "Failed to read device location: ${e.message}", e)
            Toast.makeText(this, "Failed to read device location", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Simple mark when no geo requirement is present
     */
    private fun markPresentInSession(sessionId: String, username: String) {
        // safety: re-check session exists and expiry before writing
        db.collection("AttendanceSessions").document(sessionId).get().addOnSuccessListener { sd ->
            if (!sd.exists()) {
                Toast.makeText(this, "Session not found", Toast.LENGTH_SHORT).show()
                return@addOnSuccessListener
            }
            val expires = sd.getTimestamp("otpExpiresAt")
            val now = Timestamp.now()
            if (expires != null && now.seconds > expires.seconds) {
                Toast.makeText(this, "OTP expired", Toast.LENGTH_SHORT).show()
                return@addOnSuccessListener
            }
            val data = hashMapOf(
                "username" to username,
                "markedAt" to Timestamp.now(),
                "method" to "otp",
                "classId" to (sd.getString("classId") ?: classId)
            )
            db.collection("AttendanceSessions").document(sessionId)
                .collection("present").document(username)
                .set(data)
                .addOnSuccessListener {
                    Toast.makeText(this, "Marked present", Toast.LENGTH_SHORT).show()
                    computeOverallProgress()
                    adapter.notifyDataSetChanged()
                }.addOnFailureListener { e ->
                    Log.e(TAG, "Failed to set present: ${e.message}", e)
                    Toast.makeText(this, "Failed to mark present: ${e.message}", Toast.LENGTH_LONG).show()
                }
        }.addOnFailureListener { e ->
            Log.e(TAG, "Failed to read session doc before marking: ${e.message}", e)
            Toast.makeText(this, "Failed to mark present: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // Recycler Adapter for Subjects
    inner class SubjectsAdapter(
        private val items: List<SubjectModel>,
        private val onClick: (SubjectModel) -> Unit
    ) : RecyclerView.Adapter<SubjectsAdapter.VH>() {

        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName: TextView = v.findViewById(R.id.tvSubjectRowName)
            val tvTeacher: TextView = v.findViewById(R.id.tvSubjectRowTeacher)
            val tvPercent: TextView = v.findViewById(R.id.tvSubjectRowPercent)
            val progress: ProgressBar = v.findViewById(R.id.progressRow)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_subject_row, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val s = items[position]
            holder.tvName.text = s.subjectName
            holder.tvTeacher.text = "Teacher: ${s.assignedTeacherName}"
            holder.tvPercent.text = "Loading..."
            holder.progress.progress = 0

            if (classId.isBlank() || adminId.isBlank()) return

            db.collection("AttendanceSessions")
                .whereEqualTo("subjectId", s.id)
                .whereEqualTo("classId", classId)
                .whereEqualTo("adminId", adminId)
                .get()
                .addOnSuccessListener { ssnap ->
                    val totalSessions = ssnap.size()
                    if (totalSessions == 0) {
                        holder.tvPercent.text = "0%"
                        holder.progress.progress = 0
                        return@addOnSuccessListener
                    }
                    var presentCount = 0
                    var pending = totalSessions
                    ssnap.documents.forEach { sd ->
                        db.collection("AttendanceSessions").document(sd.id)
                            .collection("present").document(username)
                            .get().addOnSuccessListener { pdoc ->
                                if (pdoc.exists()) presentCount++
                                pending--
                                if (pending <= 0) {
                                    val percent =
                                        ((presentCount * 100.0) / totalSessions).roundToInt()
                                    holder.tvPercent.text = "$percent%"
                                    holder.progress.progress = percent
                                }
                            }.addOnFailureListener {
                                pending--
                                if (pending <= 0) {
                                    val percent =
                                        ((presentCount * 100.0) / totalSessions).roundToInt()
                                    holder.tvPercent.text = "$percent%"
                                    holder.progress.progress = percent
                                }
                            }
                    }
                }
            holder.itemView.setOnClickListener { onClick(s) }
        }

        override fun getItemCount(): Int = items.size
    }
}

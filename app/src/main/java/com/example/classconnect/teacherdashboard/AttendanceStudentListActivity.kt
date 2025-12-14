package com.example.classconnect.teacherdashboard

import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.models.StudentModel
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

private const val TAG = "AttendanceStudentList"

class AttendanceStudentListActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var rv: RecyclerView
    private lateinit var adapter: StudentMarkAdapter
    private val students = ArrayList<StudentModel>()

    private var sessionId: String = ""
    private var classId: String = ""

    // source of truth for UI
    private val markStateMap = HashMap<String, Boolean>()

    private var presentListener: ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_attendance_student_list)

        sessionId = intent.getStringExtra("sessionId") ?: ""
        classId = intent.getStringExtra("classId") ?: ""

        rv = findViewById(R.id.rvAttendanceStudentList)
        rv.layoutManager = LinearLayoutManager(this)
        adapter = StudentMarkAdapter(students, markStateMap) { username, present ->
            performToggleWithFeedback(username, present)
        }
        rv.adapter = adapter

        if (classId.isBlank() && sessionId.isNotBlank()) {
            db.collection("AttendanceSessions").document(sessionId).get()
                .addOnSuccessListener { doc ->
                    if (doc.exists()) {
                        classId = doc.getString("classId") ?: ""
                    }
                    loadStudents()
                    attachPresentListener()
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Failed to resolve session->classId: ${e.message}", e)
                    loadStudents()
                    attachPresentListener()
                }
        } else {
            loadStudents()
            if (sessionId.isNotBlank()) attachPresentListener()
        }
    }

    private fun loadStudents() {
        if (classId.isBlank()) {
            Log.w(TAG, "loadStudents: classId blank")
            students.clear()
            adapter.notifyDataSetChanged()
            return
        }
        db.collection("Students")
            .whereEqualTo("classId", classId)
            .get()
            .addOnSuccessListener { snap ->
                students.clear()
                val tmp = ArrayList<Pair<StudentModel, Int>>()
                snap.documents.forEach { d ->
                    try {
                        val s = StudentModel(
                            firstName = d.getString("firstName") ?: "",
                            lastName = d.getString("lastName") ?: "",
                            fatherName = d.getString("fatherName") ?: "",
                            rollNo = parseRollToInt(d.get("rollNo")),
                            dob = d.getString("dob") ?: "",
                            gender = d.getString("gender") ?: "",
                            classId = d.getString("classId") ?: "",
                            section = d.getString("section") ?: "",
                            username = d.getString("username") ?: d.id,
                            password = d.getString("password") ?: "",
                            adminId = d.getString("adminId") ?: ""
                        )
                        tmp.add(Pair(s, s.rollNo))
                    } catch (ex: Exception) {
                        Log.e(TAG, "parse student err ${ex.message}", ex)
                    }
                }
                tmp.sortWith(compareBy({ it.second }, { it.first.firstName }))
                tmp.forEach { students.add(it.first) }
                adapter.notifyDataSetChanged()
            }.addOnFailureListener { e ->
                Log.e(TAG, "loadStudents failed: ${e.message}", e)
                Toast.makeText(this, "Failed to load students: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun attachPresentListener() {
        presentListener?.remove()
        if (sessionId.isBlank()) return
        val sessionRef = db.collection("AttendanceSessions").document(sessionId)

        presentListener = sessionRef.collection("present").addSnapshotListener { snap, err ->
            if (err != null) {
                Log.e(TAG, "present listener err: ${err.message}", err)
                return@addSnapshotListener
            }
            val newMap = HashMap<String, Boolean>()
            snap?.documents?.forEach { d ->
                val uname = d.getString("username") ?: d.id
                val presentClass = d.getString("classId")
                if (presentClass == null || presentClass == classId) {
                    newMap[uname] = true
                }
            }
            markStateMap.clear()
            markStateMap.putAll(newMap)
            adapter.notifyDataSetChanged()
            Log.d(TAG, "presentListener fired: presentCount=${markStateMap.size}")
        }
    }

    private fun performToggleWithFeedback(username: String, present: Boolean) {
        if (sessionId.isBlank()) {
            Toast.makeText(this, "Session missing", Toast.LENGTH_SHORT).show()
            return
        }

        // optimistic local update
        markStateMap[username] = present
        val pos = students.indexOfFirst { it.username == username }
        if (pos >= 0) adapter.notifyItemChanged(pos)

        val sessionRef = db.collection("AttendanceSessions").document(sessionId)
        val presentRef = sessionRef.collection("present").document(username)
        val absentRef = sessionRef.collection("absent").document(username)

        val studentRef = db.collection("Students").document(username)
        studentRef.get().addOnSuccessListener { studSnap ->
            if (!studSnap.exists()) return@addOnSuccessListener

            val studClassId = studSnap.getString("classId") ?: ""
            val first = studSnap.getString("firstName") ?: ""
            val last = studSnap.getString("lastName") ?: ""
            val roll = parseRollToInt(studSnap.get("rollNo"))

            if (present) {
                val data = hashMapOf(
                    "username" to username,
                    "firstName" to first,
                    "lastName" to last,
                    "rollNo" to roll,
                    "markedAt" to Timestamp.now(),
                    "method" to "manual",
                    "classId" to (if (studClassId.isNotBlank()) studClassId else classId)
                )
                presentRef.set(data).addOnSuccessListener {
                    absentRef.delete()
                }.addOnFailureListener { e ->
                    Toast.makeText(this, "Failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            } else {
                val absentData = hashMapOf(
                    "username" to username,
                    "firstName" to first,
                    "lastName" to last,
                    "rollNo" to roll,
                    "computedAt" to Timestamp.now(),
                    "classId" to (if (studClassId.isNotBlank()) studClassId else classId)
                )
                absentRef.set(absentData).addOnSuccessListener {
                    presentRef.delete()
                }.addOnFailureListener { e ->
                    Toast.makeText(this, "Failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun parseRollToInt(value: Any?): Int {
        if (value == null) return Int.MAX_VALUE / 2
        return try {
            when (value) {
                is Long -> value.toInt()
                is Int -> value
                is Double -> value.toInt()
                is Float -> value.toInt()
                is String -> value.trim().toIntOrNull() ?: Int.MAX_VALUE / 2
                else -> Int.MAX_VALUE / 2
            }
        } catch (e: Exception) {
            Int.MAX_VALUE / 2
        }
    }

    // Adapter
    class StudentMarkAdapter(
        private val items: List<StudentModel>,
        private val markState: Map<String, Boolean>,
        private val onToggle: (username: String, present: Boolean) -> Unit
    ) : RecyclerView.Adapter<StudentMarkAdapter.VH>() {

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            val tvNumber: TextView = view.findViewById(R.id.tvNumber)
            val tvName: TextView = view.findViewById(R.id.tvStudentNameRow)
            val tvRoll: TextView = view.findViewById(R.id.tvStudentRollRow)
            val rg: RadioGroup = view.findViewById(R.id.rgPresentAbsent)
            val rbAbsent: RadioButton = view.findViewById(R.id.rbAbsent)
            val rbPresent: RadioButton = view.findViewById(R.id.rbPresent)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_student_attendance_row, parent, false)
            return VH(v)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val s = items[position]
            holder.tvNumber.text = (position + 1).toString()
            holder.tvName.text = "${s.firstName} ${s.lastName}".trim().ifEmpty { s.username }
            holder.tvRoll.text = if (s.rollNo >= Int.MAX_VALUE / 3) "-" else s.rollNo.toString()

            // detach old listener
            holder.rg.setOnCheckedChangeListener(null)

            val present = markState[s.username] == true
            holder.rbPresent.isChecked = present
            holder.rbAbsent.isChecked = !present

            holder.rg.setOnCheckedChangeListener { _, checkedId ->
                when (checkedId) {
                    R.id.rbPresent -> onToggle(s.username, true)
                    R.id.rbAbsent -> onToggle(s.username, false)
                }
            }
        }

        override fun getItemCount(): Int = items.size
    }
}

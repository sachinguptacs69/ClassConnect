package com.example.classconnect.studentdashboard

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.adapters.TimetableAdapter
import com.example.classconnect.models.TimetableModel
import com.example.classconnect.utils.SessionManager
import com.google.firebase.firestore.FirebaseFirestore

private const val TAG = "StudentTimetable"

class StudentTimetableActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var session: SessionManager

    private lateinit var spType: Spinner
    private lateinit var rvTimetables: RecyclerView
    private lateinit var adapter: TimetableAdapter
    private val timetables = ArrayList<TimetableModel>()
    private var listener: com.google.firebase.firestore.ListenerRegistration? = null

    // normalized values (must exactly match teacher)
    private val typeValues = listOf("regular", "internal", "external")
    private val typeLabels = listOf("Regular Class", "Internal Exam", "External Exam")
    private var selectedType: String = typeValues[0]

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_student_timetable)

        session = SessionManager(this)

        spType = findViewById(R.id.spStudentTTType)
        rvTimetables = findViewById(R.id.rvStudentTimetables)
        rvTimetables.layoutManager = LinearLayoutManager(this)
        adapter = TimetableAdapter(this, timetables, isTeacher = false, onDelete = null)
        rvTimetables.adapter = adapter

        // spinner setup
        val adapterTypes = ArrayAdapter(this, android.R.layout.simple_spinner_item, typeLabels)
        adapterTypes.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spType.adapter = adapterTypes
        spType.setSelection(0, false)
        selectedType = typeValues[0]

        spType.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (pos in typeValues.indices) {
                    selectedType = typeValues[pos]
                    Log.d(TAG, "Selected type -> $selectedType")
                    attachListener()
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        attachListener()
    }

    private fun attachListener() {
        listener?.remove()
        listener = null

        val adminId = session.getAdminId().orEmpty()
        val classId = session.getClassId().orEmpty()
        val type = selectedType

        Log.d(TAG, "Querying timetables: adminId=$adminId classId=$classId type=$type")

        if (adminId.isBlank() || classId.isBlank()) {
            Toast.makeText(this, "Class or admin info missing", Toast.LENGTH_LONG).show()
            timetables.clear(); adapter.notifyDataSetChanged()
            return
        }

        val q = db.collection("Timetables")
            .whereEqualTo("adminId", adminId)
            .whereEqualTo("classId", classId)
            .whereEqualTo("timetableType", type)

        listener = q.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.e(TAG, "Listener error: ${err.message}", err)
                Toast.makeText(this, "Failed to load timetables", Toast.LENGTH_SHORT).show()
                return@addSnapshotListener
            }
            val tmp = ArrayList<TimetableModel>()
            snap?.documents?.forEach { d ->
                try {
                    val t = d.toObject(TimetableModel::class.java)
                    if (t != null) { t.id = d.id; tmp.add(t) }
                } catch (e: Exception) {
                    Log.w(TAG, "Parse error: ${e.message}")
                }
            }
            tmp.sortByDescending { it.createdAt?.seconds ?: 0L }
            timetables.clear(); timetables.addAll(tmp)
            adapter.notifyDataSetChanged()
            Log.d(TAG, "Loaded ${timetables.size} timetables for type=$type")
            if (timetables.isEmpty()) {
                Toast.makeText(this, "No timetables for ${typeLabels[typeValues.indexOf(type)]}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        listener?.remove()
    }
}

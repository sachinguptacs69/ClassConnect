package com.example.classconnect.studentdashboard

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.adapters.NotesAdapter
import com.example.classconnect.models.NoteModel
import com.example.classconnect.models.SubjectModel
import com.example.classconnect.utils.SessionManager
import com.google.firebase.firestore.FirebaseFirestore

private const val TAG = "StudentNotes"

class StudentNotesActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var session: SessionManager

    private lateinit var spSubjects: Spinner
    private lateinit var rvNotes: RecyclerView
    private lateinit var adapter: NotesAdapter
    private val subjects = ArrayList<SubjectModel>()
    private val notes = ArrayList<NoteModel>()

    private var selectedSubject: SubjectModel? = null
    private var notesListener: com.google.firebase.firestore.ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_student_notes)

        session = SessionManager(this)

        spSubjects = findViewById(R.id.spStudentNotesSubjects)
        rvNotes = findViewById(R.id.rvStudentNotes)
        rvNotes.layoutManager = LinearLayoutManager(this)
        adapter = NotesAdapter(this, notes, isTeacher = false, onDelete = null)
        rvNotes.adapter = adapter

        loadSubjectsForStudent()

        spSubjects.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                selectedSubject = subjects.getOrNull(pos)
                Log.d(TAG, "Spinner selected subject index=$pos id=${selectedSubject?.id}")
                attachNotesListenerNoIndex()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {
                selectedSubject = null
                notes.clear(); adapter.notifyDataSetChanged()
            }
        }
    }

    private fun loadSubjectsForStudent() {
        val intentClassId = intent.getStringExtra("classId")
        val classId = when {
            !intentClassId.isNullOrBlank() -> intentClassId
            else -> session.getClassId().orEmpty()
        }
        val adminId = session.getAdminId().orEmpty()

        Log.d(TAG, "loadSubjectsForStudent: intentClassId='$intentClassId' sessionClassId='${session.getClassId()}' resolvedClassId='$classId' adminId='$adminId'")

        if (classId.isBlank() || adminId.isBlank()) {
            Toast.makeText(this, "Class or admin info missing. (classId='$classId')", Toast.LENGTH_LONG).show()
            subjects.clear(); adapter.notifyDataSetChanged()
            return
        }

        db.collection("Subjects")
            .whereEqualTo("classId", classId)
            .whereEqualTo("adminId", adminId)
            .get()
            .addOnSuccessListener { snap ->
                subjects.clear()
                snap.documents.forEach { d ->
                    val s = d.toObject(SubjectModel::class.java)
                    if (s != null) { s.id = d.id; subjects.add(s) }
                }

                if (subjects.isEmpty()) {
                    Toast.makeText(this, "No subjects found for your class.", Toast.LENGTH_SHORT).show()
                    spSubjects.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("No subjects"))
                    notes.clear(); adapter.notifyDataSetChanged()
                    return@addOnSuccessListener
                }

                // Build initial display strings (may include assignedTeacherName or Loading...)
                val display = ArrayList<String>(subjects.size)
                subjects.forEach { display.add("${it.subjectName}  —  ${it.assignedTeacherName ?: "Loading..."}") }
                spSubjects.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, display)

                // Resolve missing teacher names by fetching Teachers/{username}
                subjects.forEachIndexed { idx, subj ->
                    if (subj.assignedTeacherName.isNullOrBlank() && !subj.assignedTeacherUsername.isNullOrBlank()) {
                        db.collection("Teachers").document(subj.assignedTeacherUsername!!)
                            .get()
                            .addOnSuccessListener { td ->
                                val name = td.getString("name") ?: subj.assignedTeacherUsername ?: "Teacher"
                                subj.assignedTeacherName = name
                                runOnUiThread {
                                    val newDisplay = subjects.map { "${it.subjectName}  —  ${it.assignedTeacherName ?: "Teacher"}" }
                                    spSubjects.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, newDisplay)
                                }
                            }
                            .addOnFailureListener {
                                // ignore
                            }
                    }
                }

                // select first
                if (subjects.isNotEmpty()) {
                    selectedSubject = subjects[0]
                    attachNotesListenerNoIndex()
                } else {
                    notes.clear(); adapter.notifyDataSetChanged()
                }

                Log.d(TAG, "Loaded ${subjects.size} subjects for classId='$classId'")
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Failed loading subjects for classId='$classId' adminId='$adminId'", e)
                Toast.makeText(this, "Failed to load subjects: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    private fun attachNotesListenerNoIndex() {
        notesListener?.remove()
        notesListener = null

        val s = selectedSubject ?: run {
            Log.w(TAG, "attachNotesListenerNoIndex: selectedSubject null")
            notes.clear(); adapter.notifyDataSetChanged(); return
        }

        val adminId = session.getAdminId().orEmpty()
        val classIdFromIntent = intent.getStringExtra("classId")
        val classId = if (s.classId.isNotBlank()) s.classId else (classIdFromIntent ?: session.getClassId().orEmpty())
        val subjectId = s.id

        Log.d(TAG, "Loading notes for admin='$adminId' classId='$classId' subjectId='$subjectId'")

        if (adminId.isBlank() || classId.isBlank() || subjectId.isBlank()) {
            Log.w(TAG, "Missing identifiers adminId='$adminId' classId='$classId' subjectId='$subjectId'")
            Toast.makeText(this, "Cannot load notes: missing identifiers.", Toast.LENGTH_LONG).show()
            return
        }

        val q = db.collection("Notes")
            .whereEqualTo("adminId", adminId)
            .whereEqualTo("classId", classId)
            .whereEqualTo("subjectId", subjectId)

        notesListener = q.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.e(TAG, "notes listener failed (noIndex)", err)
                Toast.makeText(this, "Failed to load notes: ${err.message}", Toast.LENGTH_LONG).show()
                return@addSnapshotListener
            }

            val tmp = ArrayList<NoteModel>()
            snap?.documents?.forEach { d ->
                try {
                    val nm = d.toObject(NoteModel::class.java)
                    if (nm != null) { nm.id = d.id; tmp.add(nm) }
                } catch (e: Exception) {
                    Log.w(TAG, "parse note doc ${d.id} failed: ${e.message}")
                }
            }
            tmp.sortByDescending { it.createdAt?.seconds ?: 0L }
            notes.clear()
            notes.addAll(tmp)
            adapter.notifyDataSetChanged()
            Log.d(TAG, "Loaded ${notes.size} notes (client-sorted)")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        notesListener?.remove()
    }
}

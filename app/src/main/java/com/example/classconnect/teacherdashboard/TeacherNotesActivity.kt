package com.example.classconnect.teacherdashboard

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.adapters.NotesAdapter
import com.example.classconnect.admindashboard.addclass.ClassModel
import com.example.classconnect.models.NoteModel
import com.example.classconnect.models.SubjectModel
import com.example.classconnect.utils.SessionManager
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import java.util.*

private const val TAG = "TeacherNotes"

class TeacherNotesActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private val storageRef = FirebaseStorage.getInstance().reference
    private lateinit var session: SessionManager

    // UI
    private lateinit var spSubjects: Spinner
    private lateinit var tvHeader: TextView
    private lateinit var btnUpload: Button
    private lateinit var rvNotes: RecyclerView
    private lateinit var adapter: NotesAdapter

    // data
    private val subjects = ArrayList<SubjectModel>()
    private val classMap = HashMap<String, ClassModel>() // cache class info
    private val notesList = ArrayList<NoteModel>()
    private var selectedSubject: SubjectModel? = null

    // file picker
    private val pickFileLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            uri?.let { onFilePicked(it) }
        }

    // listener handle
    private var notesListenerRegistration: com.google.firebase.firestore.ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_teacher_notes)

        session = SessionManager(this)

        spSubjects = findViewById(R.id.spNotesSubjects)
        tvHeader = findViewById(R.id.tvNotesHeader)
        btnUpload = findViewById(R.id.btnUploadNote)
        rvNotes = findViewById(R.id.rvNotesList)

        rvNotes.layoutManager = LinearLayoutManager(this)
        adapter = NotesAdapter(this, notesList, isTeacher = true, onDelete = { note -> confirmDelete(note) })
        rvNotes.adapter = adapter

        btnUpload.setOnClickListener { openFileChooser() }

        val incomingClassId = intent.getStringExtra("classId").orEmpty()
        loadAssignedSubjects(preferredClassId = incomingClassId)
    }

    private fun openFileChooser() {
        // allow PDF or images; using wildcard so system chooser shows all types
        pickFileLauncher.launch("*/*")
    }

    // Called immediately after user picks a file; now show rename dialog before uploading
    private fun onFilePicked(uri: Uri) {
        // get original name (best-effort)
        val origName = queryName(uri) ?: "file_${System.currentTimeMillis()}"
        showRenameAndUploadDialog(uri, origName)
    }

    // Show dialog with EditText prefilled with original name; user can edit it before upload
    private fun showRenameAndUploadDialog(uri: Uri, defaultName: String) {
        val view = LayoutInflater.from(this).inflate(android.R.layout.simple_list_item_1, null)
        val et = EditText(this)
        et.setText(defaultName)
        et.setSelection(defaultName.lastIndexOf('.').takeIf { it > 0 } ?: defaultName.length) // place cursor before extension if present

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 0)
            addView(et, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }

        AlertDialog.Builder(this)
            .setTitle("Rename file (optional)")
            .setMessage("You may rename the file before uploading.")
            .setView(container)
            .setPositiveButton("Upload") { _, _ ->
                val chosen = et.text.toString().trim().ifEmpty { defaultName }
                uploadPickedFile(uri, chosen)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Upload with a provided fileName (already chosen by teacher in dialog).
     * If fileName contains dangerous characters you may sanitize it here.
     */
    private fun uploadPickedFile(uri: Uri, chosenFileName: String) {
        val s = selectedSubject
        if (s == null) {
            toast("Select a subject first")
            return
        }
        val username = session.getUsername() ?: "unknown"
        val name = session.getName() ?: username
        btnUpload.isEnabled = false
        toast("Uploading...")

        // Ensure fileName is safe-ish: remove leading/trailing spaces
        val fileName = chosenFileName.trim().ifEmpty { "note_${System.currentTimeMillis()}" }
        val mime = contentResolver.getType(uri) ?: "application/octet-stream"

        val noteId = db.collection("Notes").document().id
        val path = "notes/${session.getAdminId()}/${s.classId}/${s.id}/${noteId}_${fileName}"
        val ref = storageRef.child(path)

        ref.putFile(uri)
            .addOnSuccessListener {
                ref.downloadUrl.addOnSuccessListener { url ->
                    val note = NoteModel(
                        id = noteId,
                        adminId = session.getAdminId().orEmpty(),
                        classId = s.classId,
                        className = s.section ?: "",
                        subjectId = s.id,
                        subjectName = s.subjectName,
                        uploadedByUsername = username,
                        uploadedByName = name,
                        fileUrl = url.toString(),
                        storagePath = path,
                        fileName = fileName,
                        fileType = mime,
                        createdAt = Timestamp.now()
                    )
                    db.collection("Notes").document(noteId).set(note)
                        .addOnSuccessListener {
                            toast("Uploaded")
                            btnUpload.isEnabled = true
                        }
                        .addOnFailureListener { e ->
                            toast("Save failed: ${e.message}")
                            btnUpload.isEnabled = true
                        }
                }.addOnFailureListener { e ->
                    toast("Failed to get download URL: ${e.message}")
                    btnUpload.isEnabled = true
                }
            }
            .addOnFailureListener { e ->
                toast("Upload failed: ${e.message}")
                btnUpload.isEnabled = true
            }
    }

    /**
     * The rest of the activity is unchanged from previous (subject loading + notes listener + delete, etc.)
     * For completeness the full implementations are below.
     */

    private fun loadAssignedSubjects(preferredClassId: String = "") {
        val username = session.getUsername() ?: return
        val adminId = session.getAdminId() ?: return

        var query = db.collection("Subjects")
            .whereEqualTo("assignedTeacherUsername", username)
            .whereEqualTo("adminId", adminId)

        val incomingClassId = intent.getStringExtra("classId").orEmpty()
        val classFilter = if (incomingClassId.isNotBlank()) incomingClassId else preferredClassId
        if (!classFilter.isNullOrBlank()) {
            query = query.whereEqualTo("classId", classFilter)
        }

        query.addSnapshotListener { snap, err ->
            if (err != null) {
                toast("Failed to load subjects: ${err.message}")
                Log.e(TAG, "loadAssignedSubjects err", err)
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

            if (subjects.isEmpty()) {
                spSubjects.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("No subjects assigned"))
                notesList.clear(); adapter.notifyDataSetChanged()
                tvHeader.text = "No subjects assigned"
                return@addSnapshotListener
            }

            val spinnerDisplay = ArrayList<String>(subjects.size)
            subjects.forEach { spinnerDisplay.add("${it.subjectName}  —  ${it.assignedTeacherName ?: "Loading..."}") }
            spSubjects.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, spinnerDisplay)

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

            var selIndex = 0
            if (!classFilter.isNullOrBlank()) {
                val idx = subjects.indexOfFirst { it.classId == classFilter }
                if (idx >= 0) selIndex = idx
            }
            spSubjects.setSelection(selIndex)

            spSubjects.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    selectedSubject = subjects[position]
                    loadClassForSubject(selectedSubject!!)
                    attachNotesListenerNoIndex()
                }

                override fun onNothingSelected(parent: AdapterView<*>?) {
                    selectedSubject = null
                    notesList.clear(); adapter.notifyDataSetChanged()
                }
            }
        }
    }

    private fun loadClassForSubject(s: SubjectModel) {
        val cid = s.classId
        if (cid.isNullOrBlank()) {
            tvHeader.text = "Subject: ${s.subjectName}"
            return
        }
        if (classMap.containsKey(cid)) {
            val c = classMap[cid]!!
            tvHeader.text = "Class: ${c.name} - ${c.section}  |  Subject: ${s.subjectName}"
            return
        }
        db.collection("Classes").document(cid).get().addOnSuccessListener { doc ->
            if (doc.exists()) {
                val c = ClassModel(id = doc.id, name = doc.getString("name") ?: "", section = doc.getString("section") ?: "")
                classMap[cid] = c
                tvHeader.text = "Class: ${c.name} - ${c.section}  |  Subject: ${s.subjectName}"
            } else {
                tvHeader.text = "Subject: ${s.subjectName}"
            }
        }.addOnFailureListener {
            tvHeader.text = "Subject: ${s.subjectName}"
        }
    }

    private fun attachNotesListenerNoIndex() {
        notesListenerRegistration?.remove()
        notesListenerRegistration = null

        val s = selectedSubject ?: return
        val adminId = session.getAdminId().orEmpty()
        val classId = s.classId
        val subjectId = s.id

        if (adminId.isBlank() || classId.isBlank() || subjectId.isBlank()) {
            toast("Cannot load notes: missing identifiers.")
            return
        }

        val q = db.collection("Notes")
            .whereEqualTo("adminId", adminId)
            .whereEqualTo("classId", classId)
            .whereEqualTo("subjectId", subjectId)

        notesListenerRegistration = q.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.e(TAG, "notes listener failed (noIndex)", err)
                toast("Failed to load notes: ${err.message}")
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
            notesList.clear()
            notesList.addAll(tmp)
            adapter.notifyDataSetChanged()
            Log.d(TAG, "Loaded ${notesList.size} notes (client-sorted)")
        }
    }

    private fun queryName(uri: Uri): String? {
        var name: String? = null
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(nameIndex)
            }
        }
        if (name == null) name = uri.lastPathSegment
        return name
    }

    private fun confirmDelete(note: NoteModel) {
        AlertDialog.Builder(this)
            .setTitle("Delete note")
            .setMessage("Delete ${note.fileName}? This will remove file and metadata.")
            .setPositiveButton("Delete") { _, _ -> deleteNoteAndFile(note) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteNoteAndFile(note: NoteModel) {
        if (note.storagePath.isNotBlank()) {
            storageRef.child(note.storagePath).delete()
                .addOnSuccessListener {
                    db.collection("Notes").document(note.id).delete()
                        .addOnSuccessListener { toast("Deleted") }
                        .addOnFailureListener { e -> toast("Meta delete failed: ${e.message}") }
                }
                .addOnFailureListener { e ->
                    Log.w(TAG, "Storage delete failed for ${note.storagePath}: ${e.message}", e)
                    db.collection("Notes").document(note.id).delete()
                        .addOnSuccessListener { toast("Metadata deleted (file deletion failed)") }
                        .addOnFailureListener { ee -> toast("Delete failed: ${ee.message}") }
                }
        } else {
            try {
                val refFromUrl = FirebaseStorage.getInstance().getReferenceFromUrl(note.fileUrl)
                refFromUrl.delete().addOnSuccessListener {
                    db.collection("Notes").document(note.id).delete().addOnSuccessListener { toast("Deleted") }
                }.addOnFailureListener { e ->
                    db.collection("Notes").document(note.id).delete().addOnSuccessListener {
                        toast("Metadata deleted (couldn't delete file).")
                    }.addOnFailureListener { ee -> toast("Failed delete: ${ee.message}") }
                }
            } catch (e: Exception) {
                db.collection("Notes").document(note.id).delete().addOnSuccessListener {
                    toast("Metadata deleted (no storage ref).")
                }.addOnFailureListener { ee -> toast("Failed delete: ${ee.message}") }
            }
        }
    }

    private fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        super.onDestroy()
        notesListenerRegistration?.remove()
    }
}

package com.example.classconnect.teacherdashboard

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.adapters.TimetableAdapter
import com.example.classconnect.admindashboard.addclass.ClassModel
import com.example.classconnect.models.TimetableModel
import com.example.classconnect.models.SubjectModel
import com.example.classconnect.utils.SessionManager
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import java.util.*

private const val TAG = "TeacherTimetable"

class TeacherTimetableActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private val storageRef = FirebaseStorage.getInstance().reference
    private lateinit var session: SessionManager

    private lateinit var spClasses: Spinner
    private lateinit var spType: Spinner
    private lateinit var btnUpload: Button
    private lateinit var rvTimetables: RecyclerView
    private lateinit var adapter: TimetableAdapter

    private val classList = ArrayList<ClassModel>()
    private val subjects = ArrayList<SubjectModel>()
    private val timetables = ArrayList<TimetableModel>()
    private var selectedClassId: String? = null
    private var selectedClassName: String? = null

    // normalized type values stored in Firestore
    private val typeValues = listOf("regular", "internal", "external")
    // labels shown to user
    private val typeLabels = listOf("Regular Class", "Internal Exam", "External Exam")
    private var selectedType: String = typeValues[0]

    // file picker
    private val pickFileLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? -> uri?.let { onFilePicked(it) } }

    // listener handle
    private var ttListener: com.google.firebase.firestore.ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_teacher_timetable)

        session = SessionManager(this)

        spClasses = findViewById(R.id.spTTClasses)
        spType = findViewById(R.id.spTTType)
        btnUpload = findViewById(R.id.btnUploadTT)
        rvTimetables = findViewById(R.id.rvTimetables)

        // Hide class spinner visually (we pick class automatically)
        spClasses.visibility = View.GONE

        rvTimetables.layoutManager = LinearLayoutManager(this)
        adapter = TimetableAdapter(this, timetables, isTeacher = true, onDelete = { t -> confirmDelete(t) })
        rvTimetables.adapter = adapter

        btnUpload.setOnClickListener { openFileChooser() }

        // ----------------------------
        // Robust spinner setup for types
        // ----------------------------
        val adapterTypes = ArrayAdapter(this, android.R.layout.simple_spinner_item, typeLabels)
        adapterTypes.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spType.adapter = adapterTypes

        // ensure initial selection does not trigger immediate callback unnecessarily
        spType.setSelection(0, false)
        selectedType = typeValues[0]

        // normal onItemSelected to handle user choosing a different option
        spType.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (pos in typeValues.indices) {
                    val newType = typeValues[pos]
                    // only proceed if actual change (prevents duplicate reloads)
                    if (newType != selectedType) {
                        selectedType = newType
                        Log.d(TAG, "Type selected -> pos=$pos selectedType=$selectedType")
                        attachTimetablesListener()
                    } else {
                        // even if same, do a refresh to ensure UI updated
                        Log.d(TAG, "Type selected (same) -> pos=$pos selectedType=$selectedType")
                        attachTimetablesListener()
                    }
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) { /* no-op */ }
        }

        // Touch fallback: if user taps already-selected item, re-open dropdown and refresh listener
        spType.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                val pos = spType.selectedItemPosition
                if (pos in typeValues.indices) {
                    // reassign and refresh (useful when user taps same item)
                    selectedType = typeValues[pos]
                    Log.d(TAG, "spType touched -> pos=$pos selectedType=$selectedType (touch fallback)")
                    attachTimetablesListener()
                }
            }
            // Return false so Spinner still shows dropdown normally
            false
        }

        // ----------------------------
        // Determine class to use
        // ----------------------------
        val incomingClassId = intent.getStringExtra("classId").orEmpty()
        if (incomingClassId.isNotBlank()) {
            selectedClassId = incomingClassId
            fetchClassNameAndShow(selectedClassId!!)
            // initial attach with current selectedType
            attachTimetablesListener()
        } else {
            val sessCid = session.getClassId().orEmpty()
            if (sessCid.isNotBlank()) {
                selectedClassId = sessCid
                fetchClassNameAndShow(selectedClassId!!)
                attachTimetablesListener()
            } else {
                loadAssignedClassesFromSubjectsAndPickDefault()
            }
        }
    }

    private fun loadAssignedClassesFromSubjectsAndPickDefault() {
        val username = session.getUsername() ?: return
        val adminId = session.getAdminId() ?: return

        db.collection("Subjects")
            .whereEqualTo("assignedTeacherUsername", username)
            .whereEqualTo("adminId", adminId)
            .get()
            .addOnSuccessListener { snap ->
                subjects.clear()
                val classIds = LinkedHashSet<String>()
                snap.documents.forEach { d ->
                    val s = d.toObject(SubjectModel::class.java)
                    if (s != null) {
                        s.id = d.id
                        subjects.add(s)
                        if (!s.classId.isNullOrBlank()) classIds.add(s.classId)
                    }
                }

                when (classIds.size) {
                    0 -> {
                        Toast.makeText(this, "No classes found for you. Cannot upload timetables.", Toast.LENGTH_LONG).show()
                        btnUpload.isEnabled = false
                    }
                    1 -> {
                        val cid = classIds.first()
                        selectedClassId = cid
                        fetchClassNameAndShow(cid)
                        attachTimetablesListener()
                    }
                    else -> {
                        val cid = classIds.first()
                        selectedClassId = cid
                        Toast.makeText(this, "Multiple classes assigned — defaulting to first class for upload.", Toast.LENGTH_LONG).show()
                        fetchClassNameAndShow(cid)
                        attachTimetablesListener()
                    }
                }
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "Failed to load assigned classes: ${e.message}", e)
                Toast.makeText(this, "Failed to determine class: ${e.message}", Toast.LENGTH_LONG).show()
                btnUpload.isEnabled = false
            }
    }

    private fun fetchClassNameAndShow(cid: String) {
        db.collection("Classes").document(cid).get()
            .addOnSuccessListener { doc ->
                if (doc.exists()) {
                    val cName = doc.getString("name") ?: cid
                    val cSection = doc.getString("section") ?: ""
                    selectedClassName = if (cSection.isNotBlank()) "$cName - $cSection" else cName
                    // update header if exists
                    findViewById<TextView?>(R.id.tvTTHeader)?.text = "Upload Timetable • $selectedClassName"
                } else {
                    selectedClassName = cid
                    findViewById<TextView?>(R.id.tvTTHeader)?.text = "Upload Timetable • $cid"
                }
            }
            .addOnFailureListener {
                selectedClassName = cid
                findViewById<TextView?>(R.id.tvTTHeader)?.text = "Upload Timetable • $cid"
            }
    }

    private fun openFileChooser() { pickFileLauncher.launch("*/*") }

    private fun onFilePicked(uri: Uri) {
        val orig = queryName(uri) ?: "timetable_${System.currentTimeMillis()}"
        showRenameAndUploadDialog(uri, orig)
    }

    private fun showRenameAndUploadDialog(uri: Uri, defaultName: String) {
        val et = EditText(this)
        et.setText(defaultName)
        et.setSelection(defaultName.lastIndexOf('.').takeIf { it > 0 } ?: defaultName.length)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 0)
            addView(et, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        AlertDialog.Builder(this)
            .setTitle("Rename file (optional)")
            .setView(container)
            .setPositiveButton("Upload") { _, _ ->
                val chosen = et.text.toString().trim().ifEmpty { defaultName }
                uploadTimetable(uri, chosen)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun uploadTimetable(uri: Uri, chosenFileName: String) {
        val classId = selectedClassId
        if (classId.isNullOrBlank()) {
            Toast.makeText(this, "No class selected for upload", Toast.LENGTH_SHORT).show()
            return
        }
        val adminId = session.getAdminId().orEmpty()
        val username = session.getUsername() ?: "unknown"
        val name = session.getName() ?: username

        btnUpload.isEnabled = false
        Toast.makeText(this, "Uploading...", Toast.LENGTH_SHORT).show()

        val fileName = chosenFileName
        val mime = contentResolver.getType(uri) ?: "application/octet-stream"
        val ttId = db.collection("Timetables").document().id
        val path = "timetables/${adminId}/${classId}/${selectedType}/${ttId}_${fileName}"
        val ref = storageRef.child(path)

        ref.putFile(uri)
            .addOnSuccessListener {
                ref.downloadUrl.addOnSuccessListener { url ->
                    db.collection("Classes").document(classId).get().addOnSuccessListener { cdoc ->
                        val cname = cdoc.getString("name") ?: ""
                        val cm = TimetableModel(
                            id = ttId,
                            adminId = adminId,
                            classId = classId,
                            className = cname,
                            uploadedByUsername = username,
                            uploadedByName = name,
                            fileUrl = url.toString(),
                            storagePath = path,
                            fileName = fileName,
                            fileType = mime,
                            timetableType = selectedType,
                            createdAt = Timestamp.now()
                        )
                        db.collection("Timetables").document(ttId).set(cm)
                            .addOnSuccessListener {
                                Toast.makeText(this, "Uploaded", Toast.LENGTH_SHORT).show()
                                btnUpload.isEnabled = true
                            }
                            .addOnFailureListener { e ->
                                Toast.makeText(this, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
                                btnUpload.isEnabled = true
                            }
                    }.addOnFailureListener {
                        btnUpload.isEnabled = true
                        Toast.makeText(this, "Uploaded but failed to save metadata", Toast.LENGTH_LONG).show()
                    }
                }.addOnFailureListener { e ->
                    btnUpload.isEnabled = true
                    Toast.makeText(this, "Failed to get URL: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            .addOnFailureListener { e ->
                btnUpload.isEnabled = true
                Toast.makeText(this, "Upload failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    private fun attachTimetablesListener() {
        ttListener?.remove(); ttListener = null
        val classId = selectedClassId ?: return
        val adminId = session.getAdminId().orEmpty()
        val type = selectedType

        val q = db.collection("Timetables")
            .whereEqualTo("adminId", adminId)
            .whereEqualTo("classId", classId)
            .whereEqualTo("timetableType", type)

        ttListener = q.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.e(TAG, "timetable listener err", err)
                Toast.makeText(this, "Failed to load timetables: ${err.message}", Toast.LENGTH_LONG).show()
                return@addSnapshotListener
            }
            val tmp = ArrayList<TimetableModel>()
            snap?.documents?.forEach { d ->
                try {
                    val t = d.toObject(TimetableModel::class.java)
                    if (t != null) { t.id = d.id; tmp.add(t) }
                } catch (e: Exception) { Log.w(TAG, "parse timetable ${d.id} failed: ${e.message}") }
            }
            tmp.sortByDescending { it.createdAt?.seconds ?: 0L }
            timetables.clear(); timetables.addAll(tmp)
            adapter.notifyDataSetChanged()
        }
    }

    private fun confirmDelete(t: TimetableModel) {
        AlertDialog.Builder(this)
            .setTitle("Delete timetable")
            .setMessage("Delete ${t.fileName}? This will remove file and metadata.")
            .setPositiveButton("Delete") { _, _ -> deleteTimetable(t) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteTimetable(t: TimetableModel) {
        if (t.storagePath.isNotBlank()) {
            storageRef.child(t.storagePath).delete()
                .addOnSuccessListener {
                    db.collection("Timetables").document(t.id).delete().addOnSuccessListener {
                        Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show()
                    }.addOnFailureListener { e -> Toast.makeText(this, "Meta delete failed: ${e.message}", Toast.LENGTH_LONG).show() }
                }.addOnFailureListener { e ->
                    Log.w(TAG, "storage delete failed: ${e.message}")
                    db.collection("Timetables").document(t.id).delete().addOnSuccessListener {
                        Toast.makeText(this, "Metadata deleted (file deletion failed)", Toast.LENGTH_SHORT).show()
                    }
                }
        } else {
            try {
                val ref = FirebaseStorage.getInstance().getReferenceFromUrl(t.fileUrl)
                ref.delete().addOnSuccessListener {
                    db.collection("Timetables").document(t.id).delete().addOnSuccessListener {
                        Toast.makeText(this, "Deleted", Toast.LENGTH_SHORT).show()
                    }
                }.addOnFailureListener { e ->
                    db.collection("Timetables").document(t.id).delete().addOnSuccessListener {
                        Toast.makeText(this, "Metadata deleted (file delete failed)", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                db.collection("Timetables").document(t.id).delete().addOnSuccessListener {
                    Toast.makeText(this, "Metadata deleted", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun queryName(uri: Uri): String? {
        var name: String? = null
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) name = cursor.getString(idx)
        }
        if (name == null) name = uri.lastPathSegment
        return name
    }

    override fun onDestroy() {
        super.onDestroy()
        ttListener?.remove()
    }
}

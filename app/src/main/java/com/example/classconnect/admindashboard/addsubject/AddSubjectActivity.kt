package com.example.classconnect.admindashboard

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.admindashboard.addclass.ClassAdapter
import com.example.classconnect.admindashboard.addclass.ClassModel
import com.example.classconnect.models.SubjectModel
import com.example.classconnect.models.TeacherModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore

class AddSubjectActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    // class list UI
    private lateinit var containerClassList: View
    private lateinit var rvClasses: RecyclerView
    private val classList = ArrayList<ClassModel>()
    private lateinit var classAdapter: ClassAdapter

    // subject view UI
    private lateinit var containerSubjectView: View
    private lateinit var btnBackToClasses: ImageButton
    private lateinit var tvSubjectClassTitle: TextView
    private lateinit var btnAddSubjectInView: Button
    private lateinit var rvSubjects: RecyclerView
    private val subjectList = ArrayList<SubjectModel>()
    private lateinit var subjectAdapter: SubjectAdapter

    // teachers cache
    private val teacherList = ArrayList<TeacherModel>()
    private val teacherNames = ArrayList<String>()
    private val teacherUsernames = ArrayList<String>()

    private var currentClassId: String = ""
    private var currentClassName: String = ""
    private var currentClassSection: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_subject_combined)

        // find views
        containerClassList = findViewById(R.id.containerClassList)
        rvClasses = findViewById(R.id.rvClassesForSubject)
        rvClasses.layoutManager = LinearLayoutManager(this)

        // hide edit/delete buttons for class selection (showActions=false)
        classAdapter = ClassAdapter(
            classList,
            showActions = false,
            onEdit = null,
            onDelete = null,
            onClick = { cls -> openSubjectViewForClass(cls) }
        )
        rvClasses.adapter = classAdapter

        containerSubjectView = findViewById(R.id.containerSubjectView)
        btnBackToClasses = findViewById(R.id.btnBackToClasses)
        tvSubjectClassTitle = findViewById(R.id.tvSubjectClassTitle)
        btnAddSubjectInView = findViewById(R.id.btnAddSubjectInView)
        rvSubjects = findViewById(R.id.rvSubjects)
        rvSubjects.layoutManager = LinearLayoutManager(this)

        subjectAdapter = SubjectAdapter(subjectList,
            onEdit = { s -> showEditSubjectDialog(s) },
            onDelete = { s -> confirmDeleteSubject(s) }
        )
        rvSubjects.adapter = subjectAdapter

        btnBackToClasses.setOnClickListener { showClassList() }
        btnAddSubjectInView.setOnClickListener { showAddSubjectDialog() }

        // Back gesture / back button handler using OnBackPressedDispatcher
        onBackPressedDispatcher.addCallback(this) {
            // if subject view visible, go back to class list, else finish activity
            if (this@AddSubjectActivity::containerSubjectView.isInitialized && containerSubjectView.visibility == View.VISIBLE) {
                showClassList()
            } else {
                // default behaviour - finish the activity
                finish()
            }
        }

        loadClasses()
        loadTeachers()
        showClassList()
    }

    // load classes belonging to admin
    private fun loadClasses() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("Classes")
            .whereEqualTo("adminId", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Toast.makeText(this, "Failed loading classes: ${err.message}", Toast.LENGTH_SHORT).show()
                    return@addSnapshotListener
                }
                classList.clear()
                snap?.documents?.forEach { d ->
                    val c = d.toObject(ClassModel::class.java)
                    if (c != null) {
                        c.id = d.id
                        classList.add(c)
                    }
                }
                classAdapter.notifyDataSetChanged()
            }
    }

    private fun openSubjectViewForClass(cls: ClassModel) {
        currentClassId = cls.id
        currentClassName = cls.name
        currentClassSection = cls.section
        tvSubjectClassTitle.text = "$currentClassName - $currentClassSection"
        containerClassList.visibility = View.GONE
        containerSubjectView.visibility = View.VISIBLE
        loadSubjectsForClass() // load subjects from Subjects collection
    }

    private fun showClassList() {
        currentClassId = ""
        currentClassName = ""
        currentClassSection = ""
        containerSubjectView.visibility = View.GONE
        containerClassList.visibility = View.VISIBLE
        subjectList.clear()
        subjectAdapter.notifyDataSetChanged()
    }

    // load teachers list for assignment
    private fun loadTeachers() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("Teachers")
            .whereEqualTo("adminId", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) return@addSnapshotListener
                teacherList.clear(); teacherNames.clear(); teacherUsernames.clear()
                snap?.documents?.forEach { d ->
                    val t = d.toObject(TeacherModel::class.java)
                    if (t != null) {
                        if (t.username.isEmpty()) t.username = d.id
                        teacherList.add(t)
                        teacherNames.add("${t.name} (${t.username})")
                        teacherUsernames.add(t.username)
                    }
                }
            }
    }

    // load subjects for the selected class (from Subjects collection)
    private fun loadSubjectsForClass() {
        val uid = auth.currentUser?.uid ?: return
        if (currentClassId.isEmpty()) return

        db.collection("Subjects")
            .whereEqualTo("classId", currentClassId)
            .whereEqualTo("adminId", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Toast.makeText(this, "Failed to load subjects: ${err.message}", Toast.LENGTH_SHORT).show()
                    return@addSnapshotListener
                }
                subjectList.clear()
                snap?.documents?.forEach { d ->
                    val s = d.toObject(SubjectModel::class.java)
                    if (s != null) {
                        s.id = d.id
                        subjectList.add(s)
                    }
                }
                subjectAdapter.notifyDataSetChanged()
            }
    }

    // ---- Add Subject ----
    private fun showAddSubjectDialog() {
        if (currentClassId.isEmpty()) { Toast.makeText(this, "Select a class first", Toast.LENGTH_SHORT).show(); return }
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_subject, null)
        val etSubject = view.findViewById<EditText>(R.id.etSubjectName)
        val btnSelectTeacher = view.findViewById<Button>(R.id.btnSelectTeacher)
        val tvSelectedTeacher = view.findViewById<TextView>(R.id.tvSelectedTeacher)

        var selectedTeacherIndex = -1

        btnSelectTeacher.setOnClickListener {
            if (teacherNames.isEmpty()) { Toast.makeText(this, "No teachers available", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            AlertDialog.Builder(this)
                .setTitle("Select Teacher")
                .setSingleChoiceItems(teacherNames.toTypedArray(), selectedTeacherIndex) { _, which -> selectedTeacherIndex = which }
                .setPositiveButton("OK") { _, _ ->
                    if (selectedTeacherIndex >= 0) tvSelectedTeacher.text = teacherNames[selectedTeacherIndex] else tvSelectedTeacher.text = ""
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        AlertDialog.Builder(this)
            .setTitle("Add Subject")
            .setView(view)
            .setPositiveButton("Add") { _, _ ->
                val subjName = etSubject.text.toString().trim()
                if (subjName.isEmpty()) { Toast.makeText(this, "Enter subject name", Toast.LENGTH_SHORT).show(); return@setPositiveButton }
                val uid = auth.currentUser?.uid ?: run { Toast.makeText(this, "No admin logged in", Toast.LENGTH_SHORT).show(); return@setPositiveButton }

                val assignedUsername = if (selectedTeacherIndex >= 0) teacherUsernames[selectedTeacherIndex] else ""
                val assignedName = if (selectedTeacherIndex >= 0) teacherList[selectedTeacherIndex].name else ""

                // create new subject doc and also add subject map to class document's subjects array
                val newRef = db.collection("Subjects").document()
                val subjModel = SubjectModel(
                    id = newRef.id,
                    subjectName = subjName,
                    classId = currentClassId,
                    section = currentClassSection,
                    assignedTeacherUsername = assignedUsername,
                    assignedTeacherName = assignedName,
                    adminId = uid
                )

                // Prepare a map representation to store inside Classes.{classId}.subjects array
                val subjMap = mapOf(
                    "id" to subjModel.id,
                    "subjectName" to subjModel.subjectName,
                    "assignedTeacherUsername" to subjModel.assignedTeacherUsername,
                    "assignedTeacherName" to subjModel.assignedTeacherName
                )

                // Transaction: create subject doc and update class's subjects array
                db.runTransaction { tx ->
                    tx.set(newRef, subjModel)
                    val classRef = db.collection("Classes").document(currentClassId)
                    tx.update(classRef, "subjects", FieldValue.arrayUnion(subjMap))
                    null
                }.addOnSuccessListener {
                    Toast.makeText(this, "Subject added", Toast.LENGTH_SHORT).show()
                    // refresh subjects list will happen via snapshot listener
                }.addOnFailureListener { e ->
                    Toast.makeText(this, "Failed to add subject: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---- Edit Subject ----
    private fun showEditSubjectDialog(s: SubjectModel) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_subject, null)
        val etSubject = view.findViewById<EditText>(R.id.etSubjectName)
        val btnSelectTeacher = view.findViewById<Button>(R.id.btnSelectTeacher)
        val tvSelectedTeacher = view.findViewById<TextView>(R.id.tvSelectedTeacher)

        etSubject.setText(s.subjectName)
        tvSelectedTeacher.text = if (s.assignedTeacherName.isNotEmpty()) s.assignedTeacherName else ""

        var selectedTeacherIndex = -1
        if (s.assignedTeacherUsername.isNotEmpty()) selectedTeacherIndex = teacherUsernames.indexOf(s.assignedTeacherUsername)

        btnSelectTeacher.setOnClickListener {
            if (teacherNames.isEmpty()) { Toast.makeText(this, "No teachers available", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
            AlertDialog.Builder(this)
                .setTitle("Select Teacher")
                .setSingleChoiceItems(teacherNames.toTypedArray(), selectedTeacherIndex) { _, which -> selectedTeacherIndex = which }
                .setPositiveButton("OK") { _, _ ->
                    if (selectedTeacherIndex >= 0) tvSelectedTeacher.text = teacherNames[selectedTeacherIndex] else tvSelectedTeacher.text = ""
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        AlertDialog.Builder(this)
            .setTitle("Edit Subject")
            .setView(view)
            .setPositiveButton("Update") { _, _ ->
                val newName = etSubject.text.toString().trim()
                if (newName.isEmpty()) { Toast.makeText(this, "Enter subject name", Toast.LENGTH_SHORT).show(); return@setPositiveButton }
                val uid = auth.currentUser?.uid ?: run { Toast.makeText(this, "No admin logged in", Toast.LENGTH_SHORT).show(); return@setPositiveButton }

                val assignedUsername = if (selectedTeacherIndex >= 0) teacherUsernames[selectedTeacherIndex] else ""
                val assignedName = if (selectedTeacherIndex >= 0) teacherList[selectedTeacherIndex].name else ""

                val subjRef = db.collection("Subjects").document(s.id)
                val classRef = db.collection("Classes").document(currentClassId)

                // old map to remove from class array
                val oldMap = mapOf(
                    "id" to s.id,
                    "subjectName" to s.subjectName,
                    "assignedTeacherUsername" to s.assignedTeacherUsername,
                    "assignedTeacherName" to s.assignedTeacherName
                )

                // new map to add
                val newMap = mapOf(
                    "id" to s.id,
                    "subjectName" to newName,
                    "assignedTeacherUsername" to assignedUsername,
                    "assignedTeacherName" to assignedName
                )

                // run transaction to update subject doc and update class's subjects array (remove old, add new)
                db.runTransaction { tx ->
                    // update subject doc
                    tx.update(subjRef, mapOf(
                        "subjectName" to newName,
                        "assignedTeacherUsername" to assignedUsername,
                        "assignedTeacherName" to assignedName
                    ))
                    // arrayRemove old and arrayUnion new (do both inside transaction)
                    tx.update(classRef, "subjects", FieldValue.arrayRemove(oldMap))
                    tx.update(classRef, "subjects", FieldValue.arrayUnion(newMap))
                    null
                }.addOnSuccessListener {
                    Toast.makeText(this, "Subject updated", Toast.LENGTH_SHORT).show()
                }.addOnFailureListener { e ->
                    Toast.makeText(this, "Failed to update subject: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // ---- Delete Subject ----
    private fun confirmDeleteSubject(s: SubjectModel) {
        val uid = auth.currentUser?.uid ?: return
        if (s.adminId != uid) { Toast.makeText(this, "Not authorized", Toast.LENGTH_SHORT).show(); return }

        AlertDialog.Builder(this)
            .setTitle("Delete Subject")
            .setMessage("Delete subject ${s.subjectName}?")
            .setPositiveButton("Delete") { _, _ ->
                val subjRef = db.collection("Subjects").document(s.id)
                val classRef = db.collection("Classes").document(currentClassId)
                val subjMap = mapOf(
                    "id" to s.id,
                    "subjectName" to s.subjectName,
                    "assignedTeacherUsername" to s.assignedTeacherUsername,
                    "assignedTeacherName" to s.assignedTeacherName
                )

                // Transaction: delete subject doc and remove from class subjects array
                db.runTransaction { tx ->
                    tx.delete(subjRef)
                    tx.update(classRef, "subjects", FieldValue.arrayRemove(subjMap))
                    null
                }.addOnSuccessListener {
                    Toast.makeText(this, "Subject deleted", Toast.LENGTH_SHORT).show()
                }.addOnFailureListener { e ->
                    Toast.makeText(this, "Failed to delete subject: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    // removed deprecated onBackPressed(); using dispatcher above.
}

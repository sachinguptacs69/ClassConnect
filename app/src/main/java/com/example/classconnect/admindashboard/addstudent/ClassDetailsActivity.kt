package com.example.classconnect.admindashboard

import android.app.AlertDialog
import android.app.DatePickerDialog
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.models.StudentModel
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.*

private const val TAG = "ClassDetailsActivity"

class ClassDetailsActivity : AppCompatActivity() {

    private val db: FirebaseFirestore = FirebaseFirestore.getInstance()
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()

    private lateinit var rvStudents: RecyclerView
    private lateinit var btnAddStudent: android.widget.Button
    private lateinit var tvTitle: android.widget.TextView

    private val studentList = ArrayList<StudentModel>()
    private lateinit var adapter: StudentAdapter

    private var classId: String = ""
    private var className: String = ""
    private var classSection: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_class_details)

        classId = intent.getStringExtra("classId") ?: ""
        className = intent.getStringExtra("className") ?: ""
        classSection = intent.getStringExtra("classSection") ?: ""

        tvTitle = findViewById(R.id.tvClassTitle)
        rvStudents = findViewById(R.id.rvStudents)
        btnAddStudent = findViewById(R.id.btnAddStudentToClass)

        updateTitleCount(0) // initial

        rvStudents.layoutManager = LinearLayoutManager(this)
        adapter = StudentAdapter(
            studentList,
            showActions = true,
            onEdit = { s -> showEditStudentDialog(s) },
            onDelete = { s -> confirmDeleteStudent(s) }
        )
        rvStudents.adapter = adapter

        btnAddStudent.setOnClickListener { showAddStudentDialog() }

        loadStudents()
    }

    private fun updateTitleCount(count: Int) {
        val title = if (className.isNotBlank() || classSection.isNotBlank()) {
            "$className - $classSection"
        } else {
            "Class Details"
        }
        tvTitle.text = "$title  (Total Students: $count)"
    }

    private fun loadStudents() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            Log.w(TAG, "No admin logged in; aborting loadStudents")
            Toast.makeText(this, "No admin logged in", Toast.LENGTH_SHORT).show()
            return
        }

        if (classId.isBlank()) {
            Log.w(TAG, "Missing classId; cannot load students")
            Toast.makeText(this, "Missing classId (cannot load students)", Toast.LENGTH_LONG).show()
            return
        }

        Log.d(TAG, "Loading students (client sort) for classId=$classId adminId=$uid")

        db.collection("Students")
            .whereEqualTo("classId", classId)
            .whereEqualTo("adminId", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.e(TAG, "Students query failed: ${err.message}", err)
                    Toast.makeText(this, "Failed to load students: ${err.message}", Toast.LENGTH_LONG).show()
                    return@addSnapshotListener
                }

                if (snap == null) {
                    Log.w(TAG, "Students snapshot is null")
                    studentList.clear()
                    adapter.notifyDataSetChanged()
                    updateTitleCount(0)
                    return@addSnapshotListener
                }

                studentList.clear()
                val tmp = ArrayList<Pair<StudentModel, Int>>()

                snap.documents.forEach { d ->
                    try {
                        val first = d.getString("firstName") ?: ""
                        val last = d.getString("lastName") ?: ""
                        val father = d.getString("fatherName") ?: ""
                        val dob = d.getString("dob") ?: ""
                        val gender = d.getString("gender") ?: ""
                        val classIdField = d.getString("classId") ?: ""
                        val section = d.getString("section") ?: ""
                        val username = d.getString("username") ?: d.id
                        val password = d.getString("password") ?: ""
                        val adminIdField = d.getString("adminId") ?: ""

                        val rollRaw = d.get("rollNo")
                        val rollNum = parseRollToInt(rollRaw)

                        val student = StudentModel(
                            firstName = first,
                            lastName = last,
                            fatherName = father,
                            rollNo = rollNum,
                            dob = dob,
                            gender = gender,
                            classId = classIdField,
                            section = section,
                            username = username,
                            password = password,
                            adminId = adminIdField
                        )

                        tmp.add(Pair(student, rollNum))
                    } catch (ex: Exception) {
                        Log.e(TAG, "Error parsing student doc ${d.id}: ${ex.message}", ex)
                    }
                }

                // sort ascending by rollNo (invalid rolls -> large int -> end)
                tmp.sortWith(compareBy({ it.second }, { it.first.firstName }))
                tmp.forEach { pair -> studentList.add(pair.first) }

                adapter.notifyDataSetChanged()
                updateTitleCount(studentList.size)
                Log.d(TAG, "Loaded ${studentList.size} students (client-sorted).")
            }
    }

    /** parse various firestore types to Int; invalid -> large int so sorts last */
    private fun parseRollToInt(value: Any?): Int {
        if (value == null) return Int.MAX_VALUE / 2
        return try {
            when (value) {
                is Long -> value.toInt()
                is Int -> value
                is Double -> value.toInt()
                is Float -> value.toInt()
                is String -> value.trim().toIntOrNull() ?: Int.MAX_VALUE / 2
                else -> {
                    Log.w(TAG, "Unexpected rollNo type: ${value::class.java.simpleName} value=$value")
                    Int.MAX_VALUE / 2
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse rollNo: $value", e)
            Int.MAX_VALUE / 2
        }
    }

    private fun showAddStudentDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_student, null)
        val etFirst = view.findViewById<EditText>(R.id.etFirstName)
        val etLast = view.findViewById<EditText>(R.id.etLastName)
        val etFather = view.findViewById<EditText>(R.id.etFatherName)
        val etRoll = view.findViewById<EditText>(R.id.etRollNo)
        val etDob = view.findViewById<EditText>(R.id.etDob)
        val spGender = view.findViewById<Spinner>(R.id.spGender)
        val etUsername = view.findViewById<EditText>(R.id.etUsername)
        val etPassword = view.findViewById<EditText>(R.id.etPassword)

        // setup DOB datepicker
        etDob.isFocusable = false
        etDob.isClickable = true
        etDob.setOnClickListener { pickDateIntoEditText(etDob) }

        // gender spinner already provided in layout (adapter set in xml or we set here)
        if (spGender.adapter == null) {
            val arr = arrayOf("Male", "Female", "Other")
            spGender.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, arr)
        }

        AlertDialog.Builder(this)
            .setTitle("Add Student")
            .setView(view)
            .setPositiveButton("Add") { _, _ ->
                try {
                    val first = etFirst.text.toString().trim()
                    val last = etLast.text.toString().trim()
                    val father = etFather.text.toString().trim()
                    val rollStr = etRoll.text.toString().trim()
                    val dob = etDob.text.toString().trim()
                    val gender = spGender.selectedItem?.toString() ?: ""
                    val username = etUsername.text.toString().trim()
                    val password = etPassword.text.toString().trim()

                    if (first.isEmpty() || rollStr.isEmpty() || username.isEmpty() || password.isEmpty()) {
                        Toast.makeText(this, "Please fill required fields", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }

                    val roll = try { rollStr.toInt() } catch (e: NumberFormatException) {
                        Toast.makeText(this, "Roll number must be numeric", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }

                    val uid = auth.currentUser?.uid
                    if (uid == null) {
                        Toast.makeText(this, "No admin logged in", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }

                    val usernameRef = db.collection("Usernames").document(username)
                    val studentRef = db.collection("Students").document(username)
                    val teacherRef = db.collection("Teachers").document(username)
                    val rollRef = db.collection("Classes").document(classId).collection("Rolls").document(roll.toString())
                    val classDocRef = db.collection("Classes").document(classId)

                    db.runTransaction { tx ->
                        val unameSnap = tx.get(usernameRef)
                        if (unameSnap.exists()) throw Exception("USERNAME_EXISTS")

                        val studSnap = tx.get(studentRef)
                        if (studSnap.exists()) throw Exception("STUDENT_DOC_EXISTS")
                        val teachSnap = tx.get(teacherRef)
                        if (teachSnap.exists()) throw Exception("TEACHER_DOC_EXISTS")

                        val rollSnap = tx.get(rollRef)
                        if (rollSnap.exists()) throw Exception("ROLL_EXISTS")

                        val unameData = hashMapOf(
                            "role" to "student",
                            "ownerAdminId" to uid,
                            "createdAt" to Timestamp.now()
                        )
                        tx.set(usernameRef, unameData)

                        val rollData = hashMapOf(
                            "username" to username,
                            "reservedAt" to Timestamp.now(),
                            "ownerAdminId" to uid
                        )
                        tx.set(rollRef, rollData)

                        val studentData = hashMapOf(
                            "firstName" to first,
                            "lastName" to last,
                            "fatherName" to father,
                            "rollNo" to roll,
                            "dob" to dob,
                            "gender" to gender,
                            "classId" to classId,
                            "section" to classSection,
                            "username" to username,
                            "password" to password,
                            "adminId" to uid
                        )
                        tx.set(studentRef, studentData)

                        // Add a lightweight summary to Classes/{classId}.students array
                        val studentSummary = hashMapOf(
                            "id" to username,
                            "firstName" to first,
                            "lastName" to last,
                            "rollNo" to roll,
                            "gender" to gender,
                            "username" to username
                        )
                        tx.update(classDocRef, "students", FieldValue.arrayUnion(studentSummary))

                        null
                    }.addOnSuccessListener {
                        Toast.makeText(this@ClassDetailsActivity, "Student added", Toast.LENGTH_SHORT).show()
                    }.addOnFailureListener { e ->
                        Log.e(TAG, "Add student transaction failed: ${e.message}", e)
                        val msg = when (e.message) {
                            "USERNAME_EXISTS" -> "Username already taken"
                            "STUDENT_DOC_EXISTS", "TEACHER_DOC_EXISTS" -> "Username already exists in users"
                            "ROLL_EXISTS" -> "Roll already used in this class"
                            else -> "Failed to add student: ${e.message}"
                        }
                        Toast.makeText(this@ClassDetailsActivity, msg, Toast.LENGTH_LONG).show()
                    }
                } catch (ex: Exception) {
                    Log.e(TAG, "Unexpected error in Add dialog: ${ex.message}", ex)
                    Toast.makeText(this, "Unexpected error: ${ex.message}", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun pickDateIntoEditText(target: EditText) {
        // show DatePickerDialog, put yyyy-MM-dd or dd-MM-yyyy as you prefer
        val cal = Calendar.getInstance()
        val listener = DatePickerDialog.OnDateSetListener { _, year, month, dayOfMonth ->
            val selCal = Calendar.getInstance()
            selCal.set(year, month, dayOfMonth)
            val fmt = SimpleDateFormat("dd-MM-yyyy", Locale.getDefault())
            target.setText(fmt.format(selCal.time))
        }
        DatePickerDialog(this, listener, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun confirmDeleteStudent(s: StudentModel) {
        val uid = auth.currentUser?.uid ?: return
        if (s.adminId != uid) {
            Toast.makeText(this, "You are not authorized to delete this student", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Delete Student")
            .setMessage("Are you sure you want to delete ${s.firstName} ${s.lastName}?")
            .setPositiveButton("Delete") { _, _ -> deleteStudentAndReservations(s) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteStudentAndReservations(s: StudentModel) {
        val usernameRef = db.collection("Usernames").document(s.username)
        val studentRef = db.collection("Students").document(s.username)
        val rollRef = db.collection("Classes").document(classId).collection("Rolls").document(s.rollNo.toString())
        val classDocRef = db.collection("Classes").document(classId)

        db.runTransaction { tx ->
            val studentSnap = tx.get(studentRef)
            if (!studentSnap.exists()) throw Exception("STUDENT_NOT_FOUND")
            val owner = studentSnap.getString("adminId")
            val uid = auth.currentUser?.uid
            if (uid == null || owner != uid) throw Exception("NOT_AUTHORIZED")

            // delete student document, username and roll reservation
            tx.delete(studentRef)
            tx.delete(usernameRef)
            tx.delete(rollRef)

            // remove summary from class students array
            val studentSummary = hashMapOf(
                "id" to s.username,
                "firstName" to s.firstName,
                "lastName" to s.lastName,
                "rollNo" to s.rollNo,
                "gender" to s.gender,
                "username" to s.username
            )
            tx.update(classDocRef, "students", FieldValue.arrayRemove(studentSummary))

            null
        }.addOnSuccessListener {
            Toast.makeText(this@ClassDetailsActivity, "Student deleted", Toast.LENGTH_SHORT).show()
        }.addOnFailureListener { e ->
            Log.e(TAG, "Delete transaction failed: ${e.message}", e)
            val msg = when (e.message) {
                "STUDENT_NOT_FOUND" -> "Student not found"
                "NOT_AUTHORIZED" -> "Not authorized"
                else -> "Failed to delete: ${e.message}"
            }
            Toast.makeText(this@ClassDetailsActivity, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showEditStudentDialog(s: StudentModel) {
        val uid = auth.currentUser?.uid ?: return
        if (s.adminId != uid) {
            Toast.makeText(this, "You are not authorized to edit this student", Toast.LENGTH_SHORT).show()
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.dialog_add_student, null)
        val etFirst = view.findViewById<EditText>(R.id.etFirstName)
        val etLast = view.findViewById<EditText>(R.id.etLastName)
        val etFather = view.findViewById<EditText>(R.id.etFatherName)
        val etRoll = view.findViewById<EditText>(R.id.etRollNo)
        val etDob = view.findViewById<EditText>(R.id.etDob)
        val spGender = view.findViewById<Spinner>(R.id.spGender)
        val etUsername = view.findViewById<EditText>(R.id.etUsername)
        val etPassword = view.findViewById<EditText>(R.id.etPassword)

        etFirst.setText(s.firstName)
        etLast.setText(s.lastName)
        etFather.setText(s.fatherName)
        etRoll.setText(s.rollNo.toString())
        etDob.setText(s.dob)
        etUsername.setText(s.username)
        etUsername.isEnabled = false
        etPassword.setText(s.password)

        // init gender spinner
        val arr = arrayOf("Male", "Female", "Other")
        spGender.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, arr)
        val index = arr.indexOf(s.gender).coerceAtLeast(0)
        spGender.setSelection(index)

        etDob.isFocusable = false
        etDob.isClickable = true
        etDob.setOnClickListener { pickDateIntoEditText(etDob) }

        AlertDialog.Builder(this)
            .setTitle("Edit Student")
            .setView(view)
            .setPositiveButton("Update") { _, _ ->
                try {
                    val first = etFirst.text.toString().trim()
                    val last = etLast.text.toString().trim()
                    val father = etFather.text.toString().trim()
                    val rollStr = etRoll.text.toString().trim()
                    val dob = etDob.text.toString().trim()
                    val gender = spGender.selectedItem?.toString() ?: ""
                    val password = etPassword.text.toString().trim()

                    if (first.isEmpty() || rollStr.isEmpty()) {
                        Toast.makeText(this, "Please fill required fields", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }

                    val newRoll = try { rollStr.toInt() } catch (e: NumberFormatException) {
                        Toast.makeText(this, "Roll number must be numeric", Toast.LENGTH_SHORT).show()
                        return@setPositiveButton
                    }

                    val classDocRef = db.collection("Classes").document(classId)
                    val studentRef = db.collection("Students").document(s.username)

                    if (newRoll != s.rollNo) {
                        // swap roll: use transaction (already implemented earlier). Also update classroom students array.
                        val newRollRef = db.collection("Classes").document(classId).collection("Rolls").document(newRoll.toString())
                        val oldRollRef = db.collection("Classes").document(classId).collection("Rolls").document(s.rollNo.toString())

                        db.runTransaction { tx ->
                            val newRollSnap = tx.get(newRollRef)
                            if (newRollSnap.exists()) throw Exception("ROLL_EXISTS")

                            val studentSnap = tx.get(studentRef)
                            if (!studentSnap.exists()) throw Exception("STUDENT_NOT_FOUND")
                            val owner = studentSnap.getString("adminId")
                            if (owner != uid) throw Exception("NOT_AUTHORIZED")

                            val rollData = hashMapOf(
                                "username" to s.username,
                                "reservedAt" to Timestamp.now(),
                                "ownerAdminId" to uid
                            )
                            tx.set(newRollRef, rollData)
                            tx.delete(oldRollRef)

                            val map = hashMapOf<String, Any>(
                                "firstName" to first,
                                "lastName" to last,
                                "fatherName" to father,
                                "rollNo" to newRoll,
                                "dob" to dob,
                                "gender" to gender,
                                "password" to password
                            )
                            tx.update(studentRef, map)

                            // Update class students array: remove old summary and add new summary
                            val oldSummary = hashMapOf(
                                "id" to s.username,
                                "firstName" to s.firstName,
                                "lastName" to s.lastName,
                                "rollNo" to s.rollNo,
                                "gender" to s.gender,
                                "username" to s.username
                            )
                            val newSummary = hashMapOf(
                                "id" to s.username,
                                "firstName" to first,
                                "lastName" to last,
                                "rollNo" to newRoll,
                                "gender" to gender,
                                "username" to s.username
                            )
                            tx.update(classDocRef, "students", FieldValue.arrayRemove(oldSummary))
                            tx.update(classDocRef, "students", FieldValue.arrayUnion(newSummary))

                            null
                        }.addOnSuccessListener {
                            Toast.makeText(this@ClassDetailsActivity, "Student updated", Toast.LENGTH_SHORT).show()
                        }.addOnFailureListener { e ->
                            Log.e(TAG, "Edit (swap roll) failed: ${e.message}", e)
                            val msg = when (e.message) {
                                "ROLL_EXISTS" -> "Roll number already used in this class"
                                "STUDENT_NOT_FOUND" -> "Student not found"
                                "NOT_AUTHORIZED" -> "Not authorized"
                                else -> "Failed: ${e.message}"
                            }
                            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        }
                    } else {
                        // simple update: update student doc AND update class array summary in a transaction to keep consistency
                        db.runTransaction { tx ->
                            val studentSnap = tx.get(studentRef)
                            if (!studentSnap.exists()) throw Exception("STUDENT_NOT_FOUND")
                            val owner = studentSnap.getString("adminId")
                            if (owner != uid) throw Exception("NOT_AUTHORIZED")

                            val map = hashMapOf<String, Any>(
                                "firstName" to first,
                                "lastName" to last,
                                "fatherName" to father,
                                "dob" to dob,
                                "gender" to gender,
                                "password" to password
                            )
                            tx.update(studentRef, map)

                            // update class students array: replace summary (remove old, add new)
                            val oldSummary = hashMapOf(
                                "id" to s.username,
                                "firstName" to s.firstName,
                                "lastName" to s.lastName,
                                "rollNo" to s.rollNo,
                                "gender" to s.gender,
                                "username" to s.username
                            )
                            val newSummary = hashMapOf(
                                "id" to s.username,
                                "firstName" to first,
                                "lastName" to last,
                                "rollNo" to s.rollNo,
                                "gender" to gender,
                                "username" to s.username
                            )
                            tx.update(classDocRef, "students", FieldValue.arrayRemove(oldSummary))
                            tx.update(classDocRef, "students", FieldValue.arrayUnion(newSummary))

                            null
                        }.addOnSuccessListener {
                            Toast.makeText(this@ClassDetailsActivity, "Student updated", Toast.LENGTH_SHORT).show()
                        }.addOnFailureListener { e ->
                            Log.e(TAG, "Edit (simple) failed: ${e.message}", e)
                            val msg = when (e.message) {
                                "STUDENT_NOT_FOUND" -> "Student not found"
                                "NOT_AUTHORIZED" -> "Not authorized"
                                else -> "Failed to update: ${e.message}"
                            }
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                        }
                    }
                } catch (ex: Exception) {
                    Log.e(TAG, "Unexpected error in edit dialog: ${ex.message}", ex)
                    Toast.makeText(this, "Unexpected error: ${ex.message}", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}

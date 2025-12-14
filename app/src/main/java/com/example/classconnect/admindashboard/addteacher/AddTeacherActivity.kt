package com.example.classconnect.admindashboard

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.models.TeacherModel
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class AddTeacherActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private val teacherList = ArrayList<TeacherModel>()
    private lateinit var adapter: TeacherAdapter

    private lateinit var etName: EditText
    private lateinit var etQual: EditText
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnAdd: Button
    private lateinit var rvTeachers: RecyclerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_teacher)

        etName = findViewById(R.id.etTeacherName)
        etQual = findViewById(R.id.etQualification)
        etUsername = findViewById(R.id.etTeacherUsername)
        etPassword = findViewById(R.id.etTeacherPassword)
        btnAdd = findViewById(R.id.btnAddTeacher)
        rvTeachers = findViewById(R.id.rvTeachers)

        rvTeachers.layoutManager = LinearLayoutManager(this)
        adapter = TeacherAdapter(teacherList,
            onEdit = { t -> showEditDialog(t) },
            onDelete = { t -> confirmDeleteTeacher(t) }
        )
        rvTeachers.adapter = adapter

        btnAdd.setOnClickListener { addTeacherWithReservation() }

        loadTeachers()
    }

    private fun loadTeachers() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("Teachers")
            .whereEqualTo("adminId", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Toast.makeText(this, "Error: ${err.message}", Toast.LENGTH_SHORT).show()
                    return@addSnapshotListener
                }
                teacherList.clear()
                snap?.documents?.forEach { d ->
                    val t = d.toObject(TeacherModel::class.java)
                    if (t != null) {
                        if (t.username.isEmpty()) t.username = d.id
                        teacherList.add(t)
                    }
                }
                adapter.notifyDataSetChanged()
            }
    }

    /**
     * Robust transaction:
     * - ensure Usernames/{username} does NOT exist
     * - ensure Teachers/{username} and Students/{username} do NOT exist
     * - then set Usernames/{username} and Teachers/{username}
     */
    private fun addTeacherWithReservation() {
        val name = etName.text.toString().trim()
        val qual = etQual.text.toString().trim()
        val username = etUsername.text.toString().trim()
        val password = etPassword.text.toString().trim()

        if (name.isEmpty() || username.isEmpty() || password.isEmpty()) {
            Toast.makeText(this, "Please fill required fields (name, username, password)", Toast.LENGTH_SHORT).show()
            return
        }

        val uid = auth.currentUser?.uid
        if (uid == null) {
            Toast.makeText(this, "No admin logged in", Toast.LENGTH_SHORT).show()
            return
        }

        val usernameRef = db.collection("Usernames").document(username)
        val teacherRef = db.collection("Teachers").document(username)
        val studentRef = db.collection("Students").document(username)

        db.runTransaction { tx ->
            // Check reservation presence
            val unameSnap = tx.get(usernameRef)
            if (unameSnap.exists()) throw Exception("USERNAME_EXISTS")

            // Check target docs presence
            val tSnap = tx.get(teacherRef)
            if (tSnap.exists()) throw Exception("TEACHER_DOC_EXISTS")
            val sSnap = tx.get(studentRef)
            if (sSnap.exists()) throw Exception("STUDENT_DOC_EXISTS")

            // Reserve username
            val unameData = hashMapOf(
                "role" to "teacher",
                "ownerAdminId" to uid,
                "createdAt" to Timestamp.now()
            )
            tx.set(usernameRef, unameData)

            // Create teacher doc
            val teacherData = hashMapOf(
                "name" to name,
                "qualification" to qual,
                "username" to username,
                "password" to password,
                "adminId" to uid
            )
            tx.set(teacherRef, teacherData)

            null
        }.addOnSuccessListener {
            Toast.makeText(this@AddTeacherActivity, "Teacher added successfully", Toast.LENGTH_SHORT).show()
            etName.text?.clear(); etQual.text?.clear(); etUsername.text?.clear(); etPassword.text?.clear()
        }.addOnFailureListener { e ->
            val msg = when (e.message) {
                "USERNAME_EXISTS" -> "Username already taken"
                "TEACHER_DOC_EXISTS", "STUDENT_DOC_EXISTS" -> "Username already exists in users"
                else -> "Failed to add teacher: ${e.message}"
            }
            Toast.makeText(this@AddTeacherActivity, msg, Toast.LENGTH_LONG).show()
        }
    }

    private fun confirmDeleteTeacher(t: TeacherModel) {
        val uid = auth.currentUser?.uid ?: return
        if (t.adminId != uid) {
            Toast.makeText(this, "You are not authorized to delete this teacher", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("Delete Teacher")
            .setMessage("Delete ${t.name} (${t.username}) ?")
            .setPositiveButton("Delete") { _, _ -> deleteTeacherAndUsername(t) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * Delete both teacher and username reservation atomically
     */
    private fun deleteTeacherAndUsername(t: TeacherModel) {
        val usernameRef = db.collection("Usernames").document(t.username)
        val teacherRef = db.collection("Teachers").document(t.username)

        db.runTransaction { tx ->
            val teacherSnap = tx.get(teacherRef)
            if (!teacherSnap.exists()) throw Exception("TEACHER_NOT_FOUND")
            val owner = teacherSnap.getString("adminId")
            val uid = auth.currentUser?.uid
            if (uid == null || owner != uid) throw Exception("NOT_AUTHORIZED")

            tx.delete(teacherRef)
            tx.delete(usernameRef)
            null
        }.addOnSuccessListener {
            Toast.makeText(this@AddTeacherActivity, "Teacher deleted", Toast.LENGTH_SHORT).show()
        }.addOnFailureListener { e ->
            val msg = when (e.message) {
                "TEACHER_NOT_FOUND" -> "Teacher not found"
                "NOT_AUTHORIZED" -> "Not authorized"
                else -> "Failed to delete: ${e.message}"
            }
            Toast.makeText(this@AddTeacherActivity, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showEditDialog(t: TeacherModel) {
        val uid = auth.currentUser?.uid ?: return
        if (t.adminId != uid) {
            Toast.makeText(this, "Not authorized to edit", Toast.LENGTH_SHORT).show()
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.dialog_edit_teacher, null)
        val etName = view.findViewById<EditText>(R.id.etEditTeacherName)
        val etQual = view.findViewById<EditText>(R.id.etEditQualification)
        val etPassword = view.findViewById<EditText>(R.id.etEditPassword)

        etName.setText(t.name); etQual.setText(t.qualification); etPassword.setText(t.password)

        AlertDialog.Builder(this)
            .setTitle("Edit Teacher")
            .setView(view)
            .setPositiveButton("Update") { _, _ ->
                val map = hashMapOf<String, Any>(
                    "name" to etName.text.toString().trim(),
                    "qualification" to etQual.text.toString().trim(),
                    "password" to etPassword.text.toString().trim()
                )
                db.collection("Teachers").document(t.username)
                    .update(map)
                    .addOnSuccessListener { Toast.makeText(this, "Teacher updated", Toast.LENGTH_SHORT).show() }
                    .addOnFailureListener { e -> Toast.makeText(this, "Failed: ${e.message}", Toast.LENGTH_SHORT).show() }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}

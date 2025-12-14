package com.example.classconnect.admindashboard.addclass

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
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class CreateClassActivity : AppCompatActivity() {

    private lateinit var etClassName: EditText
    private lateinit var etSection: EditText
    private lateinit var etBranch: EditText
    private lateinit var btnCreateClass: Button
    private lateinit var rvClasses: RecyclerView

    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    private val classList = ArrayList<ClassModel>()
    private lateinit var adapter: ClassAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_create_class)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        etClassName = findViewById(R.id.etClassName)
        etSection = findViewById(R.id.etSection)
        etBranch = findViewById(R.id.etBranch)
        btnCreateClass = findViewById(R.id.btnCreateClass)
        rvClasses = findViewById(R.id.rvClasses)

        rvClasses.layoutManager = LinearLayoutManager(this)
        adapter = ClassAdapter(classList,
            onEdit = { cls -> showEditDialog(cls) },
            onDelete = { cls -> confirmDelete(cls) },
            onClick = { cls -> openClassDetails(cls) }
        )
        rvClasses.adapter = adapter

        btnCreateClass.setOnClickListener {
            createClass()
        }

        loadClasses()
    }

    private fun createClass() {
        val name = etClassName.text.toString().trim()
        val section = etSection.text.toString().trim()
        val branch = etBranch.text.toString().trim()

        if (name.isEmpty() || section.isEmpty()) {
            Toast.makeText(this, "Please enter class name and section", Toast.LENGTH_SHORT).show()
            return
        }

        val uid = auth.currentUser?.uid
        if (uid == null) {
            Toast.makeText(this, "No admin logged in", Toast.LENGTH_SHORT).show()
            return
        }

        // create new document with auto id
        val newRef = db.collection("Classes").document()
        val cls = ClassModel(
            id = newRef.id,
            name = name,
            section = section,
            branch = branch,
            adminId = uid
        )

        newRef.set(cls)
            .addOnSuccessListener {
                Toast.makeText(this, "Class created", Toast.LENGTH_SHORT).show()
                etClassName.text?.clear()
                etSection.text?.clear()
                etBranch.text?.clear()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "Failed to create class: ${e.message}", Toast.LENGTH_SHORT).show()
            }
    }

    private fun loadClasses() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("Classes")
            .whereEqualTo("adminId", uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Toast.makeText(this, "Error: ${error.message}", Toast.LENGTH_SHORT).show()
                    return@addSnapshotListener
                }
                classList.clear()
                snapshot?.documents?.forEach { doc ->
                    val cls = doc.toObject(ClassModel::class.java)
                    cls?.id = doc.id
                    cls?.let { classList.add(it) }
                }
                adapter.notifyDataSetChanged()
            }
    }

    private fun confirmDelete(cls: ClassModel) {
        AlertDialog.Builder(this)
            .setTitle("Delete Class")
            .setMessage("Are you sure you want to delete ${cls.name} - ${cls.section}? This will delete the class document.")
            .setPositiveButton("Delete") { _, _ -> deleteClass(cls) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteClass(cls: ClassModel) {
        db.collection("Classes").document(cls.id)
            .delete()
            .addOnSuccessListener { Toast.makeText(this, "Class deleted", Toast.LENGTH_SHORT).show() }
            .addOnFailureListener { e -> Toast.makeText(this, "Failed: ${e.message}", Toast.LENGTH_SHORT).show() }
    }

    private fun showEditDialog(cls: ClassModel) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_edit_class, null)
        val etName = view.findViewById<EditText>(R.id.etEditClassName)
        val etSection = view.findViewById<EditText>(R.id.etEditSection)
        val etBranch = view.findViewById<EditText>(R.id.etEditBranch)

        etName.setText(cls.name)
        etSection.setText(cls.section)
        etBranch.setText(cls.branch)

        AlertDialog.Builder(this)
            .setTitle("Edit Class")
            .setView(view)
            .setPositiveButton("Update") { _, _ ->
                val map = hashMapOf<String, Any>(
                    "name" to etName.text.toString().trim(),
                    "section" to etSection.text.toString().trim(),
                    "branch" to etBranch.text.toString().trim()
                )
                db.collection("Classes").document(cls.id)
                    .update(map)
                    .addOnSuccessListener { Toast.makeText(this, "Updated", Toast.LENGTH_SHORT).show() }
                    .addOnFailureListener { e -> Toast.makeText(this, "Failed: ${e.message}", Toast.LENGTH_SHORT).show() }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openClassDetails(cls: ClassModel) {
        // When admin taps a class you can open ClassDetailsActivity to manage students/subjects.
        // For now we just show a toast. Replace this with Intent to open details screen.
        Toast.makeText(this, "Open details for ${cls.name} - ${cls.section}", Toast.LENGTH_SHORT).show()

        // Example:
        // val i = Intent(this, ClassDetailsActivity::class.java)
        // i.putExtra("classId", cls.id)
        // i.putExtra("className", cls.name)
        // i.putExtra("classSection", cls.section)
        // startActivity(i)
    }
}

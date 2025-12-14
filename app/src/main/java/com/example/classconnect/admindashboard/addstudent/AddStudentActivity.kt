package com.example.classconnect.admindashboard

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.admindashboard.addclass.ClassAdapter
import com.example.classconnect.admindashboard.addclass.ClassModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore


class AddStudentActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private lateinit var rvClasses: RecyclerView
    private val classList = ArrayList<ClassModel>()
    private lateinit var adapter: ClassAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_add_student)

        rvClasses = findViewById(R.id.rvClassesForStudents)
        rvClasses.layoutManager = LinearLayoutManager(this)

        // Hide edit/delete actions in this screen (select-only)
        adapter = ClassAdapter(
            classList,
            showActions = false,
            onEdit = null,
            onDelete = null,
            onClick = { cls -> openClassDetails(cls) }
        )
        rvClasses.adapter = adapter

        loadClasses()
    }

    private fun loadClasses() {
        val uid = auth.currentUser?.uid
        if (uid == null) {
            Toast.makeText(this, "No admin logged in", Toast.LENGTH_SHORT).show()
            return
        }

        db.collection("Classes")
            .whereEqualTo("adminId", uid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Toast.makeText(this, "Error loading classes: ${err.message}", Toast.LENGTH_SHORT).show()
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
                adapter.notifyDataSetChanged()
            }
    }

    private fun openClassDetails(cls: ClassModel) {
        val i = Intent(this, ClassDetailsActivity::class.java)
        i.putExtra("classId", cls.id)
        i.putExtra("className", cls.name)
        i.putExtra("classSection", cls.section)
        startActivity(i)
    }
}

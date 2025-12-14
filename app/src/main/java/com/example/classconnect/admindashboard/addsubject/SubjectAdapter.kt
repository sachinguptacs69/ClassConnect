package com.example.classconnect.admindashboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.models.SubjectModel

class SubjectAdapter(
    private val items: List<SubjectModel>,
    private val onEdit: (SubjectModel) -> Unit,
    private val onDelete: (SubjectModel) -> Unit
) : RecyclerView.Adapter<SubjectAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvSubjectName)
        val tvTeacher: TextView = view.findViewById(R.id.tvAssignedTeacher)
        val btnEdit: ImageButton = view.findViewById(R.id.btnEditSubject)
        val btnDelete: ImageButton = view.findViewById(R.id.btnDeleteSubject)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_subject, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val s = items[position]
        holder.tvName.text = s.subjectName
        holder.tvTeacher.text = if (s.assignedTeacherName.isNullOrEmpty()) "Teacher: Not assigned" else "Teacher: ${s.assignedTeacherName}"
        holder.btnEdit.setOnClickListener { onEdit(s) }
        holder.btnDelete.setOnClickListener { onDelete(s) }
    }

    override fun getItemCount(): Int = items.size
}

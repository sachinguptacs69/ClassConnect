package com.example.classconnect.admindashboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.models.TeacherModel

class TeacherAdapter(
    private val items: List<TeacherModel>,
    private val onEdit: (TeacherModel) -> Unit,
    private val onDelete: (TeacherModel) -> Unit
) : RecyclerView.Adapter<TeacherAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvTeacherName)
        val tvUsername: TextView = view.findViewById(R.id.tvTeacherUsername)
        val tvQual: TextView = view.findViewById(R.id.tvTeacherQualification)
        val btnEdit: ImageButton = view.findViewById(R.id.btnEditTeacher)
        val btnDelete: ImageButton = view.findViewById(R.id.btnDeleteTeacher)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_teacher, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val t = items[position]
        holder.tvName.text = t.name
        holder.tvUsername.text = t.username
        holder.tvQual.text = if (t.qualification.isEmpty()) "Qualification: N/A" else "Qualification: ${t.qualification}"

        holder.btnEdit.setOnClickListener { onEdit(t) }
        holder.btnDelete.setOnClickListener { onDelete(t) }

        // Optional: click item to view more or assign to subject
        holder.itemView.setOnClickListener {
            // Do nothing by default
        }
    }

    override fun getItemCount(): Int = items.size
}

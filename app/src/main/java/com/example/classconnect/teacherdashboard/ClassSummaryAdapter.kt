package com.example.classconnect.teacherdashboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R

class ClassSummaryAdapter(
    private val items: MutableList<TeacherDashboardActivity.ClassSummary>,
    private val onClick: (TeacherDashboardActivity.ClassSummary) -> Unit
) : RecyclerView.Adapter<ClassSummaryAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView = view.findViewById(R.id.tvClassTitleItem)
        val tvSubjects: TextView = view.findViewById(R.id.tvSubjectsItem)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_class_summary, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val summary = items[position]

        // Title
        holder.tvTitle.text = "${summary.classModel.name} - ${summary.classModel.section}"

        // Subjects
        val subjects = summary.subjects.mapNotNull { it.subjectName?.trim() }.filter { it.isNotEmpty() }
        holder.tvSubjects.text = if (subjects.isEmpty()) {
            "No subjects assigned"
        } else {
            "Subjects: ${subjects.joinToString(", ")}"
        }

        // Safe click listener
        holder.itemView.setOnClickListener {
            val pos = holder.adapterPosition
            if (pos != RecyclerView.NO_POSITION) {
                onClick(summary)
            }
        }
    }

    override fun getItemCount(): Int = items.size

    // Helper: update data dynamically
    fun updateData(newItems: List<TeacherDashboardActivity.ClassSummary>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }
}

package com.example.classconnect.admindashboard

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.models.StudentModel

class StudentAdapter(
    private val items: List<StudentModel>,
    private val showActions: Boolean = true,
    private val onEdit: ((StudentModel) -> Unit)? = null,
    private val onDelete: ((StudentModel) -> Unit)? = null
) : RecyclerView.Adapter<StudentAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView? = view.findViewById(R.id.tvStudentName)
        val tvSub: TextView? = view.findViewById(R.id.tvStudentSub)
        val btnEdit: ImageButton? = view.findViewById(R.id.btnEditStudent)
        val btnDelete: ImageButton? = view.findViewById(R.id.btnDeleteStudent)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_student, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val s = items[position]
        holder.tvName?.text = "${s.firstName} ${s.lastName}".trim()
        val rollText = try { s.rollNo.toString() } catch (_: Exception) { "N/A" }
        val genderText = if (s.gender.isNotEmpty()) " | ${s.gender}" else ""
        holder.tvSub?.text = "Roll: $rollText$genderText | DOB: ${s.dob} | Username: ${s.username}"

        if (showActions) {
            holder.btnEdit?.visibility = View.VISIBLE
            holder.btnDelete?.visibility = View.VISIBLE
            holder.btnEdit?.setOnClickListener { onEdit?.invoke(s) }
            holder.btnDelete?.setOnClickListener { onDelete?.invoke(s) }
        } else {
            holder.btnEdit?.visibility = View.GONE
            holder.btnDelete?.visibility = View.GONE
            holder.btnEdit?.setOnClickListener(null)
            holder.btnDelete?.setOnClickListener(null)
        }
    }

    override fun getItemCount(): Int = items.size
}

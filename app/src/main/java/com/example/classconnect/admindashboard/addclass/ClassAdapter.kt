package com.example.classconnect.admindashboard.addclass

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R

class ClassAdapter(
    private val items: List<ClassModel>,
    private val showActions: Boolean = true,
    private val onEdit: ((ClassModel) -> Unit)? = null,
    private val onDelete: ((ClassModel) -> Unit)? = null,
    private val onClick: (ClassModel) -> Unit
) : RecyclerView.Adapter<ClassAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvTitle: TextView? = view.findViewById(R.id.tvClassTitle)
        val tvSub: TextView? = view.findViewById(R.id.tvSub)
        val btnEdit: ImageButton? = view.findViewById(R.id.btnEditClass)
        val btnDelete: ImageButton? = view.findViewById(R.id.btnDeleteClass)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_class, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val cls = items[position]
        holder.tvTitle?.text = "${cls.name} - ${cls.section}"
        holder.tvSub?.text = if (cls.branch.isNullOrEmpty()) "Branch: N/A" else "Branch: ${cls.branch}"

        if (showActions) {
            holder.btnEdit?.visibility = View.VISIBLE
            holder.btnDelete?.visibility = View.VISIBLE
            holder.btnEdit?.setOnClickListener { onEdit?.invoke(cls) }
            holder.btnDelete?.setOnClickListener { onDelete?.invoke(cls) }
        } else {
            holder.btnEdit?.visibility = View.GONE
            holder.btnDelete?.visibility = View.GONE
            holder.btnEdit?.setOnClickListener(null)
            holder.btnDelete?.setOnClickListener(null)
        }

        holder.itemView.setOnClickListener { onClick(cls) }
    }

    override fun getItemCount(): Int = items.size
}

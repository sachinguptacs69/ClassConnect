package com.example.classconnect.adapters

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.models.TimetableModel
import java.text.SimpleDateFormat
import java.util.*

class TimetableAdapter(
    private val ctx: Context,
    private val items: MutableList<TimetableModel>,
    private val isTeacher: Boolean = false,
    private val onDelete: ((TimetableModel) -> Unit)? = null
) : RecyclerView.Adapter<TimetableAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvTTName)
        val tvMeta: TextView = view.findViewById(R.id.tvTTMeta)
        val btnView: Button = view.findViewById(R.id.btnViewTT)
        val btnDelete: ImageButton? = view.findViewById(R.id.btnDeleteTT)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_timetable_row, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val t = items[position]
        holder.tvName.text = t.fileName.ifEmpty { "Timetable ${t.id.take(6)}" }
        val sdf = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault())
        val time = t.createdAt?.let { sdf.format(Date(it.seconds * 1000)) } ?: "-"
        holder.tvMeta.text = "${t.timetableType.capitalize()} • By: ${t.uploadedByName.ifEmpty { t.uploadedByUsername }} • $time"

        holder.btnView.setOnClickListener {
            if (t.fileUrl.isNotBlank()) {
                try {
                    val i = Intent(Intent.ACTION_VIEW, Uri.parse(t.fileUrl))
                    ctx.startActivity(Intent.createChooser(i, "Open timetable"))
                } catch (e: Exception) {
                    Toast.makeText(ctx, "Cannot open file: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(ctx, "File URL missing", Toast.LENGTH_SHORT).show()
            }
        }

        if (isTeacher) {
            holder.btnDelete?.visibility = View.VISIBLE
            holder.btnDelete?.setOnClickListener { onDelete?.invoke(t) }
        } else {
            holder.btnDelete?.visibility = View.GONE
        }
    }

    override fun getItemCount(): Int = items.size

    fun update(newList: List<TimetableModel>) {
        items.clear()
        items.addAll(newList)
        notifyDataSetChanged()
    }
}

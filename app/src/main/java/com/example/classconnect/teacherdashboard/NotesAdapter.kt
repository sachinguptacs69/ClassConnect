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
import com.example.classconnect.models.NoteModel
import java.text.SimpleDateFormat
import java.util.*

class NotesAdapter(
    private val ctx: Context,
    private val items: MutableList<NoteModel>,
    private val isTeacher: Boolean = false,
    private val onDelete: ((NoteModel) -> Unit)? = null
) : RecyclerView.Adapter<NotesAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvNoteName)
        val tvMeta: TextView = view.findViewById(R.id.tvNoteMeta)
        val btnView: Button = view.findViewById(R.id.btnViewNote)
        val btnDelete: ImageButton? = view.findViewById(R.id.btnDeleteNote)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_note_row, parent, false)
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val n = items[position]
        holder.tvName.text = n.fileName.ifEmpty { "Note ${n.id.take(6)}" }
        val sdf = SimpleDateFormat("dd MMM yyyy HH:mm", Locale.getDefault())
        val time = n.createdAt?.let { sdf.format(Date(it.seconds * 1000)) } ?: "-"
        holder.tvMeta.text = "By: ${n.uploadedByName.ifEmpty { n.uploadedByUsername }}  •  $time  •  ${n.fileType}"

        // View / Download action: open URL in browser or PDF viewer
        holder.btnView.setOnClickListener {
            if (n.fileUrl.isNotEmpty()) {
                try {
                    val i = Intent(Intent.ACTION_VIEW, Uri.parse(n.fileUrl))
                    // use chooser
                    ctx.startActivity(Intent.createChooser(i, "Open note"))
                } catch (e: Exception) {
                    Toast.makeText(ctx, "Cannot open file: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(ctx, "File URL missing", Toast.LENGTH_SHORT).show()
            }
        }

        if (isTeacher) {
            holder.btnDelete?.visibility = View.VISIBLE
            holder.btnDelete?.setOnClickListener {
                onDelete?.invoke(n)
            }
        } else {
            holder.btnDelete?.visibility = View.GONE
        }
    }

    override fun getItemCount(): Int = items.size

    fun update(newList: List<NoteModel>) {
        items.clear()
        items.addAll(newList)
        notifyDataSetChanged()
    }
}

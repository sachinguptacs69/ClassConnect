package com.example.classconnect.studentdashboard

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.classconnect.R
import com.example.classconnect.utils.SessionManager
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import java.text.SimpleDateFormat
import java.util.*
import kotlin.collections.ArrayList

private const val TAG = "SubjectSessions"

class SubjectSessionsActivity : AppCompatActivity() {

    private val db = FirebaseFirestore.getInstance()
    private lateinit var session: SessionManager

    private lateinit var tvTitle: TextView
    private lateinit var rvSessions: RecyclerView
    private lateinit var progress: ProgressBar
    private lateinit var tvEmpty: TextView

    private val items = ArrayList<SessionUi>()
    private lateinit var adapter: SessionsAdapter

    // keep listener registrations so we can remove them onDestroy
    private val presentListeners = mutableMapOf<String, ListenerRegistration>()

    private var subjectId = ""
    private var subjectName = ""
    private var username = ""
    private var classId = ""
    private var adminId = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_subject_sessions)

        session = SessionManager(this)
        username = session.getUsername()
        classId = session.getClassId()
        adminId = session.getAdminId()

        subjectId = intent.getStringExtra("subjectId") ?: ""
        subjectName = intent.getStringExtra("subjectName") ?: ""

        tvTitle = findViewById(R.id.tvSubjectSessionsTitle)
        rvSessions = findViewById(R.id.rvSubjectSessions)
        progress = findViewById(R.id.progressSessions)
        tvEmpty = findViewById(R.id.tvSessionsEmpty)

        tvTitle.text = subjectName.ifEmpty { "Sessions" }

        rvSessions.layoutManager = LinearLayoutManager(this)
        adapter = SessionsAdapter()
        rvSessions.adapter = adapter

        prepareAndLoad()
    }

    private fun prepareAndLoad() {
        if (subjectId.isBlank()) {
            Toast.makeText(this, "Subject id missing", Toast.LENGTH_LONG).show()
            Log.e(TAG, "subjectId blank; intent extras=${intent.extras}")
            finish(); return
        }

        // if class/admin missing try student doc
        if (classId.isBlank() || adminId.isBlank()) {
            if (username.isBlank()) {
                Toast.makeText(this, "Session expired. Login again.", Toast.LENGTH_LONG).show()
                finish(); return
            }
            progress.visibility = View.VISIBLE
            db.collection("Students").document(username).get()
                .addOnSuccessListener { sd ->
                    progress.visibility = View.GONE
                    classId = classId.ifBlank { sd.getString("classId") ?: "" }
                    adminId = adminId.ifBlank { sd.getString("adminId") ?: "" }
                    if (classId.isBlank() || adminId.isBlank()) {
                        Toast.makeText(this, "Class/Admin info unavailable", Toast.LENGTH_LONG).show()
                        finish()
                    } else loadSessions()
                }
                .addOnFailureListener { e ->
                    progress.visibility = View.GONE
                    Log.e(TAG, "Failed read student doc: ${e.message}", e)
                    Toast.makeText(this, "Failed to load user info: ${e.message}", Toast.LENGTH_LONG).show()
                    finish()
                }
        } else {
            loadSessions()
        }
    }

    /**
     * IMPORTANT: We intentionally do NOT use orderBy(...) on the server query,
     * to avoid composite-index requirement. We sort client-side by createdAt timestamp.
     */
    private fun loadSessions() {
        progress.visibility = View.VISIBLE
        tvEmpty.visibility = View.GONE

        // clear prior listeners
        presentListeners.forEach { (_, reg) -> reg.remove() }
        presentListeners.clear()

        items.clear()
        adapter.setItems(emptyList())

        db.collection("AttendanceSessions")
            .whereEqualTo("subjectId", subjectId)
            .whereEqualTo("classId", classId)
            .whereEqualTo("adminId", adminId)
            .get()
            .addOnSuccessListener { snap ->
                progress.visibility = View.GONE
                val docs = snap.documents
                if (docs.isEmpty()) {
                    tvEmpty.visibility = View.VISIBLE
                    adapter.setItems(emptyList())
                    return@addOnSuccessListener
                }

                // prepare items with timestamps; we will sort them client-side
                val temp = ArrayList<SessionUi>()
                docs.forEach { d ->
                    val sessionId = d.id
                    val createdTs = d.getTimestamp("createdAt") ?: Timestamp.now()
                    val createdMillis = createdTs.seconds * 1000L + (createdTs.nanoseconds / 1000000L)
                    val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                    val createdStr = try { sdf.format(Date(createdMillis)) } catch (ex: Exception) { createdMillis.toString() }

                    // initialize with present=false; listener will update presence in realtime
                    temp.add(SessionUi(sessionId, createdStr, createdMillis, present = false))
                }

                // sort by createdMillis descending (latest first)
                temp.sortByDescending { it.createdMillis }
                items.addAll(temp)
                adapter.setItems(items)

                // attach snapshot listeners to each present doc for the current user
                items.forEachIndexed { idx, s ->
                    val presentDocRef = db.collection("AttendanceSessions").document(s.id).collection("present").document(username)
                    val reg = presentDocRef.addSnapshotListener { docSnap, err ->
                        if (err != null) {
                            Log.w(TAG, "present listener error for ${s.id}: ${err.message}")
                            return@addSnapshotListener
                        }
                        val isPresent = docSnap?.exists() == true
                        // update the item in-place and notify adapter
                        val pos = items.indexOfFirst { it.id == s.id }
                        if (pos >= 0) {
                            items[pos].present = isPresent
                            runOnUiThread { adapter.notifyItemChanged(pos) }
                        }
                    }
                    presentListeners[s.id] = reg
                }
            }
            .addOnFailureListener { e ->
                progress.visibility = View.GONE
                Log.e(TAG, "Failed to load AttendanceSessions: ${e.message}", e)
                Toast.makeText(this, "Failed to load sessions: ${e.message}. Check rules/indexes/network.", Toast.LENGTH_LONG).show()
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        // remove listeners
        presentListeners.forEach { (_, reg) -> reg.remove() }
        presentListeners.clear()
    }

    // data + adapter
    data class SessionUi(val id: String, val createdStr: String, val createdMillis: Long, var present: Boolean)

    inner class SessionsAdapter : RecyclerView.Adapter<SessionsAdapter.VH>() {
        private val rows = ArrayList<SessionUi>()
        inner class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvDate: TextView = v.findViewById(R.id.tvSessionDate)
            val tvStatus: TextView = v.findViewById(R.id.tvSessionStatus)
        }
        override fun onCreateViewHolder(parent: android.view.ViewGroup, viewType: Int): VH {
            val v = layoutInflater.inflate(R.layout.item_session_row, parent, false)
            return VH(v)
        }
        override fun onBindViewHolder(holder: VH, position: Int) {
            val r = rows[position]
            holder.tvDate.text = r.createdStr
            // if your item layout has a RadioButton instead of TextView, change this accordingly:
            holder.tvStatus.text = if (r.present) "Present" else "Absent"
            holder.tvStatus.setTextColor(if (r.present) resources.getColor(android.R.color.holo_green_dark) else resources.getColor(android.R.color.holo_red_dark))
        }
        override fun getItemCount(): Int = rows.size
        fun setItems(list: List<SessionUi>) {
            rows.clear(); rows.addAll(list); notifyDataSetChanged()
        }
    }
}

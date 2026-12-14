package com.zarifsharker.vecna.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.zarifsharker.vecna.R
import com.zarifsharker.vecna.Settings
import com.zarifsharker.vecna.service.VecnaService
import com.zarifsharker.vecna.service.VecnaService.Companion.Phase
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatFragment : Fragment() {

    private data class Msg(val text: String, val fromUser: Boolean, val time: String)

    private val messages = mutableListOf<Msg>()
    private lateinit var adapter: RecyclerView.Adapter<RecyclerView.ViewHolder>
    private lateinit var settings: Settings
    private var list: RecyclerView? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, state: Bundle?): View {
        val root = inflater.inflate(R.layout.fragment_chat, container, false)
        settings = Settings(requireContext())
        list = root.findViewById(R.id.messageList)
        val empty = root.findViewById<TextView>(R.id.emptyState)
        adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val v = inflater.inflate(R.layout.item_chat_message, parent, false)
                return object : RecyclerView.ViewHolder(v) {}
            }
            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val m = messages[position]
                val bubble = holder.itemView.findViewById<TextView>(R.id.bubble)
                val time = holder.itemView.findViewById<TextView>(R.id.time)
                val avatar = holder.itemView.findViewById<android.widget.ImageView>(R.id.avatar)
                avatar?.setImageBitmap(com.zarifsharker.vecna.ui.ProfilePicture.load(requireContext()))
                bubble.text = m.text
                time.text = m.time
                val row = holder.itemView as android.widget.LinearLayout
                row.gravity = if (m.fromUser) Gravity.END else Gravity.START
                bubble.setBackgroundColor(if (m.fromUser) 0xFF2A2A30.toInt() else 0xFF1F1B2E.toInt())
            }
            override fun getItemCount() = messages.size
        }
        list?.layoutManager = LinearLayoutManager(requireContext())
        list?.adapter = adapter

        fun refreshEmpty() { empty.visibility = if (messages.isEmpty()) View.VISIBLE else View.GONE }

        val speaker = root.findViewById<MaterialSwitch>(R.id.speakerToggle)
        speaker.isChecked = settings.ttsEnabled
        speaker.setOnCheckedChangeListener { _, v -> settings.ttsEnabled = v }

        val stop = root.findViewById<MaterialButton>(R.id.stopButton)
        val thinking = root.findViewById<ProgressBar>(R.id.thinking)
        val input = root.findViewById<EditText>(R.id.input)
        val send = root.findViewById<MaterialButton>(R.id.sendButton)

        fun updateState() {
            val working = VecnaService.running && VecnaService.phase == Phase.WORKING
            thinking.visibility = if (working) View.VISIBLE else View.GONE
            stop.visibility = if (working) View.VISIBLE else View.GONE
        }

        stop.setOnClickListener {
            if (VecnaService.running) requireContext().startService(Intent(requireContext(), VecnaService::class.java).setAction(VecnaService.ACTION_STOP_TASK))
        }

        send.setOnClickListener {
            val text = input.text.toString().trim()
            if (text.isEmpty()) return@setOnClickListener
            val t = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            messages.add(Msg(text, true, t))
            adapter.notifyItemInserted(messages.size - 1)
            list?.scrollToPosition(messages.size - 1)
            input.setText("")
            refreshEmpty()
            VecnaService.start(requireContext(), VecnaService.ACTION_RUN, text)
            updateState()
        }

        VecnaService.statusListener = {
            activity?.runOnUiThread {
                updateState()
                val last = VecnaService.lastResult
                if (last != null && messages.isNotEmpty() && messages.last().fromUser) {
                    val t = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                    messages.add(Msg(last, false, t))
                    adapter.notifyItemInserted(messages.size - 1)
                    list?.scrollToPosition(messages.size - 1)
                    refreshEmpty()
                }
            }
        }

        refreshEmpty()
        updateState()
        return root
    }

    override fun onDestroyView() {
        super.onDestroyView()
        VecnaService.statusListener = null
        list = null
    }
}

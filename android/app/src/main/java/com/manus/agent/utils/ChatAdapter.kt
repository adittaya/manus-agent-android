package com.manus.agent.utils

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.manus.agent.R

class ChatAdapter(private val messages: List<Message>) :
    RecyclerView.Adapter<ChatAdapter.ViewHolder>() {

    private val USER = 0
    private val AI = 1

    override fun getItemViewType(position: Int): Int =
        if (messages[position].isUser) USER else AI

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val layout = if (viewType == USER) R.layout.item_message_user else R.layout.item_message_ai
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val msg = messages[position]

        if (msg.toolUse != null) {
            renderToolUse(holder, msg)
        } else {
            val displayText = msg.content.ifBlank {
                if (msg.isStreaming) "" else ""
            }
            holder.textView.text = displayText
            holder.textView.visibility = View.VISIBLE
        }

        holder.senderLabel.text = if (msg.isUser) "You" else "Agent"

        val typingDots = holder.itemView.findViewById<TextView>(R.id.typingIndicator)
        if (typingDots != null) {
            typingDots.visibility = if (msg.toolUse != null || (msg.isStreaming && msg.content.isBlank())) View.VISIBLE else View.GONE
        }
    }

    private fun renderToolUse(holder: ViewHolder, msg: Message) {
        val toolName = msg.toolUse ?: "tool"
        val icon = when (toolName) {
            "browse" -> "\uD83C\uDF10"
            "python" -> "\uD83D\uDCBB"
            "bash" -> "\uD83D\uDD11"
            "read" -> "\uD83D\uDCD6"
            "write" -> "\u270F\uFE0F"
            "think" -> "\uD83E\uDDE0"
            "done" -> "\u2705"
            else -> "\u2699\uFE0F"
        }
        val label = toolName.replaceFirstChar { it.uppercase() }
        val isSuccess = msg.content.contains("Done", ignoreCase = true) && !msg.content.contains("Failed", ignoreCase = true)

        val bgColor = if (isSuccess) "#1A30D158" else if (msg.isStreaming) "#1A0A84FF" else "#1AFF453A"
        val textColor = if (isSuccess) "#30D158" else if (msg.isStreaming) "#0A84FF" else "#FF453A"

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 12f
            setColor(android.graphics.Color.parseColor(bgColor))
        }

        val bubble = holder.itemView.findViewById<LinearLayout>(R.id.messageBubble)
        if (bubble != null) {
            bubble.background = bg
        }

        holder.textView.text = if (msg.isStreaming) "$icon $label..." else "$icon $label ${if (isSuccess) "Done" else "Failed"}"
        holder.textView.visibility = View.VISIBLE
        holder.textView.setTextColor(android.graphics.Color.parseColor(textColor))
    }

    override fun getItemCount() = messages.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val textView: TextView = view.findViewById(R.id.messageText)
        val senderLabel: TextView = view.findViewById(R.id.senderLabel)
    }
}

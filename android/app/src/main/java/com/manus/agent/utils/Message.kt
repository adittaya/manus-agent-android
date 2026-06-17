package com.manus.agent.utils

data class Message(
    val content: String,
    val isUser: Boolean,
    val isStreaming: Boolean = false,
    val toolUse: String? = null
) {
    fun copy(content: String = this.content, isStreaming: Boolean = this.isStreaming, toolUse: String? = this.toolUse) =
        Message(content, isUser, isStreaming, toolUse)
}

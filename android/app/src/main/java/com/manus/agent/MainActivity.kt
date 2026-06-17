package com.manus.agent

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.manus.agent.utils.ChatAdapter
import com.manus.agent.utils.Message
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

class MainActivity : AppCompatActivity() {

    private lateinit var vncWebView: WebView
    private lateinit var bottomSheet: View
    private lateinit var messageList: RecyclerView
    private lateinit var chatInput: TextInputEditText
    private lateinit var sendBtn: MaterialButton
    private lateinit var fullscreenVncBtn: ImageButton
    private lateinit var agentStatusDot: ImageView
    private lateinit var agentStatusText: TextView

    private lateinit var chatAdapter: ChatAdapter
    private val messages = mutableListOf<Message>()

    private var httpServer: NanoHTTPD? = null
    private val scope = CoroutineScope(Dispatchers.Main)
    private lateinit var bottomSheetBehavior: BottomSheetBehavior<View>

    private val healthReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val healthy = intent.getBooleanExtra("healthy", false)
            runOnUiThread { updateAgentStatus(healthy) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        vncWebView = findViewById(R.id.vncWebView)
        bottomSheet = findViewById(R.id.bottomSheet)
        messageList = findViewById(R.id.messageList)
        chatInput = findViewById(R.id.chatInput)
        sendBtn = findViewById(R.id.sendBtn)
        fullscreenVncBtn = findViewById(R.id.fullscreenVncBtn)
        agentStatusDot = findViewById(R.id.agentStatusDot)
        agentStatusText = findViewById(R.id.agentStatusText)

        bottomSheetBehavior = BottomSheetBehavior.from(bottomSheet)
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_COLLAPSED

        setupWebView()
        setupChat()
        startLocalServer()
        startSandbox()

        LocalBroadcastManager.getInstance(this)
            .registerReceiver(healthReceiver, IntentFilter(SandboxService.BROADCAST_HEALTH))

        fullscreenVncBtn.setOnClickListener {
            startActivity(Intent(this, VncActivity::class.java))
        }
    }

    private fun updateAgentStatus(healthy: Boolean) {
        val tint = if (healthy) "#30D158" else "#FF453A"
        val text = if (healthy) "Online" else "Offline"
        try {
            val dotBg = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setSize(8, 8)
                setColor(android.graphics.Color.parseColor(tint))
            }
            agentStatusDot.background = dotBg
        } catch (_: Exception) {}
        agentStatusText.text = text
    }

    override fun onDestroy() {
        httpServer?.stop()
        LocalBroadcastManager.getInstance(this).unregisterReceiver(healthReceiver)
        super.onDestroy()
    }

    private fun startSandbox() {
        val intent = Intent(this, SandboxService::class.java).apply {
            action = SandboxService.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun setupWebView() {
        vncWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            mediaPlaybackRequiresUserGesture = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            }
        }

        vncWebView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                view?.visibility = View.VISIBLE
            }
        }
        vncWebView.webChromeClient = WebChromeClient()

        vncWebView.postDelayed({
            val port = httpServer?.listeningPort ?: 18080
            vncWebView.loadUrl("http://127.0.0.1:$port/vnc_lite.html?host=127.0.0.1&port=6080&encrypt=0&autoconnect=1")
        }, 2000)
    }

    private fun startLocalServer() {
        try {
            httpServer = object : NanoHTTPD(18080) {
                override fun serve(session: NanoHTTPD.IHTTPSession): Response {
                    val uri = session.uri
                    val filePath = "noVnc${if (uri == "/") "/vnc_lite.html" else uri}"

                    return try {
                        val inputStream = assets.open(filePath)
                        val mime = when {
                            filePath.endsWith(".html") -> "text/html"
                            filePath.endsWith(".js") -> "application/javascript"
                            filePath.endsWith(".css") -> "text/css"
                            filePath.endsWith(".png") -> "image/png"
                            filePath.endsWith(".woff2") -> "font/woff2"
                            else -> "application/octet-stream"
                        }
                        val bytes = inputStream.readBytes()
                        newFixedLengthResponse(Response.Status.OK, mime, ByteArrayInputStream(bytes), bytes.size.toLong())
                    } catch (e: Exception) {
                        newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "Not found")
                    }
                }
            }
            httpServer?.start()
        } catch (e: Exception) {
            Toast.makeText(this, "Local server error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun setupChat() {
        chatAdapter = ChatAdapter(messages)
        messageList.layoutManager = LinearLayoutManager(this).apply {
            stackFromEnd = true
        }
        messageList.adapter = chatAdapter

        sendBtn.setOnClickListener {
            val text = chatInput.text?.toString()?.trim()
            if (!text.isNullOrBlank()) sendMessage(text)
        }
    }

    private fun sendMessage(text: String) {
        messages.add(Message(text, isUser = true))
        chatAdapter.notifyItemInserted(messages.size - 1)
        messageList.smoothScrollToPosition(messages.size - 1)
        chatInput.text?.clear()

        bottomSheetBehavior.state = BottomSheetBehavior.STATE_HALF_EXPANDED

        val userMsgIdx = messages.size - 1
        messages.add(Message("", isUser = false, isStreaming = true))
        chatAdapter.notifyItemInserted(messages.size - 1)

        scope.launch {
            executeAgentLoop(text, userMsgIdx)
        }
    }

    private suspend fun executeAgentLoop(userQuery: String, userMsgIdx: Int) {
        val messagesJson = JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", getSystemPrompt())
            })
            put(JSONObject().apply {
                put("role", "user")
                put("content", userQuery)
            })
        }

        val apiKey = getApiKey()
        var accumulatedContent = ""

        for (round in 0 until 10) {
            try {
                val fullText = withContext(Dispatchers.IO) {
                    callNvidiaApi(apiKey, messagesJson) { delta ->
                        accumulatedContent += delta
                        val aiMsgIdx = messages.size - 1
                        withContext(Dispatchers.Main) {
                            messages[aiMsgIdx] = messages[aiMsgIdx].copy(content = accumulatedContent)
                            chatAdapter.notifyItemChanged(aiMsgIdx)
                        }
                    }
                }

                val actions = parseActions(fullText)
                if (actions.isEmpty()) break

                var allDone = false
                for ((type, params) in actions) {
                    if (type == "done") { allDone = true; break }
                    if (type == "think") continue

                    messages.add(Message("", isUser = false, isStreaming = true, toolUse = type))
                    val toolMsgIdx = messages.size - 1
                    chatAdapter.notifyItemInserted(toolMsgIdx)
                    messageList.smoothScrollToPosition(toolMsgIdx)

                    val result = withContext(Dispatchers.IO) {
                        executeTool(type, params)
                    }

                    messages[toolMsgIdx] = messages[toolMsgIdx].copy(
                        content = "[${type.uppercase()}] ${if (result.success) "Done" else "Failed: ${result.output.take(200)}"}",
                        isStreaming = false,
                        toolUse = type
                    )
                    chatAdapter.notifyItemChanged(toolMsgIdx)

                    messagesJson.put(JSONObject().apply {
                        put("role", "assistant")
                        put("content", "[ACTION type=\"$type\"]$params[/ACTION]")
                    })
                    messagesJson.put(JSONObject().apply {
                        put("role", "tool")
                        put("content", "${if (result.success) "SUCCESS" else "ERROR"}:\n${result.output.take(3000)}")
                    })
                }
                if (allDone) break
            } catch (e: Exception) {
                if (e.message == "AbortError") break
                val aiMsgIdx = messages.size - 1
                messages[aiMsgIdx] = messages[aiMsgIdx].copy(
                    content = accumulatedContent + "\n\nError: ${e.message}",
                    isStreaming = false
                )
                chatAdapter.notifyItemChanged(aiMsgIdx)
                return@launch
            }
        }

        val aiMsgIdx = messages.size - 1
        messages[aiMsgIdx] = messages[aiMsgIdx].copy(
            content = accumulatedContent.ifBlank { "No response generated." },
            isStreaming = false
        )
        chatAdapter.notifyItemChanged(aiMsgIdx)
    }

    private suspend fun callNvidiaApi(
        apiKey: String,
        messages: JSONArray,
        onDelta: (String) -> Unit
    ): String {
        return withContext(Dispatchers.IO) {
            val body = JSONObject().apply {
                put("model", "meta/llama-3.3-70b-instruct")
                put("messages", messages)
                put("temperature", 0.7)
                put("max_tokens", 4096)
                put("stream", true)
            }

            val url = java.net.URL("https://integrate.api.nvidia.com/v1/chat/completions")
            val conn = url.openConnection() as java.net.HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $apiKey")
            conn.doOutput = true
            conn.connectTimeout = 30000
            conn.readTimeout = 60000

            conn.outputStream.write(body.toString().toByteArray())

            if (conn.responseCode != 200) {
                val err = conn.errorStream?.bufferedReader()?.readText() ?: "Unknown error"
                conn.disconnect()
                throw Exception("API error $err")
            }

            val fullText = StringBuilder()
            val reader = conn.inputStream.bufferedReader()
            reader.lines().forEach { line ->
                if (line.startsWith("data: ")) {
                    val data = line.removePrefix("data: ")
                    if (data == "[DONE]") return@forEach
                    try {
                        val json = JSONObject(data)
                        val delta = json.getJSONArray("choices")
                            .getJSONObject(0)
                            .optJSONObject("delta")
                            ?.optString("content", "") ?: ""
                        if (delta.isNotEmpty()) {
                            fullText.append(delta)
                            onDelta(delta)
                        }
                    } catch (_: Exception) {}
                }
            }
            conn.disconnect()
            fullText.toString()
        }
    }

    private suspend fun executeTool(type: String, params: String): ToolResult {
        return withContext(Dispatchers.IO) {
            try {
                val toolParams = JSONObject()
                when (type) {
                    "browse" -> toolParams.put("url", params)
                    "python" -> toolParams.put("code", params)
                    "bash" -> toolParams.put("command", params)
                    "read" -> toolParams.put("path", params)
                    "write" -> {
                        val pipeIdx = params.indexOf('|')
                        if (pipeIdx > 0) {
                            toolParams.put("path", params.substring(0, pipeIdx).trim())
                            toolParams.put("content", params.substring(pipeIdx + 1).trim())
                        } else {
                            return@withContext ToolResult(false, "Write format: filepath|content")
                        }
                    }
                    else -> return@withContext ToolResult(false, "Unknown action: $type")
                }

                val body = JSONObject().apply {
                    put("action", type)
                    put("params", toolParams)
                }

                val url = java.net.URL("http://127.0.0.1:3001/execute")
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("Content-Type", "application/json")
                conn.doOutput = true
                conn.connectTimeout = 60000
                conn.readTimeout = 60000
                conn.outputStream.write(body.toString().toByteArray())

                val resp = conn.inputStream.bufferedReader().readText()
                conn.disconnect()
                val json = JSONObject(resp)
                ToolResult(json.optBoolean("success", false), json.optString("output", ""), json.optString("screenshot", null))
            } catch (e: Exception) {
                ToolResult(false, "Execution error: ${e.message}")
            }
        }
    }

    private fun parseActions(text: String): List<Pair<String, String>> {
        val actions = mutableListOf<Pair<String, String>>()
        val regex = Regex("""\[ACTION\s+type="?(\w+)"?\]([\s\S]*?)\[/ACTION]""")
        regex.findAll(text).forEach { match ->
            actions.add(match.groupValues[1] to match.groupValues[2].trim())
        }
        return actions
    }

    private fun getApiKey(): String {
        val prefs = EncryptedSharedPreferences.create(
            "manus_secure_prefs",
            MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            this,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        return prefs.getString("nvidia_api_key", "") ?: ""
    }

    private fun getSystemPrompt() = """You are Manus, a general-purpose AI agent.
You have access to tools: browse (web), python (code), bash (shell), read/write (files), think (reasoning), done (finalize).
Respond with [ACTION type="tool_name"]params[/ACTION] blocks when you need to use a tool."""

    data class ToolResult(val success: Boolean, val output: String, val screenshot: String? = null)
}

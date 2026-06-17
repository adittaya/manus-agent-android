package com.manus.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream

class SandboxService : Service() {

    private var prootProcess: java.lang.Process? = null
    private var healthThread: Thread? = null

    companion object {
        const val CHANNEL_ID = "sandbox_service"
        const val NOTIFICATION_ID = 1
        const val ACTION_START = "com.manus.agent.START"
        const val ACTION_STOP = "com.manus.agent.STOP"
        const val BROADCAST_HEALTH = "com.manus.agent.HEALTH"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startForeground(NOTIFICATION_ID, buildNotification("Starting sandbox…"))
                Thread { startSandbox() }.start()
            }
            ACTION_STOP -> stopSandbox()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Sandbox Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Runs the AI agent sandbox" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Manus Agent")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()

    private fun getSandboxDir(): File =
        File(filesDir, "sandbox")

    private fun getProotBin(): File =
        File(getSandboxDir(), "proot-arm64")

    private fun extractSandbox() {
        val dir = getSandboxDir()
        if (dir.exists() && getProotBin().exists()) return

        dir.mkdirs()

        // Extract sandbox.tar.gz (Alpine rootfs + overlay)
        assets.open("sandbox.tar.gz").use { input ->
            GZIPInputStream(input).use { gzip ->
                val tarBytes = gzip.readBytes()
                extractTar(tarBytes, dir)
            }
        }

        // Extract proot binary
        assets.open("proot-arm64").use { src ->
            FileOutputStream(getProotBin()).use { dst -> src.copyTo(dst) }
        }
        getProotBin().setExecutable(true)

        // Extract shared libraries for proot
        extractAsset("libandroid-shmem.so", File(dir, "libandroid-shmem.so"))
        extractAsset("libtalloc.so.2", File(dir, "libtalloc.so.2"))

        // Extract PRoot loaders
        val loadersDir = File(dir, "proot-loaders")
        loadersDir.mkdirs()
        try {
            val loaderFiles = assets.list("proot-loaders") ?: emptyArray()
            for (fname in loaderFiles) {
                extractAsset("proot-loaders/$fname", File(loadersDir, fname))
                File(loadersDir, fname).setExecutable(true)
            }
        } catch (_: Exception) {}

        // Make start.sh executable
        File(dir, "start.sh")?.setExecutable(true)
    }

    private fun extractAsset(assetPath: String, dest: File) {
        if (dest.exists()) return
        try {
            assets.open(assetPath).use { src ->
                FileOutputStream(dest).use { dst -> src.copyTo(dst) }
            }
        } catch (_: Exception) {}
    }

    private fun extractTar(tarBytes: ByteArray, destDir: File) {
        var offset = 0
        val buf = ByteArray(512)
        while (offset + 512 <= tarBytes.size) {
            tarBytes.copyInto(buf, 0, offset, offset + 512)
            if (buf[0] == 0.toByte()) break

            val name = buf.takeWhile { it != 0.toByte() }.toByteArray().decodeToString()
            val sizeStr = String(buf, 124, 12).trim()
            val fileSize = sizeStr.toLongOrNull() ?: 0
            val type = buf[156].toInt()

            offset += 512
            val paddedSize = (fileSize + 511) / 512 * 512

            if (name.isBlank()) { offset += paddedSize.toInt(); continue }

            val file = File(destDir, name)
            if (type == '5'.code) {
                file.mkdirs()
            } else if (fileSize > 0) {
                file.parentFile?.mkdirs()
                file.outputStream().use { out ->
                    out.write(tarBytes, offset, fileSize.toInt())
                }
                file.setExecutable(true)
            }

            offset += paddedSize.toInt()
        }
    }

    private fun startSandbox() {
        try {
            extractSandbox()

            val sandboxDir = getSandboxDir()
            val proot = getProotBin().absolutePath
            val toolServer = File(sandboxDir, "tool-server").absolutePath

            val cmd = listOf(
                proot,
                "-0",
                "-r", sandboxDir.absolutePath,
                "-b", "$toolServer:/sandbox",
                "-b", "/sys:/sys",
                "-b", "/proc:/proc",
                "-b", "/dev:/dev",
                "-b", "/dev/urandom:/dev/random",
                "-w", "/sandbox",
                "/bin/sh", "/start.sh"
            )

            val pb = ProcessBuilder(cmd)
            pb.directory(sandboxDir)
            pb.environment()["DISPLAY"] = ":99"
            pb.environment()["HOME"] = "/root"
            pb.environment()["LD_LIBRARY_PATH"] = sandboxDir.absolutePath
            pb.environment()["PROOT_LOADER"] = File(sandboxDir, "proot-loaders/loader").absolutePath
            pb.redirectErrorStream(true)

            prootProcess = pb.start()

            // Read output in background
            Thread {
                prootProcess?.inputStream?.bufferedReader()?.use { reader ->
                    reader.lines().forEach { line ->
                        android.util.Log.d("Sandbox", line)
                    }
                }
            }.start()

            // Health check loop
            healthThread = Thread {
                while (prootProcess?.isAlive == true) {
                    Thread.sleep(3000)
                    val healthy = checkHealth()
                    sendBroadcast(Intent(BROADCAST_HEALTH).putExtra("healthy", healthy))
                    updateNotification(if (healthy) "Sandbox running" else "Sandbox issue")
                }
            }.also { it.start() }

            updateNotification("Sandbox running")
        } catch (e: Exception) {
            android.util.Log.e("Sandbox", "Failed to start", e)
            updateNotification("Error: ${e.message}")
        }
    }

    private fun checkHealth(): Boolean = try {
        val url = java.net.URL("http://127.0.0.1:3001/health")
        val conn = url.openConnection() as java.net.HttpURLConnection
        conn.connectTimeout = 2000
        conn.readTimeout = 2000
        val ok = conn.responseCode == 200
        conn.disconnect()
        ok
    } catch (_: Exception) { false }

    private fun stopSandbox() {
        prootProcess?.let {
            it.destroyForcibly()
            it.waitFor()
        }
        prootProcess = null
        healthThread?.interrupt()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun updateNotification(text: String) {
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    override fun onDestroy() {
        stopSandbox()
        super.onDestroy()
    }
}

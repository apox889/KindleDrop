package com.kindledrop.app.network

import android.content.ContentResolver
import android.net.Uri
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpException
import com.jcraft.jsch.SftpProgressMonitor
import com.jcraft.jsch.UserInfo
import com.kindledrop.app.data.AuthMode
import com.kindledrop.app.data.ConnectionTestResult
import com.kindledrop.app.data.KindleConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Properties

object PathUtils {
    /**
     * Removes path separators and control characters while keeping Unicode titles intact.
     */
    fun sanitizeFileName(raw: String): String {
        val stripped = raw
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
            .replace(Regex("[<>:\"|?*]"), "_")
            .trim()
        return stripped.ifEmpty { "book_${System.currentTimeMillis()}" }
    }

    /**
     * Normalizes remote folder path (no trailing slash unless root "/").
     */
    fun normalizeRemoteDir(raw: String): String {
        val trimmed = raw.trim().replace('\\', '/')
        if (trimmed.isEmpty()) return KindleConfig.DEFAULT_REMOTE_DIR
        val withLeading = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return if (withLeading.length > 1) withLeading.trimEnd('/') else withLeading
    }

    /**
     * Wraps a string in POSIX single quotes for safe shell execution.
     */
    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}

data class UploadResult(
    val remotePath: String,
    val methodUsed: String
)

class KindleUploader {

    suspend fun testConnection(config: KindleConfig): ConnectionTestResult =
        withContext(Dispatchers.IO) {
            if (!config.isConfigured) {
                return@withContext ConnectionTestResult(
                    success = false,
                    message = "Enter your Kindle IP address (or tap Find Kindle)."
                )
            }

            var session: Session? = null
            try {
                session = openSession(config)
                val fingerprint = runCatching {
                    session.hostKey?.getFingerPrint(JSch()) ?: ""
                }.getOrDefault("")

                val remoteDir = PathUtils.normalizeRemoteDir(config.remoteDir)
                var sftpOk = false
                var sftpError: String? = null

                try {
                    val sftp = (session.openChannel("sftp") as ChannelSftp)
                    sftp.connect(8_000)
                    try {
                        ensureRemoteDirSftp(sftp, remoteDir)
                        sftpOk = true
                    } finally {
                        sftp.disconnect()
                    }
                } catch (e: Exception) {
                    sftpError = e.message
                }

                val freeSpace = runCatching {
                    val dfTarget = remoteDir
                    val out = execCapture(
                        session,
                        "mkdir -p ${PathUtils.shellQuote(dfTarget)} && df -h ${PathUtils.shellQuote(dfTarget)} | tail -n 1"
                    )
                    parseFreeSpace(out)
                }.getOrDefault("")

                if (sftpOk) {
                    ConnectionTestResult(
                        success = true,
                        message = "Connected! Ready to send books to $remoteDir via SFTP.",
                        method = "SFTP",
                        fingerprint = fingerprint,
                        freeSpace = freeSpace
                    )
                } else if (config.fallbackToExec) {
                    execCapture(session, "mkdir -p ${PathUtils.shellQuote(remoteDir)} && echo OK")
                    ConnectionTestResult(
                        success = true,
                        message = "Connected via SSH (SFTP unavailable, will use SSH stream fallback).",
                        method = "SSH",
                        fingerprint = fingerprint,
                        freeSpace = freeSpace
                    )
                } else {
                    ConnectionTestResult(
                        success = false,
                        message = "Connected to SSH, but SFTP failed: ${sftpError ?: "unknown error"}",
                        fingerprint = fingerprint
                    )
                }
            } catch (e: Exception) {
                ConnectionTestResult(
                    success = false,
                    message = humanizeError(e, config)
                )
            } finally {
                session?.disconnect()
            }
        }

    /**
     * Uploads one or more books sequentially using a single SSH session.
     * Invokes callbacks for each book's start, progress (0f..1f), success, or error.
     */
    suspend fun uploadBatch(
        config: KindleConfig,
        contentResolver: ContentResolver,
        items: List<Triple<String, Uri, Pair<String, Long>>>, // (id, uri, (displayName, sizeBytes))
        onItemStart: (id: String) -> Unit,
        onItemProgress: (id: String, progress: Float) -> Unit,
        onItemSuccess: (id: String, result: UploadResult) -> Unit,
        onItemError: (id: String, error: String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val session: Session
        try {
            session = openSession(config)
        } catch (e: Exception) {
            val friendly = humanizeError(e, config)
            items.forEach { (id, _, _) -> onItemError(id, friendly) }
            return@withContext
        }

        val remoteDir = PathUtils.normalizeRemoteDir(config.remoteDir)
        var sftpChannel: ChannelSftp? = null
        var sftpUnavailable = false

        try {
            for ((id, uri, meta) in items) {
                val (rawName, sizeBytes) = meta
                val safeName = PathUtils.sanitizeFileName(rawName)
                val finalPath = if (remoteDir == "/") "/$safeName" else "$remoteDir/$safeName"
                val tmpPath = "$finalPath.part"

                onItemStart(id)

                try {
                    var usedMethod: String? = null

                    if (!sftpUnavailable) {
                        try {
                            val current = sftpChannel
                            val activeSftp = if (current == null || !current.isConnected) {
                                (session.openChannel("sftp") as ChannelSftp).apply {
                                    connect(10_000)
                                }.also { sftpChannel = it }
                            } else {
                                current
                            }
                            ensureRemoteDirSftp(activeSftp, remoteDir)
                            val input = contentResolver.openInputStream(uri)
                                ?: throw IllegalStateException("Could not open file on phone.")
                            input.use { stream ->
                                uploadViaSftp(
                                    sftp = activeSftp,
                                    input = stream,
                                    tmpPath = tmpPath,
                                    finalPath = finalPath,
                                    totalBytes = sizeBytes,
                                    onProgress = { p -> onItemProgress(id, p) }
                                )
                            }
                            usedMethod = "SFTP"
                        } catch (e: Exception) {
                            runCatching { sftpChannel?.disconnect() }
                            sftpChannel = null
                            if (!config.fallbackToExec) {
                                throw e
                            }
                            sftpUnavailable = true
                        }
                    }

                    if (usedMethod == null) {
                        val input = contentResolver.openInputStream(uri)
                            ?: throw IllegalStateException("Could not open file on phone.")
                        input.use { stream ->
                            uploadViaExec(
                                session = session,
                                input = stream,
                                remoteDir = remoteDir,
                                tmpPath = tmpPath,
                                finalPath = finalPath,
                                totalBytes = sizeBytes,
                                onProgress = { p -> onItemProgress(id, p) }
                            )
                        }
                        usedMethod = "SSH"
                    }

                    onItemProgress(id, 1f)
                    onItemSuccess(id, UploadResult(remotePath = finalPath, methodUsed = usedMethod))
                } catch (e: Exception) {
                    onItemError(id, humanizeError(e, config))
                }
            }
        } finally {
            runCatching { sftpChannel?.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    private fun openSession(config: KindleConfig): Session {
        val jsch = JSch()

        if (config.authMode == AuthMode.PRIVATE_KEY) {
            if (config.privateKeyPath.isBlank() || !File(config.privateKeyPath).exists()) {
                throw IllegalArgumentException("No SSH private key imported. Open Settings to pick one.")
            }
            if (config.privateKeyPassphrase.isNotEmpty()) {
                jsch.addIdentity(config.privateKeyPath, config.privateKeyPassphrase)
            } else {
                jsch.addIdentity(config.privateKeyPath)
            }
        }

        val session = jsch.getSession(config.username.trim(), config.host.trim(), config.port)

        val props = Properties().apply {
            put("StrictHostKeyChecking", "no")
            put("UseDNS", "no")
            // Support both modern and older Dropbear host key / signature algorithms on Kindle
            put(
                "server_host_key",
                "ssh-ed25519,ecdsa-sha2-nistp256,ecdsa-sha2-nistp384,rsa-sha2-512,rsa-sha2-256,ssh-rsa"
            )
            put(
                "PubkeyAcceptedAlgorithms",
                "ssh-ed25519,ecdsa-sha2-nistp256,ecdsa-sha2-nistp384,rsa-sha2-512,rsa-sha2-256,ssh-rsa"
            )
            when (config.authMode) {
                AuthMode.NONE -> put("PreferredAuthentications", "none,password,keyboard-interactive")
                AuthMode.PASSWORD -> put("PreferredAuthentications", "password,keyboard-interactive")
                AuthMode.PRIVATE_KEY -> put("PreferredAuthentications", "publickey")
            }
        }
        session.setConfig(props)

        when (config.authMode) {
            AuthMode.NONE -> {
                session.setPassword("")
                session.userInfo = PasswordlessUserInfo()
            }
            AuthMode.PASSWORD -> {
                session.setPassword(config.password)
                session.userInfo = StaticPasswordUserInfo(config.password)
            }
            AuthMode.PRIVATE_KEY -> {
                session.userInfo = PasswordlessUserInfo()
            }
        }

        session.timeout = 12_000
        session.connect(10_000)
        return session
    }

    private fun ensureRemoteDirSftp(sftp: ChannelSftp, remoteDir: String) {
        val segments = remoteDir.split('/').filter { it.isNotEmpty() }
        var current = ""
        for (segment in segments) {
            current += "/$segment"
            try {
                sftp.stat(current)
            } catch (_: SftpException) {
                sftp.mkdir(current)
            }
        }
    }

    private fun uploadViaSftp(
        sftp: ChannelSftp,
        input: InputStream,
        tmpPath: String,
        finalPath: String,
        totalBytes: Long,
        onProgress: (Float) -> Unit
    ) {
        val monitor = object : SftpProgressMonitor {
            private var transferred = 0L
            private var lastPercent = -1

            override fun init(op: Int, src: String?, dest: String?, max: Long) {
                onProgress(0f)
            }

            override fun count(count: Long): Boolean {
                transferred += count
                if (totalBytes > 0L) {
                    val fraction = (transferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                    val pct = (fraction * 100).toInt()
                    if (pct != lastPercent) {
                        lastPercent = pct
                        onProgress(fraction)
                    }
                }
                return true
            }

            override fun end() {}
        }

        BufferedInputStream(input, 32 * 1024).use { buffered ->
            sftp.put(buffered, tmpPath, monitor, ChannelSftp.OVERWRITE)
        }

        // Replace existing file atomically (FAT32 requires remove-before-rename on some builds)
        try {
            sftp.rename(tmpPath, finalPath)
        } catch (_: SftpException) {
            runCatching { sftp.rm(finalPath) }
            sftp.rename(tmpPath, finalPath)
        }
    }

    private fun uploadViaExec(
        session: Session,
        input: InputStream,
        remoteDir: String,
        tmpPath: String,
        finalPath: String,
        totalBytes: Long,
        onProgress: (Float) -> Unit
    ) {
        val cmd = "mkdir -p ${PathUtils.shellQuote(remoteDir)} && " +
            "cat > ${PathUtils.shellQuote(tmpPath)} && " +
            "mv -f ${PathUtils.shellQuote(tmpPath)} ${PathUtils.shellQuote(finalPath)}"

        val channel = session.openChannel("exec") as ChannelExec
        val errStream = ByteArrayOutputStream()
        channel.setCommand(cmd)
        channel.setErrStream(errStream)
        val out = channel.outputStream
        channel.connect(10_000)

        try {
            val buffer = ByteArray(32 * 1024)
            var transferred = 0L
            var lastPercent = -1
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                out.write(buffer, 0, read)
                transferred += read
                if (totalBytes > 0L) {
                    val fraction = (transferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                    val pct = (fraction * 100).toInt()
                    if (pct != lastPercent) {
                        lastPercent = pct
                        onProgress(fraction)
                    }
                }
            }
            out.flush()
            out.close()

            val start = System.currentTimeMillis()
            while (!channel.isClosed && System.currentTimeMillis() - start < 30_000) {
                Thread.sleep(50)
            }

            if (channel.exitStatus != 0) {
                val errText = errStream.toString(Charsets.UTF_8.name()).trim()
                throw RuntimeException(
                    if (errText.isNotEmpty()) errText else "Remote command exited with code ${channel.exitStatus}"
                )
            }
        } finally {
            channel.disconnect()
        }
    }

    private fun execCapture(session: Session, command: String): String {
        val exec = session.openChannel("exec") as ChannelExec
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        exec.setCommand(command)
        exec.setInputStream(null)
        exec.setErrStream(err)
        val stdout = exec.getInputStream()
        exec.connect(8_000)
        return try {
            val buf = ByteArray(4096)
            while (true) {
                while (stdout.available() > 0) {
                    val n = stdout.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
                if (exec.isClosed) {
                    if (stdout.available() > 0) continue
                    break
                }
                Thread.sleep(40)
            }
            if (exec.exitStatus != 0) {
                val errMsg = err.toString(Charsets.UTF_8.name()).trim()
                if (errMsg.isNotEmpty()) throw RuntimeException(errMsg)
            }
            out.toString(Charsets.UTF_8.name()).trim()
        } finally {
            exec.disconnect()
        }
    }

    private fun parseFreeSpace(dfLine: String): String {
        val cols = dfLine.trim().split(Regex("\\s+"))
        // Standard busybox df -h columns: Filesystem Size Used Available Use% Mounted
        return if (cols.size >= 4) "${cols[3]} free" else ""
    }

    private fun humanizeError(e: Exception, config: KindleConfig): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("ECONNREFUSED", ignoreCase = true) ||
                msg.contains("Connection refused", ignoreCase = true) ->
                "Connection refused on ${config.host}:${config.port}. Make sure KOReader's SSH server is turned ON."

            msg.contains("ETIMEDOUT", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true) ->
                "Timed out reaching ${config.host}. Wake your Kindle, check hotspot Wi-Fi, or tap Find Kindle."

            msg.contains("EHOSTUNREACH", ignoreCase = true) ||
                msg.contains("No route to host", ignoreCase = true) ->
                "Kindle not reachable at ${config.host}. Make sure it's connected to your hotspot."

            msg.contains("Auth fail", ignoreCase = true) ||
                msg.contains("Auth cancel", ignoreCase = true) ->
                "SSH login failed. In KOReader enable \"Login without password\", or set the right password/SSH key in Settings."

            else -> msg.ifBlank { e.javaClass.simpleName }
        }
    }

    private class PasswordlessUserInfo : UserInfo {
        override fun getPassphrase(): String? = null
        override fun getPassword(): String = ""
        override fun promptPassword(message: String?): Boolean = true
        override fun promptPassphrase(message: String?): Boolean = false
        override fun promptYesNo(message: String?): Boolean = true
        override fun showMessage(message: String?) {}
    }

    private class StaticPasswordUserInfo(private val pw: String) : UserInfo {
        override fun getPassphrase(): String? = null
        override fun getPassword(): String = pw
        override fun promptPassword(message: String?): Boolean = true
        override fun promptPassphrase(message: String?): Boolean = false
        override fun promptYesNo(message: String?): Boolean = true
        override fun showMessage(message: String?) {}
    }
}

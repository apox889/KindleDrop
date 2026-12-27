package com.kindledrop.app.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

enum class AuthMode(val label: String) {
    NONE("No password"),
    PASSWORD("Password"),
    PRIVATE_KEY("SSH Key")
}

data class KindleConfig(
    val host: String = "",
    val port: Int = DEFAULT_PORT,
    val username: String = DEFAULT_USERNAME,
    val authMode: AuthMode = AuthMode.NONE,
    val password: String = "",
    val privateKeyPath: String = "",
    val privateKeyName: String = "",
    val privateKeyPassphrase: String = "",
    val remoteDir: String = DEFAULT_REMOTE_DIR,
    val fallbackToExec: Boolean = true,
    val autoSendShared: Boolean = false,
    val lastHostFingerprint: String = "",
    val lastConnectedAt: Long = 0L
) {
    val isConfigured: Boolean
        get() = host.isNotBlank() && port in 1..65535 && username.isNotBlank()

    companion object {
        const val DEFAULT_PORT = 2222
        const val DEFAULT_USERNAME = "root"
        const val DEFAULT_REMOTE_DIR = "/mnt/us/books"
    }
}

enum class TransferStatus {
    PENDING,
    UPLOADING,
    SENT,
    FAILED
}

data class QueuedBook(
    val id: String,
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String? = null,
    val status: TransferStatus = TransferStatus.PENDING,
    val progress: Float = 0f,
    val errorMessage: String? = null,
    val methodUsed: String? = null
)

data class TransferHistoryItem(
    val displayName: String,
    val sizeBytes: Long,
    val remotePath: String,
    val method: String,
    val timestamp: Long,
    val success: Boolean,
    val errorMessage: String? = null
)

data class DiscoveredDevice(
    val ip: String,
    val port: Int,
    val banner: String
)

data class ConnectionTestResult(
    val success: Boolean,
    val message: String,
    val method: String = "",
    val fingerprint: String = "",
    val freeSpace: String = ""
)

class ConfigStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("kindledrop_prefs", Context.MODE_PRIVATE)

    fun loadConfig(): KindleConfig {
        val authModeName = prefs.getString("auth_mode", AuthMode.NONE.name)
        val authMode = runCatching { AuthMode.valueOf(authModeName ?: AuthMode.NONE.name) }
            .getOrDefault(AuthMode.NONE)

        return KindleConfig(
            host = prefs.getString("host", "") ?: "",
            port = prefs.getInt("port", KindleConfig.DEFAULT_PORT),
            username = prefs.getString("username", KindleConfig.DEFAULT_USERNAME)
                ?: KindleConfig.DEFAULT_USERNAME,
            authMode = authMode,
            password = prefs.getString("password", "") ?: "",
            privateKeyPath = prefs.getString("private_key_path", "") ?: "",
            privateKeyName = prefs.getString("private_key_name", "") ?: "",
            privateKeyPassphrase = prefs.getString("private_key_passphrase", "") ?: "",
            remoteDir = prefs.getString("remote_dir", KindleConfig.DEFAULT_REMOTE_DIR)
                ?: KindleConfig.DEFAULT_REMOTE_DIR,
            fallbackToExec = prefs.getBoolean("fallback_to_exec", true),
            autoSendShared = prefs.getBoolean("auto_send_shared", false),
            lastHostFingerprint = prefs.getString("last_host_fingerprint", "") ?: "",
            lastConnectedAt = prefs.getLong("last_connected_at", 0L)
        )
    }

    fun saveConfig(config: KindleConfig) {
        prefs.edit()
            .putString("host", config.host.trim())
            .putInt("port", config.port)
            .putString("username", config.username.trim().ifEmpty { KindleConfig.DEFAULT_USERNAME })
            .putString("auth_mode", config.authMode.name)
            .putString("password", config.password)
            .putString("private_key_path", config.privateKeyPath)
            .putString("private_key_name", config.privateKeyName)
            .putString("private_key_passphrase", config.privateKeyPassphrase)
            .putString(
                "remote_dir",
                config.remoteDir.trim().ifEmpty { KindleConfig.DEFAULT_REMOTE_DIR }
            )
            .putBoolean("fallback_to_exec", config.fallbackToExec)
            .putBoolean("auto_send_shared", config.autoSendShared)
            .putString("last_host_fingerprint", config.lastHostFingerprint)
            .putLong("last_connected_at", config.lastConnectedAt)
            .apply()
    }

    fun loadHistory(): List<TransferHistoryItem> {
        val raw = prefs.getString("history_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        TransferHistoryItem(
                            displayName = obj.optString("name"),
                            sizeBytes = obj.optLong("size", 0L),
                            remotePath = obj.optString("remotePath"),
                            method = obj.optString("method"),
                            timestamp = obj.optLong("timestamp", 0L),
                            success = obj.optBoolean("success", true),
                            errorMessage = obj.optString("error").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun addHistory(item: TransferHistoryItem) {
        val updated = (listOf(item) + loadHistory()).take(30)
        saveHistory(updated)
    }

    fun clearHistory() {
        prefs.edit().remove("history_json").apply()
    }

    private fun saveHistory(items: List<TransferHistoryItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("name", item.displayName)
                    put("size", item.sizeBytes)
                    put("remotePath", item.remotePath)
                    put("method", item.method)
                    put("timestamp", item.timestamp)
                    put("success", item.success)
                    put("error", item.errorMessage ?: "")
                }
            )
        }
        prefs.edit().putString("history_json", arr.toString()).apply()
    }
}

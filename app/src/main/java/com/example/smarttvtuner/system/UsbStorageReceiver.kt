package com.example.smarttvtuner.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import androidx.compose.runtime.Immutable
import java.io.File

@Immutable
data class UsbDriveInfo(
    val id: String,
    val label: String,
    val path: String,
    val totalGb: String,
    val freeGb: String
)

/**
 * Системный BroadcastReceiver отслеживания подключения и извлечения USB-флешек и внешних HDD.
 * Корректно регистрируется и отписывается в жизненном цикле MainActivity.
 */
class UsbStorageReceiver(
    private val onUsbStateChanged: (mountedEventLabel: String?, ejected: Boolean) -> Unit
) : BroadcastReceiver() {

    private var isRegistered = false

    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action ?: return
        val path = intent.data?.path.orEmpty()
        when (action) {
            Intent.ACTION_MEDIA_MOUNTED -> {
                val label = path.substringAfterLast('/').ifBlank { "USB-накопитель" }
                onUsbStateChanged(label, false)
            }
            Intent.ACTION_MEDIA_UNMOUNTED,
            Intent.ACTION_MEDIA_EJECT,
            Intent.ACTION_MEDIA_REMOVED,
            Intent.ACTION_MEDIA_BAD_REMOVAL -> {
                onUsbStateChanged(null, true)
            }
        }
    }

    fun register(context: Context) {
        if (isRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addAction(Intent.ACTION_MEDIA_BAD_REMOVAL)
            addDataScheme("file")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(this, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(this, filter)
        }
        isRegistered = true
    }

    fun unregister(context: Context) {
        if (!isRegistered) return
        try {
            context.unregisterReceiver(this)
        } catch (_: IllegalArgumentException) {
        } finally {
            isRegistered = false
        }
    }

    companion object {
        /**
         * Сканирует все подключённые съёмные USB/SD накопители (без требования MANAGE_EXTERNAL_STORAGE).
         */
        fun scanMountedDrives(context: Context): List<UsbDriveInfo> {
            val found = linkedMapOf<String, UsbDriveInfo>()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runCatching {
                    val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
                    val volumes = sm?.storageVolumes.orEmpty()
                    for (vol in volumes) {
                        if (!vol.isRemovable) continue
                        if (vol.state != Environment.MEDIA_MOUNTED) continue
                        val uuid = vol.uuid.orEmpty()
                        val dirPath = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            vol.directory?.absolutePath.orEmpty()
                        } else if (uuid.isNotBlank()) {
                            "/storage/$uuid"
                        } else {
                            ""
                        }
                        val label = runCatching { vol.getDescription(context) }.getOrNull()
                            ?.trim().takeIf { !it.isNullOrBlank() }
                            ?: uuid.ifBlank { "USB-накопитель" }
                        val (totalStr, freeStr) = readSpaceGb(dirPath)
                        val key = dirPath.ifBlank { uuid.ifBlank { label } }
                        found[key] = UsbDriveInfo(
                            id = key,
                            label = label,
                            path = dirPath,
                            totalGb = totalStr,
                            freeGb = freeStr
                        )
                    }
                }
            }

            // Фоллбэк для Android 6–10: проверяем каталоги внутри /storage (кроме emulated и self)
            if (found.isEmpty()) {
                runCatching {
                    val storageDir = File("/storage")
                    storageDir.listFiles()?.forEach { child ->
                        val name = child.name
                        if (child.isDirectory && name != "emulated" && name != "self" && child.canRead()) {
                            val (totalStr, freeStr) = readSpaceGb(child.absolutePath)
                            if (totalStr.isNotBlank()) {
                                found[child.absolutePath] = UsbDriveInfo(
                                    id = child.absolutePath,
                                    label = "USB ($name)",
                                    path = child.absolutePath,
                                    totalGb = totalStr,
                                    freeGb = freeStr
                                )
                            }
                        }
                    }
                }
            }

            return found.values.toList()
        }

        private fun readSpaceGb(path: String): Pair<String, String> {
            if (path.isBlank()) return "" to ""
            return runCatching {
                val stat = StatFs(path)
                val total = stat.totalBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
                val free = stat.availableBytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
                if (total <= 0.05) "" to ""
                else String.format(java.util.Locale.US, "%.1f ГБ", total) to
                    String.format(java.util.Locale.US, "%.1f ГБ", free)
            }.getOrDefault("" to "")
        }
    }
}

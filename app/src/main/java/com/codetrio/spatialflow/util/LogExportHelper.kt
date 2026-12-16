package com.codetrio.spatialflow.util

import android.content.Context
import android.content.Intent
import android.os.Build
import com.codetrio.spatialflow.ui.SnackbarController
import androidx.core.content.FileProvider
import com.codetrio.spatialflow.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LogExportHelper {

    suspend fun exportLogsToFile(
        context: Context,
        additionalInfo: String? = null,
        logEntriesText: String? = null
    ): File? = withContext(Dispatchers.IO) {
        try {
            val logsDir = File(context.cacheDir, "logs")
            if (!logsDir.exists()) {
                logsDir.mkdirs()
            }

            // Prune any old log files (> 7 days or more than 10 files)
            logsDir.listFiles()?.let { files ->
                if (files.size > 10) {
                    files.sortedBy { it.lastModified() }
                        .take(files.size - 10)
                        .forEach { it.delete() }
                }
            }

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val logFile = File(logsDir, "SpatialFlow_Logs_$timestamp.txt")

            val header = buildString {
                appendLine("==================================================")
                appendLine("         SPATIALFLOW SYSTEM & DIAGNOSTIC LOG     ")
                appendLine("==================================================")
                appendLine("Exported: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.getDefault()).format(Date())}")
                appendLine("App Version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                appendLine("Build Type: ${BuildConfig.BUILD_TYPE}")
                appendLine("Package: ${context.packageName}")
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.PRODUCT})")
                appendLine("Brand / Hardware: ${Build.BRAND} / ${Build.HARDWARE} (${Build.BOARD})")
                appendLine("Android OS: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("Security Patch: ${if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Build.VERSION.SECURITY_PATCH else "N/A"}")
                appendLine("Supported ABIs: ${Build.SUPPORTED_ABIS.joinToString(", ")}")
                val rt = Runtime.getRuntime()
                val freeMb = rt.freeMemory() / (1024 * 1024)
                val totalMb = rt.totalMemory() / (1024 * 1024)
                val maxMb = rt.maxMemory() / (1024 * 1024)
                appendLine("JVM Memory: Free ${freeMb}MB / Total ${totalMb}MB / Max ${maxMb}MB")
                appendLine("==================================================")
                if (!additionalInfo.isNullOrBlank()) {
                    appendLine("DIAGNOSTIC TELEMETRY:")
                    appendLine(additionalInfo.trim())
                    appendLine("==================================================")
                }
                appendLine()
            }

            FileOutputStream(logFile).use { fos ->
                fos.write(header.toByteArray(Charsets.UTF_8))
                if (!logEntriesText.isNullOrBlank()) {
                    fos.write(logEntriesText.toByteArray(Charsets.UTF_8))
                } else {
                    // Capture recent logcat directly if no entries provided
                    try {
                        val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "*:V"))
                        process.inputStream.bufferedReader().useLines { lines ->
                            val myPid = android.os.Process.myPid().toString()
                            lines.filter { it.contains(myPid) || it.contains("SpatialFlow") || it.contains("AudioPlaybackService") }
                                .toList()
                                .takeLast(3000)
                                .forEach { line: String ->
                                    fos.write((line + "\n").toByteArray(Charsets.UTF_8))
                                }
                        }
                    } catch (e: Exception) {
                        fos.write("Failed to dump logcat: ${e.message}\n".toByteArray(Charsets.UTF_8))
                    }
                }
            }

            logFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun shareLogFile(context: Context, file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "SpatialFlow Debug Logs (${file.name})")
                putExtra(
                    Intent.EXTRA_TEXT,
                    "SpatialFlow diagnostic logs attached: ${file.name} (${file.length() / 1024} KB)"
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            context.startActivity(Intent.createChooser(shareIntent, "Share App Logs"))
        } catch (e: Exception) {
            SnackbarController.showMessage("Error sharing logs: ${e.localizedMessage}")
        }
    }
}

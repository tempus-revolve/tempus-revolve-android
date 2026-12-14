package com.tempusrevolve.app

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.Executors

internal class ArDiagnostics private constructor(private val context: Context) {
    private val files = context.noBackupFilesDir
    private val current = File(files, "ar-diagnostics.log")
    private val previous = File(files, "ar-diagnostics-previous.log")
    private val dispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val clock = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    fun record(event: String) {
        val time = Date()
        scope.launch {
            try {
                if (current.length() >= MAX_LOG_BYTES) {
                    if (previous.exists() && !previous.delete()) throw IOException("Could not rotate diagnostics")
                    if (!current.renameTo(previous)) throw IOException("Could not rotate diagnostics")
                }
                current.appendText("${clock.format(time)} $event\n")
            } catch (error: IOException) {
                Log.w("TempusRevolve", "Could not write local diagnostics", error)
            }
        }
    }

    suspend fun export(uri: Uri, note: String) = withContext(dispatcher) {
        val destination = context.contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("No document stream")
        destination.bufferedWriter().use { writer ->
            writer.appendLine("Tempus Revolve · AR diagnostics")
            writer.appendLine("Export: ${clock.format(Date())}")
            writer.appendLine("App: ${packageVersion(context.packageName)}")
            writer.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")
            writer.appendLine("Google Play Services for AR: ${packageVersion("com.google.ar.core")}")
            if (BuildConfig.GEOSPATIAL_FIELD_TEST) {
                writer.appendLine("Field depth probes: model/scene/scene-minus-model, in metres; each probe samples one pixel.")
                writer.appendLine("Anchor east/north offsets are ARCore estimates relative to the configured target.")
            }
            if (note.isNotBlank()) {
                writer.appendLine()
                writer.appendLine("User note:")
                writer.appendLine(note.trim())
            }
            writer.appendLine()
            writer.appendLine("Recent app events (UTC):")
            for (file in listOf(previous, current)) {
                if (file.exists()) file.bufferedReader().use { it.copyTo(writer) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun packageVersion(packageName: String): String = try {
        context.packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"
    } catch (_: PackageManager.NameNotFoundException) {
        "unavailable"
    }

    companion object {
        private const val MAX_LOG_BYTES = 64 * 1024L
        private var instance: ArDiagnostics? = null

        @Synchronized
        fun get(context: Context): ArDiagnostics = instance ?: ArDiagnostics(context.applicationContext).also {
            instance = it
        }
    }
}

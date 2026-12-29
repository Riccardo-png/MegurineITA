package moe.megurine.music

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import java.io.File
import java.io.IOException

/** Salva l'errore di un crash e lo mostra all'avvio successivo. */
object CrashReport {
    private const val FILE = "crash.txt"
    private const val PREFS = "crash_report"
    private const val KEY_SEEN = "last_seen"
    private const val MAX_CHARS = 12_000

    fun install(context: Context) {
        val file = File(context.filesDir, FILE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                file.writeText("Thread: ${thread.name}\n${error.stackTraceToString()}")
            } catch (_: IOException) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun nativeDetails(exit: ApplicationExitInfo): String = try {
        exit.traceInputStream?.use { Tombstone.describe(it.readBytes()) } ?: "Nessun dettaglio disponibile\n"
    } catch (e: IOException) {
        "Dettaglio non leggibile: ${e.message}\n"
    }

    fun showIfAny(activity: Activity) {
        val file = File(activity.filesDir, FILE)
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val manager = activity.getSystemService(ActivityManager::class.java)
        val exit = manager.getHistoricalProcessExitReasons(activity.packageName, 0, 10).firstOrNull {
            it.processName == activity.packageName &&
                it.timestamp > prefs.getLong(KEY_SEEN, 0L) &&
                it.reason in listOf(
                    ApplicationExitInfo.REASON_CRASH,
                    ApplicationExitInfo.REASON_CRASH_NATIVE,
                    ApplicationExitInfo.REASON_ANR,
                    ApplicationExitInfo.REASON_LOW_MEMORY,
                    ApplicationExitInfo.REASON_SIGNALED,
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
                )
        }
        val trace = if (file.exists()) file.readText() else ""
        if (exit == null && trace.isEmpty()) return
        val report = buildString {
            append("Android ${Build.VERSION.RELEASE}, ${Build.MODEL}\n")
            if (exit != null) append("Motivo: ${exit.reason}, stato ${exit.status}, ${exit.description}\n")
            append(trace)
            if (exit?.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) append(nativeDetails(exit))
        }.take(MAX_CHARS)
        prefs.edit().putLong(KEY_SEEN, exit?.timestamp ?: System.currentTimeMillis()).apply()
        file.delete()
        AlertDialog.Builder(activity)
            .setTitle("L'app si è chiusa")
            .setMessage(report)
            .setPositiveButton("Copia") { _, _ ->
                activity.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("crash", report))
            }
            .setNegativeButton("Chiudi", null)
            .show()
    }
}

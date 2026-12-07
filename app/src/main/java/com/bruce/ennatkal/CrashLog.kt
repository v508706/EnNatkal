package com.bruce.ennatkal

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.ZonedDateTime

/**
 * Offline crash report: when the app crashes, the technical details (stack trace, phone
 * model, Android version, app version) are saved to a private file. Nothing is sent anywhere.
 * On the next launch the lock screen offers "Copy details" so you can paste them to the developer.
 * The report never contains diary text or audio.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                write(app, e, "CRASH on thread ${thread.name}")
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, e)
        }
    }

    /** For problems we caught and survived, but still want to see. */
    fun record(ctx: Context, e: Throwable, what: String) {
        try {
            write(ctx.applicationContext, e, "HANDLED: $what")
        } catch (_: Throwable) {
        }
    }

    fun read(ctx: Context): String? = File(ctx.filesDir, FILE).takeIf { it.exists() }?.readText()

    fun clear(ctx: Context) {
        File(ctx.filesDir, FILE).delete()
    }

    private fun write(ctx: Context, e: Throwable, kind: String) {
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        val version = try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        } catch (_: Exception) {
            "?"
        }
        val report = buildString {
            appendLine("En Natkal crash report")
            appendLine("Time: ${ZonedDateTime.now()}")
            appendLine("App: $version")
            appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine(kind)
            appendLine()
            append(sw.toString().lineSequence().take(60).joinToString("\n"))
        }
        // Keep the earlier report too (if any) so a crash right after a handled problem keeps both.
        val f = File(ctx.filesDir, FILE)
        val old = if (f.exists()) f.readText().take(6000) else ""
        f.writeText(report + if (old.isNotEmpty()) "\n\n----- earlier -----\n$old" else "")
    }
}

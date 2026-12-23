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

    private const val STEP_FILE = "current_step.txt"

    /**
     * Breadcrumb: written before a risky step, cleared (null) after it. If the app is killed in
     * a way Java can't catch (a native crash), the next launch still knows where it happened.
     */
    fun step(ctx: Context, what: String?) {
        try {
            val f = File(ctx.applicationContext.filesDir, STEP_FILE)
            if (what == null) f.delete() else f.writeText("${ZonedDateTime.now()}  $what")
        } catch (_: Throwable) {
        }
    }

    fun read(ctx: Context): String? {
        val crash = File(ctx.filesDir, FILE).takeIf { it.exists() }?.readText()
        val step = File(ctx.filesDir, STEP_FILE).takeIf { it.exists() }?.readText()
        if (crash == null && step == null) return null
        return buildString {
            if (step != null) {
                appendLine("En Natkal crash report")
                appendLine("App: ${version(ctx)}")
                appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("Closed during: $step")
                appendLine()
            }
            if (crash != null) append(crash)
        }
    }

    fun clear(ctx: Context) {
        File(ctx.filesDir, FILE).delete()
        File(ctx.filesDir, STEP_FILE).delete()
    }

    fun version(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    private fun write(ctx: Context, e: Throwable, kind: String) {
        val sw = StringWriter()
        e.printStackTrace(PrintWriter(sw))
        val version = version(ctx)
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

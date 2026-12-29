package com.dragon.files

import android.content.Context
import android.os.Build
import android.os.Environment
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Writes crash details and startup step markers to Downloads so failures can be read without a computer. */
object CrashLogger {
    private fun stamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    private fun downloads(name: String) =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), name)

    fun install(ctx: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val text = "Crash ${stamp()}\nThread: ${thread.name}\nDevice: ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n\n$sw\n"
                listOf(downloads("dragon_crash.txt"), File(ctx.filesDir, "dragon_crash.txt"))
                    .forEach { runCatching { it.writeText(text) } }
            }
            previous?.uncaughtException(thread, error)
        }
    }

    fun mark(ctx: Context, step: String) {
        val line = "${stamp()} $step\n"
        listOf(downloads("dragon_steps.txt"), File(ctx.filesDir, "dragon_steps.txt"))
            .forEach { runCatching { it.appendText(line) } }
    }
}

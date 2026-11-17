package com.metavitae.linklab

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small text logs (copied from Field Rig's Logbook). Folder: Android/data/com.metavitae.linklab/files/logs */
object Logbook {
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    fun now(): String = stamp.format(Date())
    fun dir(ctx: Context) = File(ctx.getExternalFilesDir(null), "logs").apply { mkdirs() }

    @Synchronized fun append(ctx: Context, name: String, header: String, row: List<Any?>) {
        val f = File(dir(ctx), "$name.csv")
        val fresh = !f.exists()
        f.appendText((if (fresh) header + "\n" else "") + row.joinToString(",") { cell(it) } + "\n")
    }
    @Synchronized fun text(ctx: Context, name: String, line: String) = File(dir(ctx), name).appendText(line + "\n")

    private fun cell(v: Any?): String {
        val s = when (v) { null -> ""; is Double -> "%.1f".format(Locale.US, v); else -> v.toString() }
        return if (s.contains(',') || s.contains('"')) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }
}

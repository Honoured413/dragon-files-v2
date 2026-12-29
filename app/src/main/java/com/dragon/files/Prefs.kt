package com.dragon.files

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Persisted user settings: theme, accent colour, and the animation switch. */
object Prefs {
    private const val FILE = "dragon_prefs"
    var themeName by mutableStateOf("NAVY"); private set
    var accentName by mutableStateOf("VIOLET"); private set
    var animations by mutableStateOf(false); private set

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        themeName = p.getString("theme", "NAVY") ?: themeName
        accentName = p.getString("accent", "VIOLET") ?: accentName
        animations = p.getBoolean("animations", false)
    }

    fun save(ctx: Context, theme: String = themeName, accent: String = accentName, anim: Boolean = animations) {
        themeName = theme; accentName = accent; animations = anim
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("theme", theme).putString("accent", accent).putBoolean("animations", anim).apply()
    }
}

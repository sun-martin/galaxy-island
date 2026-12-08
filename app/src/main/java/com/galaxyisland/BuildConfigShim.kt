package com.galaxyisland

import android.content.Context

/** Version info without enabling BuildConfig generation. */
object BuildConfigShim {
    fun versionName(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
    } catch (_: Exception) {
        ""
    }
}

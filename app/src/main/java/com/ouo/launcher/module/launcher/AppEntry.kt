package com.ouo.launcher.module.launcher

import android.graphics.drawable.Drawable

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val initial: String,
    val sortKey: String,
    val icon: Drawable
)

data class AppSection(
    val letter: String,
    val apps: List<AppEntry>
)

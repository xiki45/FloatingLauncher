package com.ouo.launcher.module.launcher

import android.graphics.drawable.Drawable

data class AppEntry(
    val packageName: String,
    val activityName: String,
    val label: String,
    val initial: String,
    val sortKey: String,
    val icon: Drawable,
    val originalLabel: String = label,
    val isPinned: Boolean = false,
    val isFrequent: Boolean = false,
    val launchCount: Int = 0
)

data class AppSection(
    val letter: String,
    val apps: List<AppEntry>
)

package com.ouo.launcher.module.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

class AppRepository(private val context: Context) {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var cachedSections: List<AppSection> = emptyList()

    fun getCachedSections(): List<AppSection> = cachedSections

    fun loadAppsAsync(forceRefresh: Boolean = false, onLoaded: (List<AppSection>) -> Unit) {
        if (!forceRefresh && cachedSections.isNotEmpty()) {
            onLoaded(cachedSections)
            return
        }
        executor.execute {
            val sections = loadAppsSync()
            cachedSections = sections
            mainHandler.post { onLoaded(sections) }
        }
    }

    private fun loadAppsSync(): List<AppSection> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val selfPackage = context.packageName
        val entries = resolveInfos.mapNotNull { info ->
            val activityInfo = info.activityInfo ?: return@mapNotNull null
            if (activityInfo.packageName == selfPackage) return@mapNotNull null

            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                .ifEmpty { activityInfo.packageName }
            val (initial, sortKey) = InitialLetterResolver.resolve(label)
            val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                ?: pm.defaultActivityIcon

            AppEntry(
                packageName = activityInfo.packageName,
                activityName = activityInfo.name,
                label = label,
                initial = initial,
                sortKey = sortKey,
                icon = icon
            )
        }

        val grouped = entries.groupBy { it.initial }
        return InitialLetterResolver.LETTERS.mapNotNull { letter ->
            val apps = grouped[letter]?.sortedWith(
                compareBy<AppEntry> { it.sortKey }.thenBy { it.label }
            ) ?: return@mapNotNull null
            AppSection(letter = letter, apps = apps)
        }
    }

    fun launchApp(entry: AppEntry): Boolean {
        val explicitIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(entry.packageName, entry.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        return runCatching {
            context.startActivity(explicitIntent)
            true
        }.getOrElse {
            val fallback = context.packageManager.getLaunchIntentForPackage(entry.packageName)
                ?: return false
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching {
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
        }
    }

    fun shutdown() {
        executor.shutdownNow()
    }
}

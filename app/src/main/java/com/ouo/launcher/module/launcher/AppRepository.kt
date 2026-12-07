package com.ouo.launcher.module.launcher

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

class AppRepository(private val context: Context) {
    val prefs = AppLauncherPrefs(context)

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var packageReceiver: BroadcastReceiver? = null
    private var pendingPackageChangeRunnable: Runnable? = null

    @Volatile
    private var cachedSections: List<AppSection> = emptyList()

    fun getCachedSections(): List<AppSection> = cachedSections

    fun loadAppsAsync(forceRefresh: Boolean = false, onLoaded: (List<AppSection>) -> Unit) {
        if (!forceRefresh && cachedSections.isNotEmpty()) {
            onLoaded(cachedSections)
            return
        }
        if (executor.isShutdown) return
        runCatching {
            executor.execute {
                val sections = loadAppsSync()
                cachedSections = sections
                mainHandler.post { onLoaded(sections) }
            }
        }
    }

    fun loadHiddenAppsAsync(onLoaded: (List<Pair<String, String>>) -> Unit) {
        val hiddenPackages = prefs.getHiddenPackages()
        if (hiddenPackages.isEmpty()) {
            mainHandler.post { onLoaded(emptyList()) }
            return
        }
        if (executor.isShutdown) return
        runCatching {
            executor.execute {
                val pm = context.packageManager
                val aliases = prefs.getAllAliases()
                val labelByPackage = HashMap<String, String>()

                queryLauncherActivities(pm).forEach { info ->
                    val activityInfo = info.activityInfo ?: return@forEach
                    val pkg = activityInfo.packageName
                    if (pkg in hiddenPackages && !labelByPackage.containsKey(pkg)) {
                        val sysLabel = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                            .ifEmpty { pkg }
                        labelByPackage[pkg] = sysLabel
                    }
                }

                val result = hiddenPackages.map { pkg ->
                    val sysLabel = labelByPackage[pkg] ?: runCatching {
                        val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
                        } else {
                            @Suppress("DEPRECATION")
                            pm.getApplicationInfo(pkg, 0)
                        }
                        pm.getApplicationLabel(appInfo).toString().trim().ifEmpty { pkg }
                    }.getOrDefault(pkg)

                    val displayLabel = aliases[pkg]?.takeIf { it.isNotBlank() } ?: sysLabel
                    pkg to displayLabel
                }.sortedBy { it.second.lowercase() }

                mainHandler.post { onLoaded(result) }
            }
        }
    }

    private fun queryLauncherActivities(pm: PackageManager): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
    }

    private fun loadAppsSync(): List<AppSection> {
        val pm = context.packageManager
        val resolveInfos = queryLauncherActivities(pm)

        val hiddenSet = prefs.getHiddenPackages()
        val pinnedList = prefs.getPinnedPackages()
        val pinnedSet = pinnedList.toSet()
        val aliases = prefs.getAllAliases()
        val launchCounts = prefs.getAllLaunchCounts()

        val selfPackage = context.packageName
        val entries = resolveInfos.mapNotNull { info ->
            val activityInfo = info.activityInfo ?: return@mapNotNull null
            val pkg = activityInfo.packageName
            if (pkg == selfPackage || pkg in hiddenSet) return@mapNotNull null

            val originalLabel = info.loadLabel(pm)?.toString()?.trim().orEmpty()
                .ifEmpty { pkg }
            val effectiveLabel = aliases[pkg]?.takeIf { it.isNotBlank() } ?: originalLabel
            val (initial, sortKey) = InitialLetterResolver.resolve(effectiveLabel)
            val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                ?: pm.defaultActivityIcon
            val launchCount = launchCounts[pkg] ?: 0
            val isPinned = pkg in pinnedSet

            AppEntry(
                packageName = pkg,
                activityName = activityInfo.name,
                label = effectiveLabel,
                initial = initial,
                sortKey = sortKey,
                icon = icon,
                originalLabel = originalLabel,
                isPinned = isPinned,
                isFrequent = false,
                launchCount = launchCount
            )
        }

        val sections = mutableListOf<AppSection>()

        val firstEntryByPkg = LinkedHashMap<String, AppEntry>()
        entries.forEach { entry ->
            firstEntryByPkg.putIfAbsent(entry.packageName, entry)
        }

        val pinnedEntries = pinnedList.mapNotNull { pkg ->
            firstEntryByPkg[pkg]?.copy(
                initial = STAR_SECTION,
                isPinned = true,
                isFrequent = false
            )
        }

        val frequentEntries = firstEntryByPkg.values
            .filter { it.launchCount > 0 && it.packageName !in pinnedSet }
            .sortedWith(compareByDescending<AppEntry> { it.launchCount }.thenBy { it.label })
            .take(MAX_FREQUENT_APPS)
            .map {
                it.copy(
                    initial = STAR_SECTION,
                    isPinned = false,
                    isFrequent = true
                )
            }

        val starApps = pinnedEntries + frequentEntries
        if (starApps.isNotEmpty()) {
            sections.add(AppSection(letter = STAR_SECTION, apps = starApps))
        }

        val grouped = entries.groupBy { it.initial }
        InitialLetterResolver.LETTERS.forEach { letter ->
            val apps = grouped[letter]?.sortedWith(
                compareBy<AppEntry> { it.sortKey }.thenBy { it.label }
            ) ?: return@forEach
            sections.add(AppSection(letter = letter, apps = apps))
        }

        return sections
    }

    fun launchApp(entry: AppEntry): Boolean {
        val explicitIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(entry.packageName, entry.activityName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        val launched = runCatching {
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
        if (launched) {
            prefs.recordLaunch(entry.packageName)
            cachedSections = emptyList()
        }
        return launched
    }

    fun openAppInfo(packageName: String): Boolean {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun startPackageMonitor(onChanged: () -> Unit) {
        stopPackageMonitor()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                cachedSections = emptyList()
                pendingPackageChangeRunnable?.let { mainHandler.removeCallbacks(it) }
                val runnable = Runnable {
                    pendingPackageChangeRunnable = null
                    onChanged()
                }
                pendingPackageChangeRunnable = runnable
                mainHandler.postDelayed(runnable, PACKAGE_CHANGE_DEBOUNCE_MS)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED
            )
            packageReceiver = receiver
        }
    }

    fun stopPackageMonitor() {
        pendingPackageChangeRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingPackageChangeRunnable = null
        packageReceiver?.let { receiver ->
            runCatching { context.unregisterReceiver(receiver) }
        }
        packageReceiver = null
    }

    fun shutdown() {
        stopPackageMonitor()
        mainHandler.removeCallbacksAndMessages(null)
        executor.shutdownNow()
    }

    companion object {
        const val STAR_SECTION = AlphabetRailView.STAR_SECTION
        private const val MAX_FREQUENT_APPS = 6
        private const val PACKAGE_CHANGE_DEBOUNCE_MS = 150L
    }
}

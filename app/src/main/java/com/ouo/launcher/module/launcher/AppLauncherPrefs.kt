package com.ouo.launcher.module.launcher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * SharedPreferences-backed persistence for app launcher customizations:
 * pinned apps (ordered), hidden apps, custom aliases, and launch counts.
 */
class AppLauncherPrefs(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    @Synchronized
    fun getPinnedPackages(): List<String> {
        val raw = prefs.getString(KEY_PINNED_PACKAGES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            val seen = LinkedHashSet<String>()
            for (i in 0 until array.length()) {
                val pkg = array.optString(i).trim()
                if (pkg.isNotEmpty()) {
                    seen.add(pkg)
                }
            }
            seen.toList()
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun isPinned(pkg: String): Boolean = pkg in getPinnedPackages()

    @Synchronized
    fun togglePin(pkg: String): Boolean {
        val trimmed = pkg.trim()
        if (trimmed.isEmpty()) return false
        val current = getPinnedPackages().toMutableList()
        val nowPinned = if (current.remove(trimmed)) {
            false
        } else {
            current.add(trimmed)
            true
        }
        savePinnedPackages(current)
        return nowPinned
    }

    @Synchronized
    fun getHiddenPackages(): Set<String> {
        val raw = prefs.getString(KEY_HIDDEN_PACKAGES, null) ?: return emptySet()
        return runCatching {
            val array = JSONArray(raw)
            val result = LinkedHashSet<String>()
            for (i in 0 until array.length()) {
                val pkg = array.optString(i).trim()
                if (pkg.isNotEmpty()) {
                    result.add(pkg)
                }
            }
            result
        }.getOrDefault(emptySet())
    }

    @Synchronized
    fun isHidden(pkg: String): Boolean = pkg in getHiddenPackages()

    @Synchronized
    fun setHidden(pkg: String, hidden: Boolean) {
        val trimmed = pkg.trim()
        if (trimmed.isEmpty()) return
        val current = getHiddenPackages().toMutableSet()
        val changed = if (hidden) current.add(trimmed) else current.remove(trimmed)
        if (changed) {
            saveHiddenPackages(current)
        }
    }

    @Synchronized
    fun getAlias(pkg: String): String? = getAllAliases()[pkg]

    @Synchronized
    fun setAlias(pkg: String, alias: String?) {
        val trimmedPkg = pkg.trim()
        if (trimmedPkg.isEmpty()) return
        val current = getAllAliases().toMutableMap()
        val trimmedAlias = alias?.trim().orEmpty()
        if (trimmedAlias.isEmpty()) {
            if (current.remove(trimmedPkg) != null) {
                saveAliases(current)
            }
        } else {
            if (current[trimmedPkg] != trimmedAlias) {
                current[trimmedPkg] = trimmedAlias
                saveAliases(current)
            }
        }
    }

    @Synchronized
    fun getAllAliases(): Map<String, String> {
        val raw = prefs.getString(KEY_ALIASES, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val pkg = keys.next().trim()
                val alias = obj.optString(pkg).trim()
                if (pkg.isNotEmpty() && alias.isNotEmpty()) {
                    result[pkg] = alias
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    @Synchronized
    fun recordLaunch(pkg: String) {
        val trimmed = pkg.trim()
        if (trimmed.isEmpty()) return
        val current = getAllLaunchCounts().toMutableMap()
        current[trimmed] = (current[trimmed] ?: 0) + 1
        saveLaunchCounts(current)
    }

    @Synchronized
    fun getLaunchCount(pkg: String): Int = getAllLaunchCounts()[pkg] ?: 0

    @Synchronized
    fun getAllLaunchCounts(): Map<String, Int> {
        val raw = prefs.getString(KEY_LAUNCH_COUNTS, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = LinkedHashMap<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val pkg = keys.next().trim()
                val count = obj.optInt(pkg, 0)
                if (pkg.isNotEmpty() && count > 0) {
                    result[pkg] = count
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    /** Whether releasing a slide gesture without selecting an app automatically closes the overlay panel. */
    var dismissOnRailRelease: Boolean
        @Synchronized get() = prefs.getBoolean(KEY_DISMISS_ON_RAIL_RELEASE, false)
        @Synchronized set(value) {
            prefs.edit().putBoolean(KEY_DISMISS_ON_RAIL_RELEASE, value).apply()
        }

    @Synchronized
    fun toJsonObject(): JSONObject {
        return JSONObject().apply {
            put(KEY_PINNED_PACKAGES, JSONArray(getPinnedPackages()))
            put(KEY_HIDDEN_PACKAGES, JSONArray(getHiddenPackages().toList()))
            put(KEY_ALIASES, JSONObject().apply {
                getAllAliases().forEach { (pkg, alias) -> put(pkg, alias) }
            })
            put(KEY_LAUNCH_COUNTS, JSONObject().apply {
                getAllLaunchCounts().forEach { (pkg, count) -> put(pkg, count) }
            })
            put(KEY_DISMISS_ON_RAIL_RELEASE, dismissOnRailRelease)
        }
    }

    @Synchronized
    fun importJsonObject(obj: JSONObject) {
        val pinned = buildList {
            val arr = obj.optJSONArray(KEY_PINNED_PACKAGES)
            if (arr != null) {
                val seen = HashSet<String>()
                for (i in 0 until arr.length()) {
                    val pkg = arr.optString(i).trim()
                    if (pkg.isNotEmpty() && seen.add(pkg)) {
                        add(pkg)
                    }
                }
            }
        }

        val hidden = buildSet {
            val arr = obj.optJSONArray(KEY_HIDDEN_PACKAGES)
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val pkg = arr.optString(i).trim()
                    if (pkg.isNotEmpty()) {
                        add(pkg)
                    }
                }
            }
        }

        val aliases = buildMap {
            val mapObj = obj.optJSONObject(KEY_ALIASES)
            if (mapObj != null) {
                val keys = mapObj.keys()
                while (keys.hasNext()) {
                    val pkg = keys.next().trim()
                    val alias = mapObj.optString(pkg).trim()
                    if (pkg.isNotEmpty() && alias.isNotEmpty()) {
                        put(pkg, alias)
                    }
                }
            }
        }

        val launchCounts = buildMap {
            val mapObj = obj.optJSONObject(KEY_LAUNCH_COUNTS)
            if (mapObj != null) {
                val keys = mapObj.keys()
                while (keys.hasNext()) {
                    val pkg = keys.next().trim()
                    val count = mapObj.optInt(pkg, 0)
                    if (pkg.isNotEmpty() && count > 0) {
                        put(pkg, count)
                    }
                }
            }
        }

        val editor = prefs.edit()
            .putString(KEY_PINNED_PACKAGES, JSONArray(pinned).toString())
            .putString(KEY_HIDDEN_PACKAGES, JSONArray(hidden.toList()).toString())
            .putString(KEY_ALIASES, JSONObject(aliases).toString())
            .putString(KEY_LAUNCH_COUNTS, JSONObject(launchCounts).toString())
        if (obj.has(KEY_DISMISS_ON_RAIL_RELEASE)) {
            editor.putBoolean(KEY_DISMISS_ON_RAIL_RELEASE, obj.optBoolean(KEY_DISMISS_ON_RAIL_RELEASE, false))
        }
        editor.apply()
    }

    /**
     * Lightweight snapshot signature for detecting preference changes across instances
     * (e.g. JSON import or unhiding apps from MainActivity).
     */
    @Synchronized
    fun getStateSignature(): String {
        return buildString {
            append(prefs.getString(KEY_PINNED_PACKAGES, ""))
            append('|')
            append(prefs.getString(KEY_HIDDEN_PACKAGES, ""))
            append('|')
            append(prefs.getString(KEY_ALIASES, ""))
            append('|')
            append(prefs.getString(KEY_LAUNCH_COUNTS, ""))
        }
    }

    private fun savePinnedPackages(pinned: List<String>) {
        prefs.edit().putString(KEY_PINNED_PACKAGES, JSONArray(pinned).toString()).apply()
    }

    private fun saveHiddenPackages(hidden: Set<String>) {
        prefs.edit().putString(KEY_HIDDEN_PACKAGES, JSONArray(hidden.toList()).toString()).apply()
    }

    private fun saveAliases(aliases: Map<String, String>) {
        prefs.edit().putString(KEY_ALIASES, JSONObject(aliases).toString()).apply()
    }

    private fun saveLaunchCounts(counts: Map<String, Int>) {
        prefs.edit().putString(KEY_LAUNCH_COUNTS, JSONObject(counts).toString()).apply()
    }

    companion object {
        const val PREFS_NAME = "floating_launcher_apps"
        private const val KEY_PINNED_PACKAGES = "pinnedPackages"
        private const val KEY_HIDDEN_PACKAGES = "hiddenPackages"
        private const val KEY_ALIASES = "aliases"
        private const val KEY_LAUNCH_COUNTS = "launchCounts"
        private const val KEY_DISMISS_ON_RAIL_RELEASE = "dismissOnRailRelease"
    }
}

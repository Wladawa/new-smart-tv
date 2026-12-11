package com.example.smarttvtuner

import android.content.Context
import androidx.compose.runtime.Immutable
import com.example.smarttvtuner.model.ShelfType
import org.json.JSONArray
import org.json.JSONObject

enum class TileSizeMode(
    val id: String,
    val label: String,
    val favWidthDp: Int,
    val favHeightDp: Int,
    val compactWidthDp: Int,
    val compactHeightDp: Int,
    val allAppsColumns: Int
) {
    COMPACT(
        id = "compact",
        label = "Компактные",
        favWidthDp = 152,
        favHeightDp = 92,
        compactWidthDp = 132,
        compactHeightDp = 80,
        allAppsColumns = 6
    ),
    STANDARD(
        id = "standard",
        label = "Стандарт",
        favWidthDp = 182,
        favHeightDp = 112,
        compactWidthDp = 156,
        compactHeightDp = 94,
        allAppsColumns = 5
    ),
    LARGE(
        id = "large",
        label = "Крупные",
        favWidthDp = 212,
        favHeightDp = 128,
        compactWidthDp = 180,
        compactHeightDp = 108,
        allAppsColumns = 4
    );

    companion object {
        fun fromId(raw: String?): TileSizeMode {
            return entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: STANDARD
        }
    }
}

@Immutable
data class DesktopPersonalizationConfig(
    val tileSizeMode: TileSizeMode = TileSizeMode.STANDARD,
    val showRecommendationsShelf: Boolean = true,
    val showHistoryShelf: Boolean = true,
    val showContinueWatchingShelf: Boolean = true,
    val showMediaShelf: Boolean = true,
    val hiddenPackages: Set<String> = emptySet()
) {
    fun visibleLowerShelves(): List<ShelfType> = buildList {
        if (showRecommendationsShelf) add(ShelfType.RECOMMENDATIONS)
        if (showHistoryShelf) add(ShelfType.HISTORY)
        if (showContinueWatchingShelf) add(ShelfType.CONTINUE_WATCHING)
        if (showMediaShelf) add(ShelfType.MEDIA)
        add(ShelfType.ALL)
    }

    fun firstLowerShelf(): ShelfType = visibleLowerShelves().first()

    fun previousLowerShelf(current: ShelfType): ShelfType? {
        val list = visibleLowerShelves()
        val idx = list.indexOf(current)
        return if (idx > 0) list[idx - 1] else null
    }

    fun nextLowerShelf(current: ShelfType): ShelfType? {
        val list = visibleLowerShelves()
        val idx = list.indexOf(current)
        return if (idx in 0 until list.lastIndex) list[idx + 1] else null
    }

    fun summaryBadge(): String {
        val enabledShelves = visibleLowerShelves().size
        val hiddenPart = if (hiddenPackages.isNotEmpty()) ", скрыто ${hiddenPackages.size}" else ""
        return "${tileSizeMode.label} · полок $enabledShelves$hiddenPart"
    }

    fun encodeToString(): String {
        val flags = listOf(
            if (showRecommendationsShelf) "1" else "0",
            if (showHistoryShelf) "1" else "0",
            if (showContinueWatchingShelf) "1" else "0",
            if (showMediaShelf) "1" else "0"
        ).joinToString("")
        val hiddenCsv = hiddenPackages.map { it.trim() }.filter { it.isNotBlank() }.sorted().joinToString(",")
        return "v1|${tileSizeMode.id}|$flags|$hiddenCsv"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("tileSizeMode", tileSizeMode.id)
        put("showRecommendationsShelf", showRecommendationsShelf)
        put("showHistoryShelf", showHistoryShelf)
        put("showContinueWatchingShelf", showContinueWatchingShelf)
        put("showMediaShelf", showMediaShelf)
        put("hiddenPackages", JSONArray(hiddenPackages.sorted()))
    }

    companion object {
        fun decodeFromString(raw: String?): DesktopPersonalizationConfig {
            val s = raw?.trim().orEmpty()
            if (!s.startsWith("v1|")) return DesktopPersonalizationConfig()
            val parts = s.split("|", limit = 4)
            if (parts.size < 3) return DesktopPersonalizationConfig()
            val mode = TileSizeMode.fromId(parts[1])
            val flags = parts[2]
            val hidden = if (parts.size >= 4 && parts[3].isNotBlank()) {
                parts[3].split(",").map { it.trim() }.filter { it.isNotBlank() }.toSet()
            } else {
                emptySet()
            }
            return DesktopPersonalizationConfig(
                tileSizeMode = mode,
                showRecommendationsShelf = flags.getOrNull(0) != '0',
                showHistoryShelf = flags.getOrNull(1) != '0',
                showContinueWatchingShelf = flags.getOrNull(2) != '0',
                showMediaShelf = flags.getOrNull(3) != '0',
                hiddenPackages = hidden
            )
        }

        fun fromJson(obj: JSONObject?): DesktopPersonalizationConfig {
            if (obj == null) return DesktopPersonalizationConfig()
            val hidden = LinkedHashSet<String>()
            val arr = obj.optJSONArray("hiddenPackages")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val pkg = arr.optString(i, "").trim()
                    if (pkg.isNotBlank()) hidden.add(pkg)
                }
            }
            return DesktopPersonalizationConfig(
                tileSizeMode = TileSizeMode.fromId(obj.optString("tileSizeMode", TileSizeMode.STANDARD.id)),
                showRecommendationsShelf = obj.optBoolean("showRecommendationsShelf", true),
                showHistoryShelf = obj.optBoolean("showHistoryShelf", true),
                showContinueWatchingShelf = obj.optBoolean("showContinueWatchingShelf", true),
                showMediaShelf = obj.optBoolean("showMediaShelf", true),
                hiddenPackages = hidden
            )
        }
    }
}

object DesktopPersonalizationPolicy {
    /**
     * Фильтрует список пакетов по скрытым приложениям.
     * Если пользователь случайно попытался скрыть все приложения до нуля — возвращает исходный список,
     * чтобы рабочий стол никогда не оставался без единого фокусируемого элемента.
     */
    fun <T> filterVisibleApps(
        apps: List<T>,
        hiddenPackages: Set<String>,
        packageSelector: (T) -> String
    ): List<T> {
        if (hiddenPackages.isEmpty() || apps.isEmpty()) return apps
        val visible = apps.filterNot { packageSelector(it) in hiddenPackages }
        return visible.ifEmpty { apps }
    }

    fun canHidePackage(
        targetPackage: String,
        allPackageNames: Collection<String>,
        currentHidden: Set<String>
    ): Boolean {
        if (targetPackage.isBlank()) return false
        val remainingVisible = allPackageNames.count { it != targetPackage && it !in currentHidden }
        return remainingVisible >= 1
    }
}

object DesktopPersonalizationStore {
    private const val PREFS_NAME = "launcher_prefs"
    private const val KEY_PERSONALIZATION_JSON = "desktop_personalization_v1"

    fun load(context: Context): DesktopPersonalizationConfig {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PERSONALIZATION_JSON, null)
            .orEmpty()
        if (raw.isBlank()) return DesktopPersonalizationConfig()
        if (raw.startsWith("v1|")) {
            return DesktopPersonalizationConfig.decodeFromString(raw)
        }
        return runCatching {
            DesktopPersonalizationConfig.fromJson(JSONObject(raw))
        }.getOrDefault(DesktopPersonalizationConfig())
    }

    fun save(context: Context, config: DesktopPersonalizationConfig) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PERSONALIZATION_JSON, config.encodeToString())
            .apply()
    }
}

package com.example.smarttvtuner

import android.content.Context

/**
 * Хранилище и сверхбыстрый in-memory кэш переназначенных кнопок пульта ДУ.
 * Чтение в горячем пути VoiceButtonService.onKeyEvent() происходит из @Volatile Map без обращения к диску.
 */
object RemoteButtonManager {

    private const val PREFS_NAME = "launcher_prefs"
    private const val KEY_BINDINGS_RAW = "remote_button_bindings_v1"

    @Volatile
    private var cachedMap: Map<Int, RemoteButtonBinding> = emptyMap()

    @Volatile
    private var loaded: Boolean = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        reload(context)
    }

    fun reload(context: Context) {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BINDINGS_RAW, "")
            .orEmpty()
        val list = RemoteButtonPolicy.deserializeBindings(raw)
        cachedMap = list.associateBy { it.keyCode }
        loaded = true
    }

    fun getBinding(context: Context, keyCode: Int): RemoteButtonBinding? {
        if (!loaded) ensureLoaded(context)
        return cachedMap[keyCode]
    }

    fun getAllBindings(context: Context): List<RemoteButtonBinding> {
        if (!loaded) ensureLoaded(context)
        return cachedMap.values.sortedBy { it.keyCode }
    }

    fun saveBinding(context: Context, keyCode: Int, actionId: String, actionLabel: String): Boolean {
        if (!RemoteButtonPolicy.isRemappableKeyCode(keyCode) || actionId.isBlank()) return false
        ensureLoaded(context)
        val updated = cachedMap.toMutableMap()
        updated[keyCode] = RemoteButtonBinding(
            keyCode = keyCode,
            keyLabel = RemoteButtonPolicy.describeKeyCode(keyCode),
            actionId = actionId.trim(),
            actionLabel = actionLabel.trim().ifBlank { RemoteButtonPolicy.defaultActionLabel(actionId) }
        )
        persist(context, updated)
        return true
    }

    fun removeBinding(context: Context, keyCode: Int) {
        ensureLoaded(context)
        if (!cachedMap.containsKey(keyCode)) return
        val updated = cachedMap.toMutableMap()
        updated.remove(keyCode)
        persist(context, updated)
    }

    fun exportRaw(context: Context): String {
        ensureLoaded(context)
        return RemoteButtonPolicy.serializeBindings(cachedMap.values.toList())
    }

    fun importRaw(context: Context, raw: String) {
        val list = RemoteButtonPolicy.deserializeBindings(raw)
        persist(context, list.associateBy { it.keyCode })
    }

    private fun persist(context: Context, map: Map<Int, RemoteButtonBinding>) {
        val serialized = RemoteButtonPolicy.serializeBindings(map.values.toList())
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BINDINGS_RAW, serialized)
            .apply()
        cachedMap = map.toMap()
        loaded = true
    }
}

package org.graphdesk.android

import android.content.Context

/** Testable key-value backend for persisted block expansion state. */
internal interface ExpansionKeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

internal class MapExpansionKeyValueStore(initial: Map<String, String> = emptyMap()) : ExpansionKeyValueStore {
    private val values = initial.toMutableMap()

    override fun getString(key: String): String? = values[key]

    override fun putString(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }

    fun snapshot(): Map<String, String> = values.toMap()
}

private class SharedPreferencesExpansionStore(
    private val preferences: android.content.SharedPreferences,
) : ExpansionKeyValueStore {
    override fun getString(key: String): String? = preferences.getString(key, null)

    override fun putString(key: String, value: String?) {
        val editor = preferences.edit()
        if (value == null) editor.remove(key) else editor.putString(key, value)
        editor.apply()
    }
}

/**
 * Persists per-graph, per-block outline collapse state. Blocks are expanded by
 * default; only explicit collapse and effective auto-expansion are stored so a
 * focused or revealed row is never recreated hidden after navigation/restart.
 * Related Pages disclosure state is intentionally tracked separately.
 */
internal class WorkspaceExpansionPreferences(private val store: ExpansionKeyValueStore) {
    constructor(context: Context) : this(
        SharedPreferencesExpansionStore(
            context.applicationContext.getSharedPreferences("workspace_expansion", Context.MODE_PRIVATE),
        ),
    )

    private fun key(graphId: String, blockId: String) = "$graphId/$blockId"

    fun collapsed(graphId: String, blockIds: Collection<String>): Set<String> =
        blockIds.filterTo(linkedSetOf()) { blockId -> store.getString(key(graphId, blockId)) == COLLAPSED }

    fun setCollapsed(graphId: String, blockId: String, collapsed: Boolean) {
        store.putString(key(graphId, blockId), if (collapsed) COLLAPSED else EXPANDED)
    }

    private companion object {
        const val COLLAPSED = "1"
        const val EXPANDED = "0"
    }
}

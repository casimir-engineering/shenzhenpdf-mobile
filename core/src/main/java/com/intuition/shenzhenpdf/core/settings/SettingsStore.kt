package com.intuition.shenzhenpdf.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * A typed setting. Declare once as a top-level `val` in the module that owns it, with a name prefixed by the
 * module ("index.semantic", "remote.servers"); core and app settings have no prefix.
 * Secrets (passwords, tokens) never go here: they belong in the Android Keystore-backed store of their module.
 */
class Setting<T> private constructor(val key: Preferences.Key<T>, val default: T) {
    val name: String get() = key.name

    companion object {
        fun bool(name: String, default: Boolean) = Setting(booleanPreferencesKey(name), default)
        fun int(name: String, default: Int) = Setting(intPreferencesKey(name), default)
        fun long(name: String, default: Long) = Setting(longPreferencesKey(name), default)
        fun string(name: String, default: String) = Setting(stringPreferencesKey(name), default)
        fun stringSet(name: String, default: Set<String> = emptySet()) = Setting(stringSetPreferencesKey(name), default)
    }
}

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * App settings on DataStore (one file, "settings"). Read with [flow] in UI and long-lived code, [get] for a
 * one-off value; write with [set] or [edit]. One instance: [com.intuition.shenzhenpdf.core.AppGraph.settings].
 */
class SettingsStore(context: Context) {
    /** The underlying store, for bulk reads (e.g. a settings page showing many values). */
    val dataStore: DataStore<Preferences> = context.applicationContext.settingsDataStore

    fun <T> flow(setting: Setting<T>): Flow<T> =
        dataStore.data.map { it[setting.key] ?: setting.default }.distinctUntilChanged()

    suspend fun <T> get(setting: Setting<T>): T = flow(setting).first()

    suspend fun <T> set(setting: Setting<T>, value: T) {
        dataStore.edit { it[setting.key] = value }
    }

    suspend fun <T> reset(setting: Setting<T>) {
        dataStore.edit { it.remove(setting.key) }
    }

    /** Several changes at once. */
    suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        dataStore.edit(block)
    }
}

/** Settings shared by every module. */
object CoreSettings {
    /** The name comments, replies and signatures are signed with; empty = the device's name. */
    val authorName = Setting.string("authorName", "")
    /** "system", "light", "dark". */
    val theme = Setting.string("theme", "system")
    /** True on e-ink screens (Boox and the like): no animations, no gradients, strong contrast. Set on first run. */
    val einkMode = Setting.bool("einkMode", false)
    /** Whether a finger draws in Annotate (otherwise only a stylus draws and a finger scrolls). */
    val drawWithFinger = Setting.bool("drawWithFinger", false)
    /** The last highlighter colour (ARGB), shared by Annotate's highlighter and the selection menu's Highlight. */
    val highlightColor = Setting.int("annotate.highlighter.color", 0xFFFFD43B.toInt())
    /** Files (documents, a signature's photo) are chosen in SZ Files when it is installed (false: Android's pickers). */
    val pickWithSzFiles = Setting.bool("pickWithSzFiles", true)
}

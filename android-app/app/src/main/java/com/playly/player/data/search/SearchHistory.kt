package com.playly.player.data.search

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.searchHistoryStore: DataStore<Preferences> by preferencesDataStore(name = "search_history")

/** Rules for the recent-search list; pure, so they are unit-tested. */
object SearchHistoryRules {
    const val LIMIT = 20

    /** [query] goes to the top; an older copy (any letter case) leaves, the oldest falls off past [LIMIT]. */
    fun add(history: List<String>, query: String): List<String> {
        val text = query.trim().replace(Regex("\\s+"), " ")
        if (text.isEmpty()) return history
        return (listOf(text) + history.filterNot { it.equals(text, ignoreCase = true) }).take(LIMIT)
    }

    fun remove(history: List<String>, query: String): List<String> = history.filterNot { it == query }

    internal fun decode(raw: String?): List<String> = raw?.split(SEPARATOR)?.filter { it.isNotBlank() }.orEmpty()

    internal fun encode(history: List<String>): String = history.joinToString(SEPARATOR)

    private const val SEPARATOR = "\u001F"
}

/** Recent searches, newest first. Kept on the device only, in its own small store (not in backups). */
class SearchHistory(context: Context) {
    private val store = context.applicationContext.searchHistoryStore

    val queries: Flow<List<String>> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { SearchHistoryRules.decode(it[KEY]) }

    suspend fun add(query: String) = update { SearchHistoryRules.add(it, query) }

    suspend fun remove(query: String) = update { SearchHistoryRules.remove(it, query) }

    private suspend fun update(change: (List<String>) -> List<String>) {
        store.edit { it[KEY] = SearchHistoryRules.encode(change(SearchHistoryRules.decode(it[KEY]))) }
    }

    private companion object {
        val KEY = stringPreferencesKey("queries")
    }
}

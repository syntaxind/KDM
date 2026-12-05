package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "katalis_prefs")

enum class ThemeMode {
  SYSTEM,
  LIGHT,
  DARK,
}

enum class AppLanguage(val tag: String?) {
  SYSTEM(null),
  INDONESIAN("in"),
  ENGLISH("en"),
}

data class UserPreferences(
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val language: AppLanguage = AppLanguage.SYSTEM,
  val connections: Int = 4,
)

class UserPreferencesRepository(private val context: Context) {

  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val LANGUAGE = stringPreferencesKey("app_language")
    val CONNECTIONS = intPreferencesKey("connections")
  }

  val preferences: Flow<UserPreferences> =
    context.dataStore.data.map { prefs ->
      val theme =
        prefs[Keys.THEME_MODE]?.let { name ->
          runCatching { ThemeMode.valueOf(name) }.getOrNull()
        } ?: ThemeMode.SYSTEM
      val lang =
        prefs[Keys.LANGUAGE]?.let { name ->
          runCatching { AppLanguage.valueOf(name) }.getOrNull()
        } ?: AppLanguage.SYSTEM
      UserPreferences(themeMode = theme, language = lang, connections = prefs[Keys.CONNECTIONS] ?: 4)
    }

  suspend fun setThemeMode(mode: ThemeMode) {
    context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
  }

  suspend fun setConnections(count: Int) {
    context.dataStore.edit { it[Keys.CONNECTIONS] = count }
  }

  suspend fun setLanguage(language: AppLanguage) {
    context.dataStore.edit { it[Keys.LANGUAGE] = language.name }
  }
}

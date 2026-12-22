package com.makapp.android.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.makapp.android.core.data.SettingsRepository
import com.makapp.android.core.model.AppSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.makAppDataStore: DataStore<Preferences> by preferencesDataStore(name = "makapp_settings")

class SettingsRepositoryImpl(
    private val context: Context,
) : SettingsRepository {

    private val dataStore: DataStore<Preferences>
        get() = context.applicationContext.makAppDataStore

    override fun observeSettings(): Flow<AppSettings> {
        return dataStore.data
            .catch { throwable ->
                if (throwable is IOException) {
                    emit(emptyPreferences())
                } else {
                    throw throwable
                }
            }
            .map { prefs -> prefs.toAppSettings() }
    }

    override suspend fun getSettings(): AppSettings {
        return observeSettings().first()
    }

    override suspend fun updateSettings(settings: AppSettings) {
        val sanitizedInterval = if (settings.syncIntervalHours <= 0) 2 else settings.syncIntervalHours.coerceIn(1, 24)
        dataStore.edit { prefs ->
            prefs[KEY_YOUTUBE_API_KEY] = settings.youtubeApiKey.trim()
            prefs[KEY_YOUTUBE_CHANNEL_INPUT] = settings.youtubeChannelInput.trim()
            prefs[KEY_APIFY_TOKEN] = settings.apifyToken.trim()
            prefs[KEY_INSTAGRAM_USERNAME] = settings.instagramUsername.trim().removePrefix("@")
            prefs[KEY_TIKTOK_USERNAME] = settings.tiktokUsername.trim().removePrefix("@")
            prefs[KEY_SYNC_INTERVAL_HOURS] = sanitizedInterval
            prefs[KEY_FIREBASE_PROJECT_ID] = settings.firebaseProjectId.trim()
            prefs[KEY_FIREBASE_API_KEY] = settings.firebaseApiKey.trim()
            prefs[KEY_INSTAGRAM_ACCESS_TOKEN] = settings.instagramAccessToken.trim()
            prefs[KEY_INSTAGRAM_ACCOUNT_ID] = settings.instagramAccountId.trim()
            prefs[KEY_TIKTOK_CLIENT_KEY] = settings.tiktokClientKey.trim()
            prefs[KEY_TIKTOK_CLIENT_SECRET] = settings.tiktokClientSecret.trim()
            prefs[KEY_TIKTOK_ACCESS_TOKEN] = settings.tiktokAccessToken.trim()
            prefs[KEY_TIKTOK_REFRESH_TOKEN] = settings.tiktokRefreshToken.trim()
            prefs[KEY_TIKTOK_TOKEN_EXPIRES_AT_MS] = settings.tiktokTokenExpiresAtEpochMs
            prefs[KEY_WALLET_REMINDER_ENABLED] = settings.walletReminderEnabled
            prefs[KEY_WALLET_REMINDER_HOUR] = settings.walletReminderHour.coerceIn(0, 23)
            prefs[KEY_WALLET_REMINDER_MINUTE] = settings.walletReminderMinute.coerceIn(0, 59)
        }
    }

    private fun Preferences.toAppSettings(): AppSettings = AppSettings(
        youtubeApiKey = this[KEY_YOUTUBE_API_KEY].orEmpty(),
        youtubeChannelInput = this[KEY_YOUTUBE_CHANNEL_INPUT].orEmpty(),
        apifyToken = this[KEY_APIFY_TOKEN].orEmpty(),
        instagramUsername = this[KEY_INSTAGRAM_USERNAME].orEmpty(),
        tiktokUsername = this[KEY_TIKTOK_USERNAME].orEmpty(),
        syncIntervalHours = this[KEY_SYNC_INTERVAL_HOURS] ?: 2,
        firebaseProjectId = this[KEY_FIREBASE_PROJECT_ID].orEmpty(),
        firebaseApiKey = this[KEY_FIREBASE_API_KEY].orEmpty(),
        instagramAccessToken = this[KEY_INSTAGRAM_ACCESS_TOKEN].orEmpty(),
        instagramAccountId = this[KEY_INSTAGRAM_ACCOUNT_ID].orEmpty(),
        tiktokClientKey = this[KEY_TIKTOK_CLIENT_KEY].orEmpty(),
        tiktokClientSecret = this[KEY_TIKTOK_CLIENT_SECRET].orEmpty(),
        tiktokAccessToken = this[KEY_TIKTOK_ACCESS_TOKEN].orEmpty(),
        tiktokRefreshToken = this[KEY_TIKTOK_REFRESH_TOKEN].orEmpty(),
        tiktokTokenExpiresAtEpochMs = this[KEY_TIKTOK_TOKEN_EXPIRES_AT_MS] ?: 0L,
        walletReminderEnabled = this[KEY_WALLET_REMINDER_ENABLED] ?: false,
        walletReminderHour = (this[KEY_WALLET_REMINDER_HOUR] ?: 21).coerceIn(0, 23),
        walletReminderMinute = (this[KEY_WALLET_REMINDER_MINUTE] ?: 0).coerceIn(0, 59),
    )

    private companion object {
        val KEY_YOUTUBE_API_KEY = stringPreferencesKey("youtube_api_key")
        val KEY_YOUTUBE_CHANNEL_INPUT = stringPreferencesKey("youtube_channel_input")
        val KEY_APIFY_TOKEN = stringPreferencesKey("apify_token")
        val KEY_INSTAGRAM_USERNAME = stringPreferencesKey("instagram_username")
        val KEY_TIKTOK_USERNAME = stringPreferencesKey("tiktok_username")
        val KEY_SYNC_INTERVAL_HOURS = intPreferencesKey("sync_interval_hours")
        val KEY_FIREBASE_PROJECT_ID = stringPreferencesKey("firebase_project_id")
        val KEY_FIREBASE_API_KEY = stringPreferencesKey("firebase_api_key")
        val KEY_INSTAGRAM_ACCESS_TOKEN = stringPreferencesKey("instagram_access_token")
        val KEY_INSTAGRAM_ACCOUNT_ID = stringPreferencesKey("instagram_account_id")
        val KEY_TIKTOK_CLIENT_KEY = stringPreferencesKey("tiktok_client_key")
        val KEY_TIKTOK_CLIENT_SECRET = stringPreferencesKey("tiktok_client_secret")
        val KEY_TIKTOK_ACCESS_TOKEN = stringPreferencesKey("tiktok_access_token")
        val KEY_TIKTOK_REFRESH_TOKEN = stringPreferencesKey("tiktok_refresh_token")
        val KEY_TIKTOK_TOKEN_EXPIRES_AT_MS = longPreferencesKey("tiktok_token_expires_at_ms")
        val KEY_WALLET_REMINDER_ENABLED = booleanPreferencesKey("wallet_reminder_enabled")
        val KEY_WALLET_REMINDER_HOUR = intPreferencesKey("wallet_reminder_hour")
        val KEY_WALLET_REMINDER_MINUTE = intPreferencesKey("wallet_reminder_minute")
    }
}

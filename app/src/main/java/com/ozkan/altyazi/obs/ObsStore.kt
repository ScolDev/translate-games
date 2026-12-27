package com.ozkan.altyazi.obs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.obsStore: DataStore<Preferences> by preferencesDataStore(name = "obs")

/** The last OBS server that accepted a session. [password] is null when none is needed or it was lost. */
class SavedObs(val endpoint: ObsEndpoint, val password: String?)

/** Kept apart from the app settings, so the password never travels with them. */
class ObsStore(context: Context, private val cipher: ObsPasswordCipher = ObsPasswordCipher()) {

    private val store = context.applicationContext.obsStore
    private val hostKey = stringPreferencesKey("host")
    private val portKey = intPreferencesKey("port")
    private val passwordKey = stringPreferencesKey("password")

    suspend fun load(): SavedObs? = withContext(Dispatchers.IO) {
        val prefs = store.data.catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }.first()
        val host = prefs[hostKey] ?: return@withContext null
        val stored = prefs[passwordKey]
        val password = stored?.let(cipher::decrypt)
        // An undecryptable value is useless; drop it so the user is simply asked again.
        if (stored != null && password == null) runCatching { store.edit { it.remove(passwordKey) } }
        SavedObs(ObsEndpoint(host, prefs[portKey] ?: ObsEndpoint.DEFAULT_PORT), password)
    }

    /** Failing to persist only means typing the details again, so errors are swallowed. */
    suspend fun save(endpoint: ObsEndpoint, password: String?) = withContext(Dispatchers.IO) {
        val encrypted = password?.let(cipher::encrypt)
        try {
            store.edit { prefs ->
                prefs[hostKey] = endpoint.host
                prefs[portKey] = endpoint.port
                if (encrypted != null) prefs[passwordKey] = encrypted else prefs.remove(passwordKey)
            }
        } catch (e: IOException) {
            // Nothing to do.
        }
    }
}

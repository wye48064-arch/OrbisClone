package com.ljyh.mei.utils

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

// Distinct file name so MeiloX SourcePreferences / BundledSourceProvisioner never collide with Orbis's own DataStore instance.
val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "meisource_settings")

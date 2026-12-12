package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.EnhanceFilter
import com.example.data.model.ScannerSettingsState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.scannerDataStore: DataStore<Preferences> by preferencesDataStore(name = "bscanner_settings")

class ScannerPreferences(private val context: Context) {
    private object Keys {
        val AUTO_CROP = booleanPreferencesKey("auto_crop_straighten")
        val AUTO_ENHANCE = booleanPreferencesKey("auto_enhance_clarity")
        val AUTO_SHARPEN = booleanPreferencesKey("auto_sharpen_text")
        val DEFAULT_FILTER = stringPreferencesKey("default_filter")
        val HIGH_QUALITY_PDF = booleanPreferencesKey("high_quality_pdf")
    }

    val settingsFlow: Flow<ScannerSettingsState> = context.scannerDataStore.data.map { prefs ->
        val filterName = prefs[Keys.DEFAULT_FILTER] ?: EnhanceFilter.MAGIC_COLOR.name
        val filter = EnhanceFilter.entries.firstOrNull { it.name == filterName } ?: EnhanceFilter.MAGIC_COLOR
        ScannerSettingsState(
            autoCropStraighten = prefs[Keys.AUTO_CROP] ?: true,
            autoEnhanceClarity = prefs[Keys.AUTO_ENHANCE] ?: true,
            autoSharpenText = prefs[Keys.AUTO_SHARPEN] ?: true,
            defaultFilter = filter,
            highQualityPdf = prefs[Keys.HIGH_QUALITY_PDF] ?: true
        )
    }

    suspend fun setAutoCropStraighten(enabled: Boolean) {
        context.scannerDataStore.edit { it[Keys.AUTO_CROP] = enabled }
    }

    suspend fun setAutoEnhanceClarity(enabled: Boolean) {
        context.scannerDataStore.edit { it[Keys.AUTO_ENHANCE] = enabled }
    }

    suspend fun setAutoSharpenText(enabled: Boolean) {
        context.scannerDataStore.edit { it[Keys.AUTO_SHARPEN] = enabled }
    }

    suspend fun setDefaultFilter(filter: EnhanceFilter) {
        context.scannerDataStore.edit { it[Keys.DEFAULT_FILTER] = filter.name }
    }

    suspend fun setHighQualityPdf(enabled: Boolean) {
        context.scannerDataStore.edit { it[Keys.HIGH_QUALITY_PDF] = enabled }
    }
}

package com.josiskino.fieldops.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.josiskino.fieldops.domain.Language
import com.josiskino.fieldops.domain.Role
import com.josiskino.fieldops.domain.WorkspacePreferences
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.workspaceStore by preferencesDataStore("workspace")

internal class DataStoreWorkspacePreferences(context: Context) : WorkspacePreferences {
    private val store = context.applicationContext.workspaceStore
    private val values = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    override val role = values.map { values ->
        Role.entries.firstOrNull { it.name == values[ROLE] } ?: Role.TECHNICIAN
    }

    override val language = values.map { values ->
        Language.entries.firstOrNull { it.tag == values[LANGUAGE] } ?: Language.SYSTEM
    }

    override val technicianId = values.map { it[TECHNICIAN] ?: "tech-1" }

    override suspend fun setRole(role: Role) {
        store.edit { it[ROLE] = role.name }
    }

    override suspend fun setLanguage(language: Language) {
        store.edit { it[LANGUAGE] = language.tag }
    }

    override suspend fun setTechnicianId(id: String) {
        store.edit { it[TECHNICIAN] = id }
    }

    private companion object {
        val TECHNICIAN = stringPreferencesKey("technician_id")
        val ROLE = stringPreferencesKey("role")
        val LANGUAGE = stringPreferencesKey("language")
    }
}

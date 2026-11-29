package com.example.famecam.data.storage

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.example.famecam.data.storage.JsonMappers.mapObjects
import com.example.famecam.data.storage.JsonMappers.toJson
import com.example.famecam.data.storage.JsonMappers.toJsonArray
import com.example.famecam.domain.model.BuiltInFilmSimulations
import com.example.famecam.domain.model.BuiltInProSetups
import com.example.famecam.domain.model.CameraSettings
import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.domain.model.ProSetup
import com.example.famecam.domain.repository.RecipeRepository
import com.example.famecam.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * SharedPreferences + org.json persistence for custom film recipes, pro setups and app settings.
 * In-memory [StateFlow]s are the source of truth; writes are applied asynchronously (`apply()`).
 * First run seeds the "Amber Film" preset and the built-in pro setups.
 */
class JsonPreferencesStore(context: Context) : RecipeRepository, SettingsRepository {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _customRecipes = MutableStateFlow(loadCustomRecipes())
    override val customRecipes: StateFlow<List<FilmSimulation>> = _customRecipes.asStateFlow()

    private val _proSetups = MutableStateFlow(loadProSetups())
    override val proSetups: StateFlow<List<ProSetup>> = _proSetups.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    override val settings: StateFlow<CameraSettings> = _settings.asStateFlow()

    // region Loading

    private fun loadCustomRecipes(): List<FilmSimulation> {
        val raw = prefs.getString(KEY_CUSTOM_RECIPES, null)
        if (raw == null) {
            val seeded = BuiltInFilmSimulations.INITIAL_CUSTOM_PRESETS
            persistRecipes(seeded)
            return seeded
        }
        return runCatching { JSONArray(raw).mapObjects(JsonMappers::simulationFromJson) }
            .getOrElse { BuiltInFilmSimulations.INITIAL_CUSTOM_PRESETS }
    }

    private fun loadProSetups(): List<ProSetup> {
        val raw = prefs.getString(KEY_PRO_SETUPS, null)
        if (raw == null) {
            val seeded = BuiltInProSetups.ALL
            persistSetups(seeded)
            return seeded
        }
        val stored = runCatching { JSONArray(raw).mapObjects(JsonMappers::proSetupFromJson) }
            .getOrElse { emptyList() }
        // Built-ins are always present (and always first), even if storage was tampered with.
        val missingBuiltIns = BuiltInProSetups.ALL.filter { b -> stored.none { it.id == b.id } }
        return missingBuiltIns + stored
    }

    private fun loadSettings(): CameraSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return CameraSettings()
        return runCatching { JsonMappers.settingsFromJson(JSONObject(raw)) }.getOrElse { CameraSettings() }
    }

    // endregion

    // region Persist

    private fun persistRecipes(list: List<FilmSimulation>) {
        prefs.edit { putString(KEY_CUSTOM_RECIPES, list.toJsonArray { it.toJson() }.toString()) }
    }

    private fun persistSetups(list: List<ProSetup>) {
        prefs.edit { putString(KEY_PRO_SETUPS, list.toJsonArray { it.toJson() }.toString()) }
    }

    private fun persistSettings(settings: CameraSettings) {
        prefs.edit { putString(KEY_SETTINGS, settings.toJson().toString()) }
    }

    // endregion

    // region RecipeRepository

    override fun saveCustomRecipe(sim: FilmSimulation) = synchronized(lock) {
        val normalized = sim.copy(
            isCustom = true,
            recipe = sim.recipe.copy(presetId = sim.id, filmId = sim.baseFilmId)
        )
        _customRecipes.update { list ->
            val index = list.indexOfFirst { it.id == normalized.id }
            if (index >= 0) list.toMutableList().apply { set(index, normalized) } else list + normalized
        }
        persistRecipes(_customRecipes.value)
    }

    override fun updateCustomRecipe(id: String, recipe: FilmRecipe) = synchronized(lock) {
        _customRecipes.update { list ->
            list.map { sim ->
                if (sim.id == id) sim.copy(recipe = recipe.copy(presetId = id, filmId = sim.baseFilmId)) else sim
            }
        }
        persistRecipes(_customRecipes.value)
    }

    override fun duplicateCustomRecipe(id: String): FilmSimulation? = synchronized(lock) {
        val source = _customRecipes.value.firstOrNull { it.id == id } ?: return null
        val existing = _customRecipes.value.map { it.label.lowercase() }.toSet()
        val baseLabel = "${source.label} Copy".take(MAX_LABEL)
        var label = baseLabel
        var n = 2
        while (label.lowercase() in existing) {
            val suffix = " $n"
            label = baseLabel.take(MAX_LABEL - suffix.length) + suffix
            n++
        }
        val newId = "custom-" + UUID.randomUUID().toString().take(8)
        val copy = source.copy(id = newId, label = label, recipe = source.recipe.copy(presetId = newId))
        _customRecipes.update { it + copy }
        persistRecipes(_customRecipes.value)
        copy
    }

    override fun deleteCustomRecipe(id: String) = synchronized(lock) {
        _customRecipes.update { list -> list.filterNot { it.id == id } }
        persistRecipes(_customRecipes.value)
    }

    override fun saveProSetup(setup: ProSetup) = synchronized(lock) {
        _proSetups.update { list ->
            val index = list.indexOfFirst { it.id == setup.id }
            when {
                index < 0 -> list + setup
                list[index].builtIn -> list // Built-ins are immutable.
                else -> list.toMutableList().apply { set(index, setup) }
            }
        }
        persistSetups(_proSetups.value)
    }

    override fun deleteProSetup(id: String) = synchronized(lock) {
        _proSetups.update { list -> list.filterNot { it.id == id && !it.builtIn } }
        persistSetups(_proSetups.value)
    }

    // endregion

    // region SettingsRepository

    override fun updateSettings(transform: (CameraSettings) -> CameraSettings) = synchronized(lock) {
        _settings.update(transform)
        persistSettings(_settings.value)
    }

    // endregion

    private companion object {
        const val PREFS_NAME = "famecam_film_store"
        const val KEY_CUSTOM_RECIPES = "custom_recipes_v1"
        const val KEY_PRO_SETUPS = "pro_setups_v1"
        const val KEY_SETTINGS = "camera_settings_v1"
        const val MAX_LABEL = 24
    }
}

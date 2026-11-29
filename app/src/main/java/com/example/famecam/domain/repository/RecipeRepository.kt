package com.example.famecam.domain.repository

import com.example.famecam.domain.model.FilmRecipe
import com.example.famecam.domain.model.FilmSimulation
import com.example.famecam.domain.model.ProSetup
import kotlinx.coroutines.flow.StateFlow

/** User custom film presets and saved pro tool setups. */
interface RecipeRepository {
    val customRecipes: StateFlow<List<FilmSimulation>>
    val proSetups: StateFlow<List<ProSetup>>

    /** Inserts or replaces (by id). */
    fun saveCustomRecipe(sim: FilmSimulation)

    fun updateCustomRecipe(id: String, recipe: FilmRecipe)

    /** Returns the new copy, or null when [id] is unknown. */
    fun duplicateCustomRecipe(id: String): FilmSimulation?

    fun deleteCustomRecipe(id: String)

    /** Inserts or replaces (by id). */
    fun saveProSetup(setup: ProSetup)

    /** Built-in setups cannot be deleted. */
    fun deleteProSetup(id: String)
}

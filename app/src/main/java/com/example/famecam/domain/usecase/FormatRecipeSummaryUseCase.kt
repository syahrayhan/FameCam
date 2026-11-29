package com.example.famecam.domain.usecase

import com.example.famecam.core.util.Formatters
import com.example.famecam.domain.model.FilmRecipe

/** Thin use-case wrapper over [Formatters.recipeSummary] / [Formatters.recipePills]. */
class FormatRecipeSummaryUseCase {
    operator fun invoke(recipe: FilmRecipe?, code: String? = null): String =
        Formatters.recipeSummary(recipe, code)

    fun pills(recipe: FilmRecipe, code: String? = null, label: String? = null): List<String> =
        Formatters.recipePills(recipe, code, label)
}

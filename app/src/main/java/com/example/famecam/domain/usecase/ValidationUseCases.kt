package com.example.famecam.domain.usecase

const val MAX_NAME_LENGTH: Int = 24
private val FILM_CODE_REGEX = Regex("^[A-Z]{2}$")

sealed interface NameValidationError {
    data object Blank : NameValidationError
    data class TooLong(val max: Int) : NameValidationError
    data object Duplicate : NameValidationError
}

sealed interface RecipeValidationError {
    data class Name(val error: NameValidationError) : RecipeValidationError
    data object InvalidCode : RecipeValidationError
}

/** Result of recipe validation; [errors] is empty when valid. */
data class RecipeValidationResult(val errors: List<RecipeValidationError>) {
    val isValid: Boolean get() = errors.isEmpty()
    val nameError: NameValidationError?
        get() = errors.filterIsInstance<RecipeValidationError.Name>().firstOrNull()?.error
    val codeError: Boolean get() = errors.any { it is RecipeValidationError.InvalidCode }
}

internal fun validateName(name: String, existingNames: Collection<String>): NameValidationError? {
    val trimmed = name.trim()
    return when {
        trimmed.isEmpty() -> NameValidationError.Blank
        trimmed.length > MAX_NAME_LENGTH -> NameValidationError.TooLong(MAX_NAME_LENGTH)
        existingNames.any { it.trim().equals(trimmed, ignoreCase = true) } -> NameValidationError.Duplicate
        else -> null
    }
}

/**
 * Validates a custom film recipe name (non-blank, ≤ 24 chars, unique case-insensitive among
 * [existingNames]) and a two-letter uppercase film code.
 * Callers editing an existing recipe should exclude its own current name from [existingNames].
 */
class ValidateRecipeUseCase {
    operator fun invoke(name: String, code: String, existingNames: Collection<String>): RecipeValidationResult {
        val errors = buildList {
            validateName(name, existingNames)?.let { add(RecipeValidationError.Name(it)) }
            if (!FILM_CODE_REGEX.matches(code.trim())) add(RecipeValidationError.InvalidCode)
        }
        return RecipeValidationResult(errors)
    }
}

/** Validates a pro setup name (non-blank, ≤ 24 chars, unique case-insensitive). */
class ValidateProSetupUseCase {
    operator fun invoke(name: String, existingNames: Collection<String>): NameValidationError? =
        validateName(name, existingNames)
}

fun NameValidationError.message(subject: String = "Name"): String = when (this) {
    NameValidationError.Blank -> "$subject can't be empty"
    is NameValidationError.TooLong -> "$subject must be $max characters or fewer"
    NameValidationError.Duplicate -> "$subject is already in use"
}

fun RecipeValidationError.message(): String = when (this) {
    is RecipeValidationError.Name -> error.message("Recipe name")
    RecipeValidationError.InvalidCode -> "Film code must be 2 uppercase letters"
}

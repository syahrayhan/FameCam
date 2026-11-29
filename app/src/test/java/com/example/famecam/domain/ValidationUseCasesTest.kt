package com.example.famecam.domain

import com.example.famecam.domain.usecase.MAX_NAME_LENGTH
import com.example.famecam.domain.usecase.NameValidationError
import com.example.famecam.domain.usecase.RecipeValidationError
import com.example.famecam.domain.usecase.ValidateProSetupUseCase
import com.example.famecam.domain.usecase.ValidateRecipeUseCase
import com.example.famecam.domain.usecase.message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidationUseCasesTest {

    private val validateRecipe = ValidateRecipeUseCase()
    private val validateProSetup = ValidateProSetupUseCase()
    private val existing = listOf("Classic Chrome", "Amber Film")

    // ---------------------------------------------------------------------------------------
    // ValidateRecipeUseCase
    // ---------------------------------------------------------------------------------------

    @Test
    fun `recipe - valid name and code passes`() {
        val result = validateRecipe("Sunset Fade", "SF", existing)
        assertTrue(result.isValid)
        assertTrue(result.errors.isEmpty())
        assertNull(result.nameError)
        assertFalse(result.codeError)
    }

    @Test
    fun `recipe - blank name is rejected`() {
        listOf("", " ", "     ", "\t\n").forEach { name ->
            val result = validateRecipe(name, "AB", existing)
            assertFalse("name='$name'", result.isValid)
            assertEquals(NameValidationError.Blank, result.nameError)
            assertFalse(result.codeError)
        }
    }

    @Test
    fun `recipe - name of exactly 24 chars is accepted`() {
        val name = "a".repeat(MAX_NAME_LENGTH)
        assertEquals(24, name.length)
        assertTrue(validateRecipe(name, "AB", existing).isValid)
    }

    @Test
    fun `recipe - name longer than 24 chars is rejected with max info`() {
        val result = validateRecipe("a".repeat(25), "AB", existing)
        assertFalse(result.isValid)
        assertEquals(NameValidationError.TooLong(24), result.nameError)
        assertEquals(
            RecipeValidationError.Name(NameValidationError.TooLong(MAX_NAME_LENGTH)),
            result.errors.single()
        )
    }

    @Test
    fun `recipe - surrounding whitespace is trimmed before length check`() {
        val padded = "  " + "a".repeat(24) + "  "
        assertTrue(validateRecipe(padded, "AB", existing).isValid)
    }

    @Test
    fun `recipe - duplicate name is rejected case-insensitively`() {
        listOf("Classic Chrome", "classic chrome", "CLASSIC CHROME", "  Classic Chrome  ", "aMbEr fIlM").forEach { name ->
            val result = validateRecipe(name, "AB", existing)
            assertFalse("name='$name'", result.isValid)
            assertEquals(NameValidationError.Duplicate, result.nameError)
        }
    }

    @Test
    fun `recipe - existing names with stray whitespace still count as duplicates`() {
        val result = validateRecipe("Amber Film", "AB", listOf("  Amber Film "))
        assertEquals(NameValidationError.Duplicate, result.nameError)
    }

    @Test
    fun `recipe - near-duplicate names are allowed`() {
        assertTrue(validateRecipe("Classic Chrome 2", "AB", existing).isValid)
        assertTrue(validateRecipe("Classic", "AB", existing).isValid)
    }

    @Test
    fun `recipe - empty existing list never reports duplicates`() {
        assertTrue(validateRecipe("Anything", "AB", emptyList()).isValid)
    }

    @Test
    fun `recipe - film code of one char is invalid`() {
        val result = validateRecipe("Good Name", "A", existing)
        assertFalse(result.isValid)
        assertTrue(result.codeError)
        assertNull(result.nameError)
        assertEquals(RecipeValidationError.InvalidCode, result.errors.single())
    }

    @Test
    fun `recipe - film code of three chars is invalid`() {
        val result = validateRecipe("Good Name", "ABC", existing)
        assertFalse(result.isValid)
        assertTrue(result.codeError)
    }

    @Test
    fun `recipe - empty film code is invalid`() {
        assertTrue(validateRecipe("Good Name", "", existing).codeError)
        assertTrue(validateRecipe("Good Name", "  ", existing).codeError)
    }

    @Test
    fun `recipe - film code with digits is invalid`() {
        listOf("A1", "1A", "12", "00").forEach { code ->
            assertTrue("code='$code'", validateRecipe("Good Name", code, existing).codeError)
        }
    }

    @Test
    fun `recipe - lowercase and symbol film codes are invalid`() {
        listOf("ab", "aB", "Ab", "A-", "A_", "A!", "#!", "A ", "A B", "É1", "ÀB").forEach { code ->
            val result = validateRecipe("Good Name", code, existing)
            // "A " is accepted because the code is trimmed; every other value must fail.
            if (code.trim().matches(Regex("^[A-Z]{2}$"))) {
                assertFalse("code='$code'", result.codeError)
            } else {
                assertTrue("code='$code'", result.codeError)
            }
        }
    }

    @Test
    fun `recipe - lowercase code is rejected unless caller uppercases it`() {
        assertTrue(validateRecipe("Good Name", "cc", existing).codeError)
        assertFalse(validateRecipe("Good Name", "cc".uppercase(), existing).codeError)
    }

    @Test
    fun `recipe - valid uppercase codes pass`() {
        listOf("AA", "ZZ", "CC", "MR", "XY").forEach { code ->
            assertFalse("code='$code'", validateRecipe("Good Name", code, existing).codeError)
        }
    }

    @Test
    fun `recipe - code is trimmed before validation`() {
        assertTrue(validateRecipe("Good Name", " AB ", existing).isValid)
    }

    @Test
    fun `recipe - name and code errors are reported together`() {
        val result = validateRecipe("", "1", existing)
        assertFalse(result.isValid)
        assertEquals(2, result.errors.size)
        assertEquals(NameValidationError.Blank, result.nameError)
        assertTrue(result.codeError)
    }

    @Test
    fun `recipe - blank name takes precedence over duplicate check`() {
        val result = validateRecipe("   ", "AB", listOf(""))
        assertEquals(NameValidationError.Blank, result.nameError)
    }

    @Test
    fun `recipe - too long takes precedence over duplicate check`() {
        val longName = "b".repeat(30)
        val result = validateRecipe(longName, "AB", listOf(longName))
        assertEquals(NameValidationError.TooLong(24), result.nameError)
    }

    @Test
    fun `recipe - error messages are user friendly`() {
        assertEquals("Recipe name can't be empty", RecipeValidationError.Name(NameValidationError.Blank).message())
        assertEquals(
            "Recipe name must be 24 characters or fewer",
            RecipeValidationError.Name(NameValidationError.TooLong(24)).message()
        )
        assertEquals("Recipe name is already in use", RecipeValidationError.Name(NameValidationError.Duplicate).message())
        assertEquals("Film code must be 2 uppercase letters", RecipeValidationError.InvalidCode.message())
    }

    // ---------------------------------------------------------------------------------------
    // ValidateProSetupUseCase
    // ---------------------------------------------------------------------------------------

    private val setups = listOf("Editorial Grid", "Studio Flat")

    @Test
    fun `pro setup - valid name passes`() {
        assertNull(validateProSetup("Street Kit", setups))
    }

    @Test
    fun `pro setup - blank name is rejected`() {
        listOf("", " ", "    ", "\t").forEach { name ->
            assertEquals("name='$name'", NameValidationError.Blank, validateProSetup(name, setups))
        }
    }

    @Test
    fun `pro setup - name longer than 24 chars is rejected`() {
        assertEquals(NameValidationError.TooLong(24), validateProSetup("x".repeat(25), setups))
    }

    @Test
    fun `pro setup - name of exactly 24 chars is accepted`() {
        assertNull(validateProSetup("x".repeat(24), setups))
    }

    @Test
    fun `pro setup - duplicate name is rejected case-insensitively`() {
        listOf("Editorial Grid", "editorial grid", "EDITORIAL GRID", "  studio flat ").forEach { name ->
            assertEquals("name='$name'", NameValidationError.Duplicate, validateProSetup(name, setups))
        }
    }

    @Test
    fun `pro setup - empty existing list never reports duplicates`() {
        assertNull(validateProSetup("Editorial Grid", emptyList()))
    }

    @Test
    fun `pro setup - error messages use the supplied subject`() {
        assertEquals("Setup name can't be empty", NameValidationError.Blank.message("Setup name"))
        assertEquals("Setup name must be 24 characters or fewer", NameValidationError.TooLong(24).message("Setup name"))
        assertEquals("Setup name is already in use", NameValidationError.Duplicate.message("Setup name"))
        // Default subject
        assertEquals("Name can't be empty", NameValidationError.Blank.message())
    }
}

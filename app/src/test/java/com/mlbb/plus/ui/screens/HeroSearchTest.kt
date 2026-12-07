package com.mlbb.plus.ui.screens

import com.mlbb.plus.ui.model.Hero
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroSearchTest {
    private val hero = Hero(
        id = 999,
        name = "Alice",
        title = "Queen of the Apocalypse",
        role = "Mage",
        secondaryRole = "Support"
    )

    @Test
    fun queryMatchesNameTitleAndBothRolesWithoutCaseSensitivity() {
        listOf("alice", "APOCALYPSE", "mage", "support").forEach { query ->
            assertTrue("expected '$query' to match", heroMatchesQuery(hero, query))
        }
        assertFalse(heroMatchesQuery(hero, "tank"))
    }

    @Test
    fun blankQueryKeepsEveryHero() {
        assertTrue(heroMatchesQuery(hero, "   "))
    }
}

package com.mlbb.plus.ui.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroLaneTest {
    @Test
    fun `multi-lane hero is eligible for secondary lane`() {
        val badang = Hero(
            id = 999,
            name = "Badang",
            lane = "EXP Lane",
            lanes = listOf("Roam", "EXP Lane")
        )

        assertTrue(badang.hasLane("Roam"))
        assertTrue(badang.hasLane("exp lane"))
        assertFalse(badang.hasLane("Mid Lane"))
    }

    @Test
    fun `legacy hero without lanes falls back to primary lane`() {
        val legacy = Hero(id = 1000, name = "Legacy", lane = "Roam")

        assertTrue(legacy.hasLane("Roam"))
        assertFalse(legacy.hasLane("EXP Lane"))
    }
}

package com.mlbb.plus.ui.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Recipe-tree shapes the Build Path tab renders out of `items/buildpath.json`:
 * quantities from repeated component names, nesting, branching, components the
 * catalogue lacks, and cycle safety. Fixture rows only — the shipped recipes are
 * exercised end-to-end against the bundle in `ItemBuildPathTest`.
 */
class ItemBuildTreeTest {

    private fun item(id: Int, name: String, buildPath: List<String> = emptyList()) =
        Item(id = id, name = name, buildPath = buildPath)

    private val items = listOf(
        item(1, "Dagger"),
        item(2, "Legion Sword", listOf("Dagger", "Dagger")),
        item(3, "Vampire Mallet"),
        item(4, "Magic Blade", listOf("Dagger", "Vampire Mallet")),
        item(6, "Malefic Roar", listOf("Legion Sword", "Pirate's Dagger")),
        item(7, "Self Loop", listOf("Self Loop")),
        item(8, "Mutual A", listOf("Mutual B")),
        item(9, "Mutual B", listOf("Mutual A"))
    )

    private val resolve: (String) -> Item? = { name ->
        items.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    @Test
    fun `a base item with no components renders no rows`() {
        val dagger = items.first { it.name == "Dagger" }
        assertTrue(ItemBuildTree.of(dagger, resolve).isEmpty())
    }

    @Test
    fun `repeated component names become one row carrying the quantity`() {
        val final = item(10, "Final", listOf("Legion Sword", "Legion Sword"))
        val rows = ItemBuildTree.of(final, resolve)

        assertEquals(1, rows.size)
        val legion = rows.single()
        assertEquals(2, legion.quantity)
        assertEquals(BuildTreeNode.State.RESOLVED, legion.state)
        assertEquals("Legion Sword", legion.name)
        // The component's own recipe nests under it instead of flattening — and
        // Legion Sword is itself built from two Daggers, so the child carries x2 too.
        assertEquals(1, legion.children.size)
        assertEquals("Dagger", legion.children.single().name)
        assertEquals(2, legion.children.single().quantity)
    }

    @Test
    fun `distinct components branch and a shared component stays under each parent`() {
        val final = item(11, "Final", listOf("Legion Sword", "Magic Blade"))
        val rows = ItemBuildTree.of(final, resolve)

        assertEquals(listOf("Legion Sword", "Magic Blade"), rows.map { it.name })
        // Dagger is a component of both parents: it appears under each, not deduplicated
        // into a shared graph node the renderer would have to special-case.
        assertEquals(listOf("Dagger"), rows[0].children.map { it.name })
        assertEquals(listOf("Dagger", "Vampire Mallet"), rows[1].children.map { it.name })
    }

    @Test
    fun `a component name the catalogue lacks stays an unlinked leaf`() {
        val rows = ItemBuildTree.of(items.first { it.name == "Malefic Roar" }, resolve)

        assertEquals(listOf("Legion Sword", "Pirate's Dagger"), rows.map { it.name })
        val missing = rows[1]
        assertEquals(BuildTreeNode.State.NAME_ONLY, missing.state)
        assertNull(missing.item)
        assertTrue(missing.children.isEmpty())
        assertFalse(missing.navigable)
        assertEquals(1, missing.quantity)
    }

    @Test
    fun `a self-referencing component stops as a cycle leaf instead of looping`() {
        val rows = ItemBuildTree.of(items.first { it.name == "Self Loop" }, resolve)

        val loop = rows.single()
        assertEquals(BuildTreeNode.State.CYCLE, loop.state)
        assertTrue(loop.navigable) // still shows its icon and opens on tap…
        assertTrue(loop.children.isEmpty()) // …but is never expanded again.
    }

    @Test
    fun `a component already on the path stops the branch`() {
        val rows = ItemBuildTree.of(items.first { it.name == "Mutual A" }, resolve)

        val b = rows.single()
        assertEquals(BuildTreeNode.State.RESOLVED, b.state)
        val aAgain = b.children.single()
        assertEquals("Mutual A", aAgain.name)
        assertEquals(BuildTreeNode.State.CYCLE, aAgain.state)
        assertTrue(aAgain.children.isEmpty())
    }

    @Test
    fun `a resolver that knows nothing renders every component by name alone`() {
        val final = item(12, "Final", listOf("Legion Sword", "Dagger"))
        val rows = ItemBuildTree.of(final) { null }

        assertEquals(2, rows.size)
        assertTrue(rows.all { it.state == BuildTreeNode.State.NAME_ONLY && it.item == null })
        assertEquals(listOf("Legion Sword", "Dagger"), rows.map { it.name })
    }

    @Test
    fun `blank component entries are skipped`() {
        val final = item(13, "Final", listOf("  ", "Dagger", ""))
        val rows = ItemBuildTree.of(final, resolve)
        assertEquals(listOf("Dagger"), rows.map { it.name })
    }
}

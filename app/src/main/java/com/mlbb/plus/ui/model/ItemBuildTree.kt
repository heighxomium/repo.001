package com.mlbb.plus.ui.model

import java.util.Locale

/**
 * One node of an item's recipe tree as the Build Path tab renders it: the component,
 * how many of it the parent needs, whether that count is verified, and its own
 * components one level down.
 *
 * [item] is the catalogue record when the component resolves. On legacy generations
 * a component name the catalogue does not carry renders from [name] alone as
 * [State.NAME_ONLY] — a leaf that navigates nowhere, because inventing a record would
 * be a fabricated recipe. On live-graph generations an unresolved [BuildComponent.id]
 * renders an explicit unknown-item leaf. [State.CYCLE] marks a resolved component that
 * already appears on this path (or sits at the depth cap); it still shows its icon but
 * is not expanded again, so a malformed self-reference cannot loop the renderer.
 */
data class BuildTreeNode(
    val item: Item?,
    val name: String,
    val quantity: Int,
    val children: List<BuildTreeNode>,
    val state: State,
    val quantityVerified: Boolean = true
) {
    enum class State {
        /** Resolved to a catalogue item; tappable, opens Item Detail. */
        RESOLVED,

        /** No active catalogue record for this component; a leaf with no navigation. */
        NAME_ONLY,

        /** Resolved but not expanded further (already on this path, or depth cap). */
        CYCLE
    }

    val navigable: Boolean get() = item != null

    /** True only when a badge may claim more than one copy: an unverified count never shows `xN`. */
    val showQuantityBadge: Boolean get() = quantity > 1 && quantityVerified
}

/**
 * Builds the component tree for one item out of `items/buildpath.json`.
 *
 * Live-graph rows carry [Item.buildComponents] keyed by **catalogue item id**, expanded
 * through [of] with `byId`. Older generations carry only repeated [Item.buildPath] names
 * ("Legion Sword", "Legion Sword" = 2x); those still expand by name with verified counts.
 * Branching (a component shared by several finals) stays a tree rather than being
 * collapsed into a graph; missing records stay leaves and cycles stop.
 */
object ItemBuildTree {

    /** Depth cap for pathological upstream data; real recipes nest at most three tiers. */
    const val MAX_DEPTH = 8

    /** Legacy entry point: name-only recipe rows (pre-`buildComponents` generations and fixtures). */
    fun of(item: Item, resolve: (String) -> Item?): List<BuildTreeNode> =
        of(item, byId = { null }, byName = resolve)

    /**
     * Components of [item] with quantities and verified-count flags. Prefers ID-based
     * [Item.buildComponents]; falls back to repeated [Item.buildPath] names when absent.
     */
    fun of(
        item: Item,
        byId: (Int) -> Item?,
        byName: (String) -> Item?
    ): List<BuildTreeNode> =
        if (item.buildComponents.isNotEmpty()) {
            expandById(item.buildComponents, byId, path = setOf(item.id), depth = 0)
        } else {
            expandByName(item.buildPath, byId, byName, path = setOf(item.id), depth = 0)
        }

    private fun expandById(
        components: List<BuildComponent>,
        byId: (Int) -> Item?,
        path: Set<Int>,
        depth: Int
    ): List<BuildTreeNode> {
        // Group duplicate ids defensively; an id already seen as unverified stays unverified.
        val grouped = LinkedHashMap<Int, BuildComponent>()
        for (raw in components) {
            if (raw.id <= 0) continue
            val quantity = raw.quantity.coerceAtLeast(1)
            val existing = grouped[raw.id]
            grouped[raw.id] = if (existing == null) {
                BuildComponent(raw.id, quantity, raw.quantityVerified)
            } else {
                BuildComponent(
                    raw.id,
                    existing.quantity + quantity,
                    existing.quantityVerified && raw.quantityVerified
                )
            }
        }
        return grouped.values.map { component ->
            val resolved = byId(component.id)
            when {
                resolved == null ->
                    BuildTreeNode(
                        item = null,
                        name = "Unknown item (#${component.id})",
                        quantity = component.quantity,
                        children = emptyList(),
                        state = BuildTreeNode.State.NAME_ONLY,
                        quantityVerified = component.quantityVerified
                    )

                component.id in path || depth >= MAX_DEPTH ->
                    BuildTreeNode(
                        item = resolved,
                        name = resolved.name,
                        quantity = component.quantity,
                        children = emptyList(),
                        state = BuildTreeNode.State.CYCLE,
                        quantityVerified = component.quantityVerified
                    )

                else ->
                    BuildTreeNode(
                        item = resolved,
                        name = resolved.name,
                        quantity = component.quantity,
                        children = childrenOf(resolved, byId, { null }, path + resolved.id, depth + 1),
                        state = BuildTreeNode.State.RESOLVED,
                        quantityVerified = component.quantityVerified
                    )
            }
        }
    }

    private fun childrenOf(
        item: Item,
        byId: (Int) -> Item?,
        byName: (String) -> Item?,
        path: Set<Int>,
        depth: Int
    ): List<BuildTreeNode> =
        if (item.buildComponents.isNotEmpty()) {
            expandById(item.buildComponents, byId, path, depth)
        } else {
            expandByName(item.buildPath, byId, byName, path, depth)
        }

    private fun expandByName(
        rawNames: List<String>,
        byId: (Int) -> Item?,
        byName: (String) -> Item?,
        path: Set<Int>,
        depth: Int
    ): List<BuildTreeNode> {
        val grouped = LinkedHashMap<String, Pair<String, Int>>()
        for (raw in rawNames) {
            val name = raw.trim()
            if (name.isEmpty()) continue
            val key = name.lowercase(Locale.ROOT)
            val existing = grouped[key]
            grouped[key] = if (existing == null) name to 1 else existing.first to existing.second + 1
        }
        return grouped.map { (_, entry) ->
            val (name, quantity) = entry
            val component = byName(name)
            when {
                component == null ->
                    BuildTreeNode(null, name, quantity, emptyList(), BuildTreeNode.State.NAME_ONLY)

                component.id in path || depth >= MAX_DEPTH ->
                    BuildTreeNode(component, component.name, quantity, emptyList(), BuildTreeNode.State.CYCLE)

                else ->
                    BuildTreeNode(
                        item = component,
                        name = component.name,
                        quantity = quantity,
                        children = childrenOf(component, byId, byName, path + component.id, depth + 1),
                        state = BuildTreeNode.State.RESOLVED
                    )
            }
        }
    }
}

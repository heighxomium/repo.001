package com.mlbb.plus.ui.model

/**
 * One node of an item's recipe tree as the Build Path tab renders it: the component,
 * how many of it the parent needs, and its own components one level down.
 *
 * [item] is the catalogue record when the component resolves; a component name the
 * catalogue does not carry (an upstream spelling with no row, e.g. "Pirate's Dagger")
 * renders from [name] alone as [State.NAME_ONLY] — a leaf that navigates nowhere,
 * because inventing a record would be a fabricated recipe. [State.CYCLE] marks a
 * resolved component that already appears on this path (or sits at the depth cap);
 * it still shows its icon but is not expanded again, so a malformed upstream
 * self-reference cannot loop the renderer.
 */
data class BuildTreeNode(
    val item: Item?,
    val name: String,
    val quantity: Int,
    val children: List<BuildTreeNode>,
    val state: State
) {
    enum class State {
        /** Resolved to a catalogue item; tappable, opens Item Detail. */
        RESOLVED,

        /** No catalogue record for this component name; a leaf with no navigation. */
        NAME_ONLY,

        /** Resolved but not expanded further (already on this path, or depth cap). */
        CYCLE
    }

    val navigable: Boolean get() = item != null
}

/**
 * Builds the component tree for one item out of `items/buildpath.json`.
 *
 * The source row carries components as a list of names where a repeated name means
 * quantity ("Legion Sword", "Legion Sword" = 2x Legion Sword); [BuildTreeNode.quantity]
 * preserves that. Expansion walks each component's own row through [componentsOf],
 * so tier-2 and tier-1 prerequisites nest, while branching (a component shared by
 * several finals) stays a tree rather than being collapsed into a graph. The recipe
 * data itself is never rewritten here: missing names stay missing, cycles stop.
 */
object ItemBuildTree {

    /** Depth cap for pathological upstream data; real recipes nest at most four tiers. */
    const val MAX_DEPTH = 8

    /** Components of [item] grouped by name, first-seen order, with quantities. */
    fun of(item: Item, resolve: (String) -> Item?): List<BuildTreeNode> =
        expand(item, resolve, path = setOf(item.id), depth = 0)

    private fun expand(
        item: Item,
        resolve: (String) -> Item?,
        path: Set<Int>,
        depth: Int
    ): List<BuildTreeNode> {
        val grouped = LinkedHashMap<String, Pair<String, Int>>()
        for (raw in item.buildPath) {
            val name = raw.trim()
            if (name.isEmpty()) continue
            val key = name.lowercase()
            val existing = grouped[key]
            grouped[key] = if (existing == null) name to 1 else existing.first to existing.second + 1
        }
        return grouped.map { (_, entry) ->
            val (name, quantity) = entry
            val component = resolve(name)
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
                        children = expand(component, resolve, path + component.id, depth + 1),
                        state = BuildTreeNode.State.RESOLVED
                    )
            }
        }
    }
}

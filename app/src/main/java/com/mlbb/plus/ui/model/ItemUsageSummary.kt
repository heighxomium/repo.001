package com.mlbb.plus.ui.model

/**
 * One hero's measured builds on a single lane that contain a given catalogue item.
 *
 * The Academy publishes up to three builds per hero per lane, so `buildsUsing(itemId)`
 * can hold several [HeroBuildUse] entries for the same `(lane, hero.id)`. Grouping them
 * here guarantees the Usage tab's `LazyRow` key `"<lane>:<hero.id>"` is unique by
 * construction (the pre-fix screen keyed each build by hero id and crashed Compose
 * with duplicate keys on 119 item/lane bands).
 */
data class HeroLaneBuildSummary(
    val hero: Hero,
    val builds: List<HeroAcademyBuild>
) {
    /** Pick-rate-weighted win rate across rated builds (simple mean when no pick rate is published). */
    val weightedWinRate: Float? get() = pickWeightedWinRate(builds)

    /** Highest pick rate among this hero's builds on the lane containing the item. */
    val topPickRate: Float get() = builds.maxOf { it.pickRate }
}

/** Mean win rate weighted by each build's pick rate; unrated builds (winRate <= 0) are excluded. */
fun pickWeightedWinRate(builds: List<HeroAcademyBuild>): Float? {
    val rated = builds.filter { it.winRate > 0f }
    if (rated.isEmpty()) return null
    val weightSum = rated.sumOf { it.pickRate.toDouble().coerceAtLeast(0.0) }
    if (weightSum <= 0.0) return rated.map { it.winRate.toDouble() }.average().toFloat()
    return (rated.sumOf { it.winRate.toDouble() * it.pickRate.toDouble().coerceAtLeast(0.0) } / weightSum).toFloat()
}

/** Lane label used for banding Usage rows; blank upstream lanes group under "Any lane". */
fun usageLaneLabel(rawLane: String): String = rawLane.trim().ifEmpty { "Any lane" }

/**
 * Group measured build uses by lane and then by hero id: one tile per hero per lane,
 * ordered by that hero's highest build pick rate (ties by hero id for determinism),
 * with lanes in alphabetical order ("Any lane" last).
 */
fun groupBuildUsesByLane(uses: List<HeroBuildUse>): Map<String, List<HeroLaneBuildSummary>> {
    return uses
        .groupBy { usageLaneLabel(it.build.lane) }
        .toSortedMap(compareBy<String> { it == "Any lane" }.thenBy { it })
        .mapValues { (_, laneUses) ->
            laneUses
                .groupBy { it.hero.id }
                .values
                .map { heroUses ->
                    HeroLaneBuildSummary(
                        hero = heroUses.first().hero,
                        builds = heroUses.map { it.build }.sortedByDescending { it.pickRate }
                    )
                }
                .sortedWith(compareByDescending<HeroLaneBuildSummary> { it.topPickRate }.thenBy { it.hero.id })
        }
}

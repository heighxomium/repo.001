package com.mlbb.plus.ui.model

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tolerant reader for the bundled JSON assets: one malformed entry is skipped, never the
 * whole list, and a missing key or JSON `null` falls back to the documented default.
 *
 * Split out of `Models.kt` on the 2026-12-06 quality sweep (the file had reached 1,366
 * lines). The data classes are in `Models.kt`; the repository assembles immutable snapshots,
 * while `GameData.kt` remains a compatibility facade for older callers.
 *
 * Every reader takes an optional [DatasetDiagnosticsCollector]. Toleration is unchanged — a
 * malformed record is still skipped and an optional enrichment key still falls back to its
 * documented default — but a skip now names the file, the record and the contract that failed,
 * so "the list is short" is a reported fact instead of a silent one. Callers that only want
 * records pass nothing and get [DatasetDiagnosticsCollector.DISCARD].
 */

// ---------- LOADER ----------

// Null receivers (missing key or JSON null) yield an empty list, never an exception.
private fun JSONArray?.toStringList(): List<String> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val v = array.get(i)
            if (v == JSONObject.NULL) null else v.toString()
        }.getOrNull()
    }
}

/** Object entries of an array; non-object entries are dropped rather than thrown. */
private fun JSONArray?.toObjects(): List<JSONObject> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i) }
}

private fun JSONArray?.toIntList(): List<Int> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            when (val v = array.get(i)) {
                is Number -> v.toInt()
                is String -> v.trim().toIntOrNull()
                else -> null
            }
        }.getOrNull()
    }
}

// Same null-safe contract as the helpers above: a missing or malformed entry is
// dropped, never thrown, so one bad record cannot take the whole catalogue down.
private fun JSONArray?.toCombos(): List<HeroCombo> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val combo = array.getJSONObject(i)
            val title = combo.optStr("title")
            if (title.isBlank()) null
            else HeroCombo(
                title = title,
                description = combo.optStr("description"),
                skillIds = combo.optJSONArray("skillIds").toIntList()
            )
        }.getOrNull()
    }
}

private fun JSONArray?.toTrendDays(): List<HeroTrendDay> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val day = array.getJSONObject(i)
            val date = day.optStr("date")
            if (date.isBlank()) null
            else HeroTrendDay(
                date = date,
                winRate = day.optDouble("winRate", 0.0).toFloat(),
                pickRate = day.optDouble("pickRate", 0.0).toFloat(),
                banRate = day.optDouble("banRate", 0.0).toFloat()
            )
        }.getOrNull()
    }
}

// JSON object keys are strings; the winRateDelta map is keyed by hero ID.
private fun JSONObject?.toFloatMap(): Map<Int, Float> {
    val obj = this ?: return emptyMap()
    val out = LinkedHashMap<Int, Float>(obj.length())
    for (key in obj.keys()) {
        val heroId = key.toIntOrNull() ?: continue
        val value = obj.optDouble(key, Double.NaN)
        if (value.isNaN()) continue
        out[heroId] = value.toFloat()
    }
    return out
}

// Academy per-hero keys. Same contract as the helpers above: a missing or malformed
// entry is dropped, never thrown.
private fun JSONArray?.toAcademyBuilds(): List<HeroAcademyBuild> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val build = array.getJSONObject(i)
            val lane = build.optStr("lane")
            if (lane.isBlank()) null
            else HeroAcademyBuild(
                lane = lane,
                itemIds = build.optJSONArray("itemIds").toIntList(),
                emblemId = build.optInt("emblemId", 0),
                emblemName = build.optStr("emblemName"),
                emblemAttributes = build.optJSONArray("emblemAttributes").toStringList(),
                talentIds = build.optJSONArray("talentIds").toIntList(),
                spellId = build.optInt("spellId", 0),
                spellName = build.optStr("spellName"),
                pickRate = build.optDouble("pickRate", 0.0).toFloat(),
                winRate = build.optDouble("winRate", 0.0).toFloat()
            )
        }.getOrNull()
    }
}

private fun JSONArray?.toDurationBuckets(): List<HeroDurationBucket> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val point = array.getJSONObject(i)
            val minutesFrom = point.optInt("minutesFrom", -1)
            if (minutesFrom < 0) null
            else HeroDurationBucket(
                minutesFrom = minutesFrom,
                // The open-ended last bucket omits minutesTo entirely.
                minutesTo = if (point.has("minutesTo") && !point.isNull("minutesTo")) point.optInt("minutesTo") else null,
                winRate = point.optDouble("winRate", 0.0).toFloat()
            )
        }.getOrNull()
    }
}

private fun JSONArray?.toBuildComponents(): List<BuildComponent> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        val entry = array.optJSONObject(i) ?: return@mapNotNull null
        val id = entry.optInt("id", 0)
        if (id <= 0) return@mapNotNull null
        BuildComponent(
            id = id,
            quantity = entry.optInt("quantity", 1).coerceAtLeast(1),
            quantityVerified = entry.optBoolean("quantityVerified", false)
        )
    }
}

// JSONObject.getString throws on numbers: items/stats.json `statsDetailed[].value` mixes
// 65 (number) and "35%" (string), which silently dropped 138 stat rows inside runCatching.
// Scalars coerce to text; objects/arrays fall back to the default.
private fun JSONObject.optStr(key: String, def: String = ""): String {
    if (!has(key) || isNull(key)) return def
    return when (val value = opt(key)) {
        is String -> value
        is Number, is Boolean -> value.toString()
        null -> def
        else -> def
    }
}

private fun JSONObject.optStrNonBlank(key: String, def: String): String =
    optStr(key, def).ifBlank { def }

internal object JsonLoader {

    /** Asset paths reported in diagnostics, so an issue names the file it came from. */
    private const val HEROES_CATALOG = "catalog/heroes.json"
    private const val ITEMS_CATALOG = "catalog/items.json"
    private const val PATCH_NOTES_FILE = "patches/latest.json"
    private const val HERO_RANKINGS = "heroes/ranking.json"
    private const val ACADEMY_REFERENCE = "academy/reference.json"
    private const val ACADEMY_EQUIPMENT = "academy/equipment.json"

    /**
     * Report a dropped table row and return null, so `mapNotNull` keeps its existing contract.
     */
    private fun skipRow(
        diagnostics: DatasetDiagnosticsCollector,
        source: String,
        id: Int,
        name: String
    ): Nothing? {
        diagnostics.recordSkippedRecord(source, id, name)
        return null
    }

    /**
     * The catalogs' `latest` flags, captured while [mergedRecords] parses the catalog the first
     * time. `GameData.load` used to re-parse each whole catalog JSON just for these booleans
     * (≈160 KB of heroes.json read twice per load).
     */
    @Volatile
    var heroesCatalogLatest: Boolean = false
        private set

    @Volatile
    var itemsCatalogLatest: Boolean = false
        private set

    /**
     * Overlay concern sidecars (ranking/lore/skills/…) onto the catalog records by id so the
     * parse loop below keeps reading one flat hero object per entry.
     */
    private fun mergedRecords(
        context: Context,
        catalogPath: String,
        sidecarPaths: List<String>,
        container: String,
        diagnostics: DatasetDiagnosticsCollector
    ): JSONArray {
        val catalog = JSONObject(DatasetStore.open(context, catalogPath).bufferedReader().use { it.readText() })
        when (catalogPath) {
            HEROES_CATALOG -> heroesCatalogLatest = catalog.optBoolean("latest", false)
            ITEMS_CATALOG -> itemsCatalogLatest = catalog.optBoolean("latest", false)
        }
        val merged = LinkedHashMap<Int, JSONObject>()
        val arr = catalog.getJSONArray(container)
        for (i in 0 until arr.length()) {
            val record = arr.getJSONObject(i)
            merged[record.optInt("id", -1)] = record
        }
        for (path in sidecarPaths) {
            val sidecar = JSONObject(DatasetStore.open(context, path).bufferedReader().use { it.readText() })
            // Schema v2 (docs/main/data.md "Provenance blocks"): row-level provenance moved into document-level
            // `*Meta` blocks. Copy the blocks' keys onto rows as defaults (a row's own key wins),
            // so the row-level reads below keep working unchanged; `{id}` templates in values
            // resolve to the row's hero id (matchupDataSourceUrl is written as a template).
            val metaDefaults = JSONObject()
            val metaNames = sidecar.keys().asSequence().filter { it.endsWith("Meta") }.toList()
            for (metaName in metaNames) {
                val block = sidecar.optJSONObject(metaName) ?: continue
                val blockKeys = block.keys()
                while (blockKeys.hasNext()) {
                    val key = blockKeys.next()
                    if (!metaDefaults.has(key)) metaDefaults.put(key, block.get(key))
                }
            }
            val records = sidecar.optJSONArray(container) ?: JSONArray()
            for (i in 0 until records.length()) {
                val record = records.getJSONObject(i)
                val target = merged[record.optInt("id", -1)]
                if (target == null) {
                    // Install-time validation enforces id parity, so a straggler here means a
                    // mixed read (stale override beside a newer bundle). Skip it — one missing
                    // overlay must not blank the whole list the way `error(...)` would.
                    android.util.Log.w("GameData", "$path: skipping unknown $container id ${record.optInt("id")}")
                    diagnostics.recordUnmatchedSidecarRow(path, container, record.optInt("id"))
                    continue
                }
                val keys = record.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key != "id") target.put(key, record.get(key))
                }
                if (metaDefaults.length() > 0) {
                    val rowId = target.optInt("id", -1)
                    val metaKeys = metaDefaults.keys()
                    while (metaKeys.hasNext()) {
                        val key = metaKeys.next()
                        if (target.has(key)) continue
                        val value = metaDefaults.get(key)
                        target.put(
                            key,
                            if (value is String && value.contains("{id}")) value.replace("{id}", rowId.toString()) else value
                        )
                    }
                }
            }
        }
        return JSONArray().also { out -> merged.values.forEach { out.put(it) } }
    }

    /** The generated Rone rankings block, keyed by hero ID, plus its provenance. */
    private data class RoneRankings(
        val rows: Map<Int, JSONObject> = emptyMap(),
        val generatedAt: String = ""
    )

    /** Provenance line shown for values that come from the generated Rone rankings block. */
    private const val RONE_RANKING_TIER_SOURCE =
        "Rone Arena API, all ranks / trailing 7 days (win rate + 0.25 x ban rate)"

    /**
     * Read `heroes/ranking.json` -> `rankings.heroes[]`. Returns an empty block when the file
     * has no rankings (a generation produced before scripts/build_hero_rankings.py ran) or when
     * it cannot be parsed: the tier snapshot parsed by [loadHeroes] then stays authoritative,
     * which is the documented fallback rather than a crash. Since schema v2 the producer folds
     * the block's rows into the snapshot's `heroes[]`, so a block with `generatedAt` but no
     * `heroes` array is the normal merged shape (rank fields already parsed from the rows).
     */
    private fun loadRoneRankings(context: Context, diagnostics: DatasetDiagnosticsCollector): RoneRankings {
        val root = runCatching {
            JSONObject(DatasetStore.open(context, HERO_RANKINGS).bufferedReader().use { it.readText() })
        }.onFailure { diagnostics.recordFileFailure(HERO_RANKINGS, it) }.getOrNull() ?: return RoneRankings()
        val rankings = root.optJSONObject("rankings") ?: return RoneRankings()
        val rows = rankings.optJSONArray("heroes")
            ?: return RoneRankings(generatedAt = rankings.optString("generatedAt"))
        val byId = HashMap<Int, JSONObject>(rows.length())
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val heroId = row.optInt("heroId", 0)
            if (heroId > 0) byId[heroId] = row
        }
        return RoneRankings(rows = byId, generatedAt = rankings.optString("generatedAt"))
    }

    /**
     * Overlay one measured rankings row onto a hero parsed from the tier snapshot.
     * Rates stay 0..1 fractions and the tier vocabulary is the same S+/S/A/B/C, so screens
     * need no changes; `isMeta` keeps the snapshot's documented rule (true exactly when S+).
     */
    private fun applyRoneRanking(hero: Hero, row: JSONObject, rankings: RoneRankings): Hero {
        // Typed at the boundary: the band drives `isMeta` (its documented rule is "exactly S+"),
        // while the normalised source label stays what the hero carries.
        val publishedTier = HeroTier.parse(row.optString("tier"))
        if (publishedTier.sourceLabel.isBlank()) return hero
        return hero.copy(
            tier = publishedTier.sourceLabel,
            winRate = row.optDouble("winRate", hero.winRate.toDouble()).toFloat(),
            pickRate = row.optDouble("pickRate", hero.pickRate.toDouble()).toFloat(),
            banRate = row.optDouble("banRate", hero.banRate.toDouble()).toFloat(),
            metaScore = row.optDouble("score", 0.0).toFloat(),
            adjustedScore = row.optDouble("adjustedScore", 0.0).toFloat(),
            compositeRank = row.optInt("compositeRank", 0),
            winRateRank = row.optInt("winRateRank", 0),
            lowSample = row.optBoolean("lowSample", false),
            isMeta = publishedTier.isMeta,
            tierUpdated = rankings.generatedAt.take(10).ifBlank { hero.tierUpdated },
            tierSource = RONE_RANKING_TIER_SOURCE,
            hasTrackedData = true
        )
    }

    private val heroSidecars: List<String> = DatasetStore.heroSidecarPaths
    private val itemSidecars: List<String> = DatasetStore.itemSidecarPaths

    fun loadHeroes(
        context: Context,
        diagnostics: DatasetDiagnosticsCollector = DatasetDiagnosticsCollector.DISCARD
    ): List<Hero> {
        return try {
            val arr = mergedRecords(context, HEROES_CATALOG, heroSidecars, "heroes", diagnostics)
            val out = mutableListOf<Hero>()
            for (i in 0 until arr.length()) {
                // Per-item catch: one bad hero does not drop the other 132.
                runCatching {
                    val o = arr.getJSONObject(i)
                    val id = o.optInt("id", 0)
                    val name = o.optStr("name")
                    val identityIssue = RequiredFields.identityIssue(HEROES_CATALOG, id, name)
                    if (identityIssue != null) {
                        diagnostics.record(identityIssue)
                        return@runCatching
                    }
                    val coreArr = if (o.has("coreBuild")) o.optJSONArray("coreBuild") ?: JSONArray() else JSONArray()
                    // heroes.json 2.2.23 stores coreBuild as item-ID numbers (not objects).
                    // Accept both formats so older exports remain backward-compatible.
                    val core = (0 until coreArr.length()).mapNotNull { j ->
                        runCatching {
                            when (val entry = coreArr.get(j)) {
                                is Number -> entry.toInt().takeIf { it > 0 }?.let { BuildItem(itemId = it, priority = j + 1) }
                                is JSONObject -> entry.optInt("itemId", 0).takeIf { it > 0 }?.let {
                                    BuildItem(itemId = it, name = entry.optStr("name"), priority = entry.optInt("priority", j + 1))
                                }
                                is String -> entry.trim().toIntOrNull()?.takeIf { it > 0 }?.let { BuildItem(itemId = it, priority = j + 1) }
                                else -> null
                            }
                        }.getOrNull()
                    }
                    val coreIds = if (o.has("coreItems")) o.optJSONArray("coreItems").toIntList() else emptyList()
                    val finalCore = if (core.isNotEmpty()) core else coreIds.mapIndexed { idx, id2 ->
                        BuildItem(itemId = id2, priority = idx + 1)
                    }.filter { it.itemId != 0 }
                    val skillsArr = o.optJSONArray("skills") ?: JSONArray()
                    val skills = (0 until skillsArr.length()).mapNotNull { j ->
                        runCatching {
                            val s = skillsArr.getJSONObject(j)
                            HeroSkill(
                                name = s.optStr("name"), type = s.optStr("type"), description = s.optStr("description"),
                                skillId = s.optInt("skillId", 0),
                                cdCost = s.optStr("cdCost"),
                                tags = if (s.has("tags")) s.optJSONArray("tags").toStringList() else emptyList()
                            )
                        }.getOrNull()
                    }
                    val emblemObj = o.optJSONObject("recommendedEmblem") ?: JSONObject()
                    val statsObj = o.optJSONObject("stats") ?: JSONObject()
                    val lane = o.optStrNonBlank("lane", "Gold Lane")
                    out.add(
                        Hero(
                            id = id, name = name, slug = o.optStr("slug"),
                            title = o.optStr("title"), role = o.optStr("role"),
                            secondaryRole = o.optStr("secondaryRole").takeIf { it.isNotBlank() },
                            lane = lane,
                            lanes = if (o.has("lanes")) o.optJSONArray("lanes").toStringList().filter { it.isNotBlank() }.ifEmpty { listOf(lane) } else listOf(lane),
                            tier = o.optStrNonBlank("tier", "A").uppercase().trim(),
                            difficulty = o.optInt("difficulty", 5),
                            specialty = if (o.has("specialty")) o.optJSONArray("specialty").toStringList() else emptyList(),
                            winRate = o.optDouble("winRate", 0.5).toFloat(),
                            pickRate = o.optDouble("pickRate", 0.03).toFloat(),
                            banRate = o.optDouble("banRate", 0.03).toFloat(),
                            patchTrend = o.optDouble("patchTrend", 0.0).toFloat(),
                            isOP = o.optBoolean("isOP", false), isMeta = o.optBoolean("isMeta", false),
                            releaseYear = o.optInt("releaseYear", 2016), image = o.optStrNonBlank("image", o.optStr("portrait")),
                            portrait = o.optStr("portrait"), description = o.optStr("description"), patchNotes = o.optStr("patchNotes"),
                            skills = skills,
                            recommendedSpells = if (o.has("recommendedSpells")) o.optJSONArray("recommendedSpells").toStringList() else emptyList(),
                            recommendedEmblem = EmblemInfo(
                                emblem = emblemObj.optStr("emblem"),
                                talents = if (emblemObj.has("talents")) emblemObj.optJSONArray("talents").toStringList() else emptyList()
                            ),
                            coreItems = finalCore,
                            counteredBy = if (o.has("counteredBy")) o.optJSONArray("counteredBy").toIntList() else emptyList(),
                            counters = if (o.has("counters")) o.optJSONArray("counters").toIntList() else emptyList(),
                            synergies = if (o.has("synergies")) o.optJSONArray("synergies").toIntList() else emptyList(),
                            countersReason = o.optStr("countersReason"),
                            // Parsed as IDs. Legacy name strings are dropped, since synergies covers that case.
                            bestPartners = if (o.has("bestPartners")) o.optJSONArray("bestPartners").toIntList() else if (o.has("synergies")) o.optJSONArray("synergies").toIntList() else emptyList(),
                            matchupDataSource = o.optStr("matchupDataSource"),
                            matchupDataUpdated = o.optStr("matchupDataUpdated"),
                            matchupDataWindow = o.optStr("matchupDataWindow"),
                            matchupDataRank = o.optStr("matchupDataRank"),
                            lore = o.optStr("lore"),
                            loreFirstParagraph = o.optStrNonBlank("loreFirstParagraph", o.optStr("lore")),
                            goodAgainst = if (o.has("goodAgainst")) o.optJSONArray("goodAgainst").toIntList() else if (o.has("counters")) o.optJSONArray("counters").toIntList() else emptyList(),
                            badAgainst = if (o.has("badAgainst")) o.optJSONArray("badAgainst").toIntList() else if (o.has("counteredBy")) o.optJSONArray("counteredBy").toIntList() else emptyList(),
                            goodWith = if (o.has("goodWith")) o.optJSONArray("goodWith").toIntList() else if (o.has("synergies")) o.optJSONArray("synergies").toIntList() else emptyList(),
                            tierUpdated = o.optStr("tierUpdated"), tierSource = o.optStr("tierSource"),
                            // Schema v2 ranking rows: scripts/build_hero_rankings.py folds the
                            // Rone `rankings` block's rows into the tier snapshot, so the rank
                            // fields ride on the row itself (0/false = no ranking coverage).
                            metaScore = o.optDouble("score", 0.0).toFloat(),
                            adjustedScore = o.optDouble("adjustedScore", 0.0).toFloat(),
                            compositeRank = o.optInt("compositeRank", 0),
                            winRateRank = o.optInt("winRateRank", 0),
                            lowSample = o.optBoolean("lowSample", false),
                            stats = HeroStats(
                                hp = statsObj.optInt("hp", 2500), hpGrowth = statsObj.optInt("hpGrowth", 150),
                                attack = statsObj.optInt("attack", 110), attackGrowth = statsObj.optInt("attackGrowth", 9),
                                defense = statsObj.optInt("defense", 18), magicDefense = statsObj.optInt("magicDefense", 15),
                                attackSpeed = statsObj.optDouble("attackSpeed", 0.82), movementSpeed = statsObj.optInt("movementSpeed", 260)
                            ),
                            tags = if (o.has("tags")) o.optJSONArray("tags").toStringList() else emptyList(),
                            patchVersion = o.optStrNonBlank("patchVersion", FALLBACK_PATCH_VERSION),
                            status = o.optStrNonBlank("status", "live"),
                            combos = o.optJSONArray("combos").toCombos(),
                            skillOrder = o.optJSONArray("skillOrder").toIntList(),
                            winRateDelta = o.optJSONObject("winRateDelta").toFloatMap(),
                            trendDays = o.optJSONArray("trendDays").toTrendDays(),
                            // heroes/academy.json keys; `academyLanes` is prefixed because the catalogue
                            // record already has `lanes` and sidecar keys overlay catalogue keys.
                            academyLanes = o.optJSONArray("academyLanes").toStringList().filter { it.isNotBlank() },
                            academyBuilds = o.optJSONArray("builds").toAcademyBuilds(),
                            durationWinRate = o.optJSONArray("durationWinRate").toDurationBuckets(),
                            durationTotalWinRate = if (o.has("durationTotalWinRate") && !o.isNull("durationTotalWinRate")) {
                                o.optDouble("durationTotalWinRate", Double.NaN).toFloat().takeIf { !it.isNaN() }
                            } else null,
                            durationLane = o.optStr("durationLane")
                        )
                    )
                }.onFailure { diagnostics.recordRecordFailure(HEROES_CATALOG, "index $i", it) }
            }
            // heroes/ranking.json also carries the generated Rone `rankings` block (produced by
            // scripts/build_hero_rankings.py). Overlay it by id: it is fresher than the bundled
            // tier snapshot and adds the composite score/rank the snapshot does not have. When it
            // is absent — a generation downloaded before that producer ran — the snapshot stands.
            val rankings = loadRoneRankings(context, diagnostics)
            when {
                rankings.rows.isNotEmpty() -> out.map { hero ->
                    rankings.rows[hero.id]?.let { row -> applyRoneRanking(hero, row, rankings) } ?: hero
                }
                // Schema v2: the rank fields ride on the rows themselves (parsed above), so only
                // the block-level provenance and the meta flag remain to apply.
                rankings.generatedAt.isNotBlank() -> out.map { hero ->
                    if (hero.compositeRank > 0) hero.copy(
                        tierUpdated = rankings.generatedAt.take(10).ifBlank { hero.tierUpdated },
                        tierSource = RONE_RANKING_TIER_SOURCE,
                        isMeta = hero.tierValue.isMeta,
                        hasTrackedData = true
                    ) else hero
                }
                else -> out
            }
        } catch (e: Exception) {
            // Never crash on bad bundled JSON, but do not fail silently either:
            // Settings reports "MISSING" with no reason otherwise. The broad catch
            // is deliberate (org.json throws JSONException; malformed data can also
            // surface as ClassCastException / IndexOutOfBounds) — flagged by detekt
            // SwallowedException / TooGenericExceptionCaught, 2026-11-27 lint scan.
            android.util.Log.e("GameData", "heroes.json parse failed", e)
            diagnostics.recordFileFailure(HEROES_CATALOG, e)
            emptyList()
        }
    }

    fun loadItems(
        context: Context,
        diagnostics: DatasetDiagnosticsCollector = DatasetDiagnosticsCollector.DISCARD
    ): List<Item> {
        return try {
            val arr = mergedRecords(context, ITEMS_CATALOG, itemSidecars, "items", diagnostics)
            val out = mutableListOf<Item>()
            for (i in 0 until arr.length()) {
                runCatching {
                    val o = arr.getJSONObject(i)
                    val id = o.optInt("id", 0)
                    val name = o.optStr("name")
                    val identityIssue = RequiredFields.identityIssue(ITEMS_CATALOG, id, name)
                    if (identityIssue != null) {
                        diagnostics.record(identityIssue)
                        return@runCatching
                    }
                    val passive = if (o.has("passive") && !o.isNull("passive")) o.getJSONObject("passive") else null
                    val active = if (o.has("active") && !o.isNull("active")) o.getJSONObject("active") else null
                    val sdArr = o.optJSONArray("statsDetailed") ?: JSONArray()
                    out.add(
                        Item(
                            id = id, name = name, slug = o.optStr("slug"),
                            category = o.optStr("category"), tier = o.optStrNonBlank("tier", "A").uppercase().trim(),
                            price = if (o.isNull("price")) 0 else o.optInt("price", 0), sellPrice = o.optInt("sellPrice", 0),
                            stats = if (o.has("stats")) o.optJSONArray("stats").toStringList() else emptyList(),
                            statsDetailed = (0 until sdArr.length()).mapNotNull { j ->
                                runCatching {
                                    val s = sdArr.getJSONObject(j)
                                                    ItemStat(s.optStr("stat"), s.optStr("value"))
                                }.getOrNull()
                            },
                            passiveName = passive?.optStr("name"), passiveDescription = passive?.optStr("description"),
                            activeName = active?.optStr("name"), activeDescription = active?.optStr("description"),
                            description = o.optStr("description"), lore = if (o.isNull("lore")) null else o.optStr("lore"),
                            buildPath = if (o.has("buildPath")) o.optJSONArray("buildPath").toStringList() else emptyList(),
                            buildPathIds = if (o.has("buildPathIds")) o.optJSONArray("buildPathIds").toIntList() else emptyList(),
                            buildsInto = if (o.has("buildsInto")) o.optJSONArray("buildsInto").toIntList() else emptyList(),
                            goodAgainstItemIds = if (o.has("goodAgainst")) o.optJSONArray("goodAgainst").toIntList() else if (o.has("counters")) o.optJSONArray("counters").toIntList() else emptyList(),
                            badAgainstItemIds = if (o.has("badAgainst")) o.optJSONArray("badAgainst").toIntList() else if (o.has("counteredBy")) o.optJSONArray("counteredBy").toIntList() else emptyList(),
                            goodAgainstHeroes = if (o.has("goodAgainstHeroes")) o.optJSONArray("goodAgainstHeroes").toIntList() else if (o.has("worksAgainstHeroes")) o.optJSONArray("worksAgainstHeroes").toIntList() else emptyList(),
                            badAgainstHeroes = if (o.has("badAgainstHeroes")) o.optJSONArray("badAgainstHeroes").toIntList() else emptyList(),
                            goodWithHeroes = if (o.has("goodWithHeroes")) o.optJSONArray("goodWithHeroes").toIntList() else if (o.has("synergiesHeroes")) o.optJSONArray("synergiesHeroes").toIntList() else emptyList(),
                            priceType = o.optStrNonBlank("priceType", "shop"), priceNote = o.optStr("priceNote"),
                            counteredBy = if (o.has("counteredBy")) o.optJSONArray("counteredBy").toIntList() else emptyList(),
                            counters = if (o.has("counters")) o.optJSONArray("counters").toIntList() else emptyList(),
                            synergiesHeroes = if (o.has("synergiesHeroes")) o.optJSONArray("synergiesHeroes").toIntList() else emptyList(),
                            worksAgainstHeroes = if (o.has("worksAgainstHeroes")) o.optJSONArray("worksAgainstHeroes").toIntList() else emptyList(),
                            recommendedFor = if (o.has("recommendedFor")) o.optJSONArray("recommendedFor").toStringList() else emptyList(),
                            tags = if (o.has("tags")) o.optJSONArray("tags").toStringList() else emptyList(),
                            image = o.optStr("image"), portrait = o.optStr("portrait"),
                            status = o.optStrNonBlank("status", "active").lowercase(),
                            buildComponents = o.optJSONArray("buildComponents").toBuildComponents(),
                            recipeTier = o.optInt("recipeTier", -1)
                        )
                    )
                }.onFailure { diagnostics.recordRecordFailure(ITEMS_CATALOG, "index $i", it) }
            }
            out
        } catch (e: Exception) {
            // Never crash on bad bundled JSON, but do not fail silently either:
            // Settings reports "MISSING" with no reason otherwise. The broad catch
            // is deliberate (org.json throws JSONException; malformed data can also
            // surface as ClassCastException / IndexOutOfBounds) — flagged by detekt
            // SwallowedException / TooGenericExceptionCaught, 2026-11-27 lint scan.
            android.util.Log.e("GameData", "items.json parse failed", e)
            diagnostics.recordFileFailure(ITEMS_CATALOG, e)
            emptyList()
        }
    }

    private fun parsePatchData(o: JSONObject): PatchData {
        val heroArr = o.optJSONArray("heroChanges") ?: JSONArray()
        val itemArr = o.optJSONArray("itemChanges") ?: JSONArray()
        return PatchData(
            version = o.optStr("version"), date = o.optStr("date"), server = o.optStr("server"),
            season = o.optStr("season"), title = o.optStr("title"), summary = o.optStr("summary"),
            highlights = if (o.has("highlights")) o.optJSONArray("highlights").toStringList() else emptyList(),
            heroChanges = (0 until heroArr.length()).mapNotNull { j ->
                runCatching {
                    val h = heroArr.getJSONObject(j)
                    PatchHeroChange(
                        heroId = h.optInt("heroId", 0), heroName = h.optStr("heroName"), type = h.optStr("type"), title = h.optStr("title"),
                        changes = if (h.has("changes")) h.optJSONArray("changes").toStringList() else emptyList(),
                        skillsAffected = if (h.has("skillsAffected")) h.optJSONArray("skillsAffected").toStringList() else emptyList(),
                        impact = h.optStr("impact"), tierChange = h.optStr("tierChange"), isMeta = h.optBoolean("isMeta", false)
                    )
                }.getOrNull()
            },
            itemChanges = (0 until itemArr.length()).mapNotNull { j ->
                runCatching {
                    val it = itemArr.getJSONObject(j)
                    PatchItemChange(itemId = it.optInt("itemId", 0), itemName = it.optStr("itemName"), type = it.optStr("type"),
                        changes = if (it.has("changes")) it.optJSONArray("changes").toStringList() else emptyList())
                }.getOrNull()
            },
            battlefieldChanges = if (o.has("battlefieldChanges")) o.optJSONArray("battlefieldChanges").toStringList() else emptyList(),
            systemChanges = if (o.has("systemChanges")) o.optJSONArray("systemChanges").toStringList() else emptyList(),
            metaNotes = o.optStr("metaNotes"), warning = o.optStr("warning"),
            source = o.optStr("source"), roamGuideLink = o.optStr("roamGuideLink"), previousPatch = o.optStr("previousPatch")
        )
    }

    /**
     * academy/reference.json -> spells, emblem talents and roles. Returns an empty
     * [AcademyReference] when the file is missing or malformed, so every consumer degrades to the
     * catalogue's own data instead of crashing (the file is bundled, so this is a corrupt-file path).
     */
    fun loadAcademyReference(
        context: Context,
        diagnostics: DatasetDiagnosticsCollector = DatasetDiagnosticsCollector.DISCARD
    ): AcademyReference {
        return readAcademyJson(context, ACADEMY_REFERENCE, diagnostics) { root ->
            AcademyReference(
                version = root.optStr("version"),
                updated = root.optStr("updated"),
                gameVersion = root.optStr("gameVersion"),
                attribution = root.optStr("attribution"),
                spells = root.optJSONArray("spells").toObjects().mapNotNull { s ->
                    val spell = AcademySpell(
                        id = s.optInt("id", 0),
                        name = s.optStr("name"),
                        shortDescription = s.optStr("shortDescription"),
                        description = s.optStr("description")
                    )
                    if (spell.id > 0 && spell.name.isNotBlank()) spell
                    else skipRow(diagnostics, ACADEMY_REFERENCE, spell.id, spell.name)
                },
                talents = root.optJSONArray("talents").toObjects().mapNotNull { t ->
                    val talent = AcademyTalent(
                        id = t.optInt("id", 0),
                        name = t.optStr("name"),
                        description = t.optStr("description"),
                        tier = t.optInt("tier", 0)
                    )
                    if (talent.id > 0 && talent.name.isNotBlank()) talent
                    else skipRow(diagnostics, ACADEMY_REFERENCE, talent.id, talent.name)
                },
                roles = root.optJSONArray("roles").toObjects().mapNotNull { r ->
                    val role = AcademyRole(
                        id = r.optInt("id", 0),
                        name = r.optStr("name"),
                        attributes = r.optJSONArray("attributes").toStringList()
                    )
                    if (role.id > 0 && role.name.isNotBlank()) role
                    else skipRow(diagnostics, ACADEMY_REFERENCE, role.id, role.name)
                }
            )
        } ?: AcademyReference()
    }

    /** academy/equipment.json -> the published equipment table (ids are the API's numbering). */
    fun loadAcademyEquipment(
        context: Context,
        diagnostics: DatasetDiagnosticsCollector = DatasetDiagnosticsCollector.DISCARD
    ): AcademyCatalogue {
        return readAcademyJson(context, ACADEMY_EQUIPMENT, diagnostics) { root ->
            AcademyCatalogue(
                version = root.optStr("version"),
                updated = root.optStr("updated"),
                attribution = root.optStr("attribution"),
                equipment = root.optJSONArray("equipment").toObjects().mapNotNull { e ->
                    val entry = AcademyEquipment(
                        id = e.optInt("id", 0),
                        name = e.optStr("name"),
                        type = e.optStr("type"),
                        typeName = e.optStr("typeName"),
                        stats = e.optJSONArray("stats").toStringList(),
                        passives = e.optJSONArray("passives").toStringList(),
                        buildsFromId = e.optInt("buildsFromId", 0),
                        buildsFromIds = e.optJSONArray("buildsFromIds").toIntList(),
                        buildsIntoIds = e.optJSONArray("buildsIntoIds").toIntList(),
                        catalogId = e.optInt("catalogId", 0)
                    )
                    // An equipment row is keyed by id alone: a blank published name is allowed
                    // (it simply never name-joins), a non-positive id is not a row at all.
                    if (entry.id > 0) entry else skipRow(diagnostics, ACADEMY_EQUIPMENT, entry.id, entry.name)
                }
            )
        } ?: AcademyCatalogue()
    }

    /** Parse one Academy file, logging and returning null on any failure (never crash on bundled JSON). */
    private fun <T> readAcademyJson(
        context: Context,
        path: String,
        diagnostics: DatasetDiagnosticsCollector,
        parse: (JSONObject) -> T
    ): T? {
        return runCatching {
            parse(JSONObject(DatasetStore.open(context, path).bufferedReader().use { it.readText() }))
        }.onFailure {
            android.util.Log.e("GameData", "$path parse failed", it)
            diagnostics.recordFileFailure(path, it)
        }.getOrNull()
    }

    fun loadPatchNotes(
        context: Context,
        diagnostics: DatasetDiagnosticsCollector = DatasetDiagnosticsCollector.DISCARD
    ): PatchNotesFile {
        return try {
            val text = DatasetStore.open(context, PATCH_NOTES_FILE).bufferedReader().use { it.readText() }
            val root = JSONObject(text)
            // Flat layout (the shipped patch_notes.json): the root IS the Original Server block.
            // Falling back to the root keeps every hero change, item change, highlight and note.
            val orig = root.optJSONObject("originalServer")?.let { parsePatchData(it) } ?: parsePatchData(root)
            val adv = root.optJSONObject("advancedServer")?.let { parsePatchData(it) } ?: PatchData()
            val nov01 = root.optJSONObject("nov01") ?: JSONObject()
            val nov01Orig = nov01.optJSONObject("originalServer") ?: JSONObject()
            val nov01Adv = nov01.optJSONObject("advancedServer")?.let { parsePatchData(it) } ?: PatchData()
            val fileNotes = PatchNotesFile(
                version = root.optStr("version"), latest = root.optBoolean("latest", false),
                updated = root.optStr("updated").ifBlank { root.optStr("date") },
                originalServer = orig, advancedServer = adv,
                nov01OriginalEvent = if (nov01Orig.has("details")) nov01Orig.optJSONArray("details").toStringList() else emptyList(),
                nov01Advanced = nov01Adv, nov01LivePatch = nov01Orig.optStr("livePatchOnNov01")
            )
            // The catalogue manifest is the authoritative patch manifest for hero changes.
            // Merge its compact {hero,id,type,detail} entries into the richer legacy patch model.
            val heroRoot = runCatching {
                JSONObject(DatasetStore.open(context, HEROES_CATALOG).bufferedReader().use { it.readText() })
            }.onFailure { diagnostics.recordFileFailure(HEROES_CATALOG, it) }.getOrNull() ?: return fileNotes
            val manifestChanges = heroRoot.optJSONArray("patchChanges") ?: JSONArray()
            val manifestHeroes = (0 until manifestChanges.length()).mapNotNull { index ->
                runCatching {
                    val item = manifestChanges.getJSONObject(index)
                    val id = item.optInt("id", 0)
                    if (id <= 0) return@runCatching null
                    val detail = item.optStr("detail")
                    PatchHeroChange(
                        heroId = id,
                        heroName = item.optStr("hero"),
                        type = item.optStr("type"),
                        title = item.optStr("type").ifBlank { "Patch update" },
                        changes = listOfNotNull(detail.takeIf { it.isNotBlank() })
                    )
                }.getOrNull()
            }
            val mergedHeroes = (fileNotes.originalServer.heroChanges + manifestHeroes)
                .associateBy { it.heroId }.values.toList().sortedBy { it.heroId }
            val manifestVersion = heroRoot.optStr("version").removeSuffix("-fixed")
            // heroes.json carries both `patchDate` (when the patch went live, 2026-11-11)
            // and `updated` (when this data snapshot was refreshed, 2026-11-23). The patch
            // card title reads "{title} • {server} • {date}", so it must show the patch
            // date; using `updated` implied the patch landed on the refresh date.
            val manifestDate = heroRoot.optStr("patchDate").ifBlank { heroRoot.optStr("updated") }
            val patchBlock = fileNotes.originalServer.copy(
                version = manifestVersion.ifBlank { fileNotes.originalServer.version },
                date = manifestDate.ifBlank { fileNotes.originalServer.date },
                season = heroRoot.optStr("season").ifBlank { fileNotes.originalServer.season },
                title = heroRoot.optStr("patchName").ifBlank { fileNotes.originalServer.title },
                heroChanges = mergedHeroes,
                equipmentChanges = (heroRoot.optJSONArray("equipmentPatchChanges") ?: JSONArray()).toStringList(),
                source = heroRoot.optStr("source").ifBlank { fileNotes.originalServer.source }
            )
            fileNotes.copy(version = patchBlock.version.ifBlank { fileNotes.version }, originalServer = patchBlock)
        } catch (e: Exception) {
            // Never crash on bad bundled JSON, but do not fail silently either:
            // Settings reports "MISSING" with no reason otherwise. The broad catch
            // is deliberate (org.json throws JSONException; malformed data can also
            // surface as ClassCastException / IndexOutOfBounds) — flagged by detekt
            // SwallowedException / TooGenericExceptionCaught, 2026-11-27 lint scan.
            android.util.Log.e("GameData", "patch_notes.json parse failed", e)
            diagnostics.recordFileFailure(PATCH_NOTES_FILE, e)
            PatchNotesFile()
        }
    }
}


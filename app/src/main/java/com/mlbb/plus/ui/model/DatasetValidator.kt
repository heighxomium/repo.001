package com.mlbb.plus.ui.model

import com.mlbb.plus.ui.model.DatasetStore.datasetUpdated
import com.mlbb.plus.ui.model.DatasetStore.toLocalDateOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private val POSSESSIVE_REGEX = Regex("([a-z])['’]s\\b")

internal fun normalizeEntityName(value: String): String =
    value.trim().lowercase(Locale.ROOT)
        .replace(POSSESSIVE_REGEX) { match -> match.groupValues[1] }
        .filter(Char::isLetterOrDigit)

/** Per-file structural validation: version metadata + update date on every file, plus group rules. */
internal fun validateDataset(group: DatasetFile, roots: Map<String, JSONObject>) {
    roots.forEach { (path, root) ->
        val version = root.optString("version").ifBlank {
            root.optJSONObject("meta")?.optString("version").orEmpty()
        }
        require(version.isNotBlank() || root.optString("patch").isNotBlank()) {
            "$path has no version metadata."
        }
        require(datasetUpdated(root).toLocalDateOrNull() != null) { "$path has no valid update date." }
    }
    when (group.fileName) {
        "heroes.json" -> {
            val catalog = requireObjects(requireNotNull(roots["catalog/heroes.json"]), "heroes", minimum = 100)
            val catalogIds = uniqueIds(catalog, "id", "catalog/heroes.json")
            group.paths.drop(1).forEach { path ->
                val records = requireObjects(requireNotNull(roots[path]), "heroes", minimum = 1)
                require(idSet(records, path) == catalogIds) {
                    "$path hero IDs do not match catalog/heroes.json."
                }
            }
            val ranking = requireNotNull(roots["heroes/ranking.json"])
            val rone = ranking.optJSONObject("rankings") ?: error("heroes/ranking.json is missing 'rankings'.")
            // Legacy v1 has a nested heroes array; v2 stores ranks on snapshot rows.
            // If the key is present it must still be a well-formed legacy array.
            if (rone.has("heroes")) requireObjects(rone, "heroes", minimum = 100)
        }

        "items.json" -> {
            val catalog = requireObjects(requireNotNull(roots["catalog/items.json"]), "items", minimum = 50)
            val catalogIds = uniqueIds(catalog, "id", "catalog/items.json")
            group.paths.drop(1).forEach { path ->
                val records = requireObjects(requireNotNull(roots[path]), "items", minimum = 1)
                require(idSet(records, path) == catalogIds) {
                    "$path item IDs do not match catalog/items.json."
                }
            }
        }

        "academy.json" -> {
            // Reference tables must be present and id-unique; a generation that lost one of
            // them would leave the Heroes/Items screens silently missing Academy data.
            val reference = requireNotNull(roots["academy/reference.json"])
            require(reference.optString("gameVersion").isNotBlank()) { "academy/reference.json has no gameVersion." }
            listOf("spells", "talents", "roles").forEach { key ->
                val rows = requireObjects(reference, key, minimum = 1)
                uniqueIds(rows, "id", "academy/reference.json $key")
            }
            val equipment = requireObjects(requireNotNull(roots["academy/equipment.json"]), "equipment", minimum = 1)
            uniqueIds(equipment, "id", "academy/equipment.json")
        }

        "patch_notes.json" -> {
            require(requireNotNull(roots["patches/latest.json"]).has("version")) {
                "patches/latest.json has no version."
            }
        }

        else -> {
            // Guide group: <role>_guide.json -> guides/<role>/{meta.json, <type>/{profile,steps}.json}
            val role = group.fileName.removeSuffix("_guide.json")
            val metaRoot = requireNotNull(roots["guides/$role/meta.json"])
            require(metaRoot.optJSONObject("meta") != null) { "guides/$role/meta.json has no guide metadata." }
            val types = metaRoot.optJSONArray("types")
                ?: error("guides/$role/meta.json is missing the 'types' index.")
            require(types.length() >= 3) { "guides/$role declares only ${types.length()} guide types." }
            require(group.paths.size == 1 + 2 * types.length()) {
                "guides/$role type index and bundled type files disagree."
            }
            for (index in 0 until types.length()) {
                val typeId = types.optString(index)
                require(typeId.isNotBlank()) { "guides/$role types[$index] has no id." }
                val profile = requireNotNull(roots["guides/$role/$typeId/profile.json"])
                require(profile.optString("id") == typeId) {
                    "guides/$role/$typeId/profile.json has id '${profile.optString("id")}'."
                }
                requireObjects(profile, "heroes", minimum = 1)
                val stepsRoot = requireNotNull(roots["guides/$role/$typeId/steps.json"])
                requireObjects(stepsRoot, "steps", minimum = 3)
            }
        }
    }
}

internal fun validateCrossReferences(datasets: Map<String, JSONObject>) {
    val heroesRoot = requireNotNull(datasets["catalog/heroes.json"])
    val itemsRoot = requireNotNull(datasets["catalog/items.json"])
    val patchesRoot = requireNotNull(datasets["patches/latest.json"])
    val catalogHeroes = requireObjects(heroesRoot, "heroes", minimum = 100)
    val catalogItems = requireObjects(itemsRoot, "items", minimum = 50)
    val heroIds = uniqueIds(catalogHeroes, "id", "catalog/heroes.json")
    val itemIds = uniqueIds(catalogItems, "id", "catalog/items.json")
    val heroNames = catalogHeroes.map { normalizeEntityName(it.optString("name")) }.toSet()
    val itemNames = catalogItems.map { normalizeEntityName(it.optString("name")) }.toSet()

    // Overlay sidecar fields onto the catalog records so cross-field checks see the merged view.
    val heroesById = LinkedHashMap<Int, JSONObject>().apply { catalogHeroes.forEach { put(it.optInt("id"), it) } }
    val itemsById = LinkedHashMap<Int, JSONObject>().apply { catalogItems.forEach { put(it.optInt("id"), it) } }
    DatasetStore.heroSidecarPaths.forEach { path ->
        overlaySidecar(requireNotNull(datasets[path]), "heroes", heroIds, heroesById, path)
    }
    DatasetStore.itemSidecarPaths.forEach { path ->
        overlaySidecar(requireNotNull(datasets[path]), "items", itemIds, itemsById, path)
    }

    heroesById.values.forEach { hero ->
        listOf("coreItems", "coreBuild").forEach { key ->
            requireIdReferences(hero, key, itemIds, "Hero ${hero.optString("name")} -> item")
        }
        // Canonical spellings plus the legacy ones: a downloaded generation may predate
        // the collapse to one spelling per relation, and an absent key is skipped, so
        // validating both costs nothing and still catches a bad id in either.
        listOf("counters", "counteredBy", "synergies", "bestPartners", "goodAgainst", "badAgainst", "goodWith")
            .forEach { key -> requireIdReferences(hero, key, heroIds, "Hero ${hero.optString("name")} -> hero") }
    }
    itemsById.values.forEach { item ->
        listOf("buildPathIds", "buildsInto").forEach { key ->
            requireIdReferences(item, key, itemIds, "Item ${item.optString("name")} -> item")
        }
        item.optJSONArray("buildComponents")?.let { components ->
            for (index in 0 until components.length()) {
                val component = components.optJSONObject(index)
                    ?: error("Item ${item.optString("name")} has a malformed buildComponents entry.")
                val componentId = component.optInt("id", -1)
                require(componentId in itemIds) {
                    "Item ${item.optString("name")} -> unknown component item $componentId"
                }
                require(component.optInt("quantity", 0) >= 1) {
                    "Item ${item.optString("name")} has a non-positive component quantity."
                }
                val verified = component.optBoolean("quantityVerified", false)
                require(component.optInt("quantity", 1) == 1 || verified) {
                    "Item ${item.optString("name")} claims an unverified component quantity > 1."
                }
            }
        }
    }

    // Rone ranking snapshot nested under heroes/ranking.json.rankings.
    val rankingRoot = requireNotNull(datasets["heroes/ranking.json"])
    val rone = rankingRoot.optJSONObject("rankings") ?: error("heroes/ranking.json is missing 'rankings'.")
    // Pre-merge generations (schema v1) carry their own `rankings.heroes[]` rows keyed by
    // heroId; schema v2 folds them into the snapshot rows, which then carry the merged rank
    // fields. Validate whichever shape is installed.
    val snapshotRows = requireObjects(rankingRoot, "heroes", minimum = 100)
    if (rone.has("heroes")) {
        val roneHeroes = requireObjects(rone, "heroes", minimum = 100)
        val rankingIds = uniqueIds(roneHeroes, "heroId", "heroes/ranking.json rankings")
        require(heroIds.containsAll(rankingIds)) { "heroes/ranking.json rankings reference an unknown hero id." }
    } else {
        val ranked = snapshotRows.count { it.optInt("compositeRank", 0) > 0 }
        require(ranked >= 100) {
            "heroes/ranking.json: the rankings block has no rows and only $ranked snapshot rows carry merged rank fields."
        }
    }
    val snapshotIds = idSet(snapshotRows, "heroes/ranking.json snapshot")
    require(heroIds.containsAll(snapshotIds)) { "heroes/ranking.json tier snapshot references an unknown hero id." }

    val heroesPatch = heroesRoot.optString("version").substringBefore('-')
    val itemsPatch = itemsRoot.optString("version").substringBefore('-')
    val notesPatch = patchesRoot.optString("version").substringBefore('-')
    require(heroesPatch.isNotBlank() && itemsPatch.isNotBlank() && notesPatch.isNotBlank()) {
        "catalog/heroes.json, catalog/items.json, or patches/latest.json has no comparable patch version."
    }
    require(heroesPatch == itemsPatch && itemsPatch == notesPatch) {
        "catalog/heroes.json, catalog/items.json, and patches/latest.json target different patches."
    }

    val patchHeroes = patchesRoot.optJSONArray("heroChanges") ?: JSONArray()
    requireIdReferences(patchHeroes, "heroId", heroIds, "patches/latest.json -> hero")
    val patchItems = patchesRoot.optJSONArray("itemChanges") ?: JSONArray()
    requireIdReferences(patchItems, "itemId", itemIds, "patches/latest.json -> item")
    val manifestChanges = heroesRoot.optJSONArray("patchChanges") ?: JSONArray()
    requireIdReferences(manifestChanges, "id", heroIds, "catalog/heroes.json patchChanges -> hero")

    listOf("roam_guide.json", "jungle_guide.json", "mid_guide.json", "gold_guide.json", "exp_guide.json")
        .forEach { fileName ->
            val role = fileName.removeSuffix("_guide.json")
            val metaRoot = requireNotNull(datasets["guides/$role/meta.json"])
            val types = metaRoot.optJSONArray("types")
                ?: error("guides/$role/meta.json is missing the 'types' index.")
            for (index in 0 until types.length()) {
                val typeId = types.optString(index)
                val profile = requireNotNull(datasets["guides/$role/$typeId/profile.json"])
                require(profile.optString("id").isNotBlank()) { "$fileName contains a type with no id." }
                val stepsRoot = requireNotNull(datasets["guides/$role/$typeId/steps.json"])
                require(stepsRoot.optJSONArray("steps")?.length()?.let { it >= 3 } == true) {
                    "$fileName type $typeId has too few guide steps."
                }
                val picks = profile.optJSONArray("heroes") ?: JSONArray()
                require(picks.length() > 0) { "$fileName type $typeId has no hero picks." }
                for (pickIndex in 0 until picks.length()) {
                    val name = normalizeEntityName(picks.optJSONObject(pickIndex)?.optString("name").orEmpty())
                    require(name.isNotBlank() && name in heroNames) {
                        "$fileName references an unknown hero '$name'."
                    }
                }
                val coreItems = profile.optJSONArray("core_items") ?: JSONArray()
                for (itemIndex in 0 until coreItems.length()) {
                    val name = normalizeEntityName(coreItems.optString(itemIndex))
                    require(name.isNotBlank() && name in itemNames) {
                        "$fileName references an unknown item '$name'."
                    }
                }
            }
        }
}

/** Merge a sidecar's record array into the id-keyed catalog view; IDs must already be known. */
private fun overlaySidecar(
    root: JSONObject,
    container: String,
    validIds: Set<Int>,
    target: MutableMap<Int, JSONObject>,
    path: String
) {
    val records = requireObjects(root, container, minimum = 1)
    records.forEach { record ->
        val id = record.optInt("id", -1)
        require(id in validIds) { "$path references unknown $container id $id." }
        val merged = requireNotNull(target[id])
        val keys = record.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key != "id") merged.put(key, record.get(key))
        }
    }
}

private fun requireObjects(root: JSONObject, key: String, minimum: Int): List<JSONObject> {
    val array = root.optJSONArray(key) ?: error("Dataset is missing '$key'.")
    require(array.length() >= minimum) { "Dataset '$key' is unexpectedly small (${array.length()} entries)." }
    return (0 until array.length()).map { index ->
        array.optJSONObject(index) ?: error("Dataset '$key' contains a malformed entry at $index.")
    }
}

private fun uniqueIds(entries: List<JSONObject>, key: String, fileName: String): Set<Int> {
    val ids = entries.map { entry ->
        entry.optInt(key, -1).also { id ->
            val hasRequiredName = key == "heroId" || entry.optString("name").isNotBlank()
            require(id > 0 && hasRequiredName) { "$fileName has a missing or invalid $key." }
        }
    }
    require(ids.distinct().size == ids.size) { "$fileName contains duplicate $key values." }
    return ids.toSet()
}

private fun idSet(entries: List<JSONObject>, label: String): Set<Int> {
    val ids = entries.map { entry -> entry.optInt("id", -1) }
    require(ids.all { it > 0 }) { "$label has a missing or invalid id." }
    require(ids.distinct().size == ids.size) { "$label contains duplicate id values." }
    return ids.toSet()
}

private fun requireIdReferences(owner: JSONObject, key: String, validIds: Set<Int>, label: String) {
    if (!owner.has(key)) return
    val values = owner.optJSONArray(key) ?: error("$label has malformed '$key'.")
    for (index in 0 until values.length()) {
        val id = values.optInt(index, -1)
        require(id in validIds) { "$label has unresolved id $id in '$key'." }
    }
}

private fun requireIdReferences(values: JSONArray, key: String, validIds: Set<Int>, label: String) {
    for (index in 0 until values.length()) {
        val id = values.optJSONObject(index)?.optInt(key, -1) ?: -1
        require(id in validIds) { "$label has unresolved id $id." }
    }
}

package com.mlbb.plus.ui.model

import android.content.Context
import com.mlbb.plus.Diag
import org.json.JSONArray
import org.json.JSONObject

private const val PATCH_NOTES_FILE = "patches/latest.json"
private const val ACADEMY_REFERENCE = "academy/reference.json"
private const val ACADEMY_EQUIPMENT = "academy/equipment.json"

internal fun parsePatchData(o: JSONObject): PatchData {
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
                    skillIds = h.optJSONArray("skillIds")?.let { arr ->
                        (0 until arr.length()).mapNotNull { idx -> arr.optInt(idx, 0).takeIf { it > 0 } }
                    } ?: emptyList(),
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
        equipmentChanges = if (o.has("equipmentChanges")) o.optJSONArray("equipmentChanges").toStringList() else emptyList(),
        metaNotes = o.optStr("metaNotes"), warning = o.optStr("warning"),
        source = o.optStr("source"), roamGuideLink = o.optStr("roamGuideLink"), previousPatch = o.optStr("previousPatch"),
        focus = o.optJSONObject("focus")?.let { parsePatchFocusOverride(it.optStr("kind"), it.optInt("id", 0)) }
    )
}

/**
 * academy/reference.json -> spells, emblem talents and roles. Returns an empty
 * [AcademyReference] when the file is missing or malformed, so every consumer degrades to the
 * catalogue's own data instead of crashing (the file is bundled, so this is a corrupt-file path).
 */
internal fun loadAcademyReferenceImpl(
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
                else JsonLoader.skipRow(diagnostics, ACADEMY_REFERENCE, spell.id, spell.name)
            },
            talents = root.optJSONArray("talents").toObjects().mapNotNull { t ->
                val talent = AcademyTalent(
                    id = t.optInt("id", 0),
                    name = t.optStr("name"),
                    description = t.optStr("description"),
                    tier = t.optInt("tier", 0)
                )
                if (talent.id > 0 && talent.name.isNotBlank()) talent
                else JsonLoader.skipRow(diagnostics, ACADEMY_REFERENCE, talent.id, talent.name)
            },
            roles = root.optJSONArray("roles").toObjects().mapNotNull { r ->
                val role = AcademyRole(
                    id = r.optInt("id", 0),
                    name = r.optStr("name"),
                    attributes = r.optJSONArray("attributes").toStringList()
                )
                if (role.id > 0 && role.name.isNotBlank()) role
                else JsonLoader.skipRow(diagnostics, ACADEMY_REFERENCE, role.id, role.name)
            }
        )
    } ?: AcademyReference()
}

/** academy/equipment.json -> the published equipment table (ids are the API's numbering). */
internal fun loadAcademyEquipmentImpl(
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
                if (entry.id > 0) entry else JsonLoader.skipRow(diagnostics, ACADEMY_EQUIPMENT, entry.id, entry.name)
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
        Diag.data.e(it) { "$path parse failed" }
        diagnostics.recordFileFailure(path, it)
    }.getOrNull()
}

internal fun loadPatchNotesImpl(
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
            JSONObject(DatasetStore.open(context, JsonLoader.HEROES_CATALOG).bufferedReader().use { it.readText() })
        }.onFailure { diagnostics.recordFileFailure(JsonLoader.HEROES_CATALOG, it) }.getOrNull() ?: return fileNotes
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
        Diag.data.e(e) { "patch_notes.json parse failed" }
        diagnostics.recordFileFailure(PATCH_NOTES_FILE, e)
        PatchNotesFile()
    }
}

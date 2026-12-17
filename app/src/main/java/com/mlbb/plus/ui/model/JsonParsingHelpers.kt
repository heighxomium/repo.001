package com.mlbb.plus.ui.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * Tolerant `org.json` extension helpers split from `JsonLoader.kt` (Batch 4C).
 */
// Null receivers (missing key or JSON null) yield an empty list, never an exception.
internal fun JSONArray?.toStringList(): List<String> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i ->
        runCatching {
            val v = array.get(i)
            if (v == JSONObject.NULL) null else v.toString()
        }.getOrNull()
    }
}

/** Object entries of an array; non-object entries are dropped rather than thrown. */
internal fun JSONArray?.toObjects(): List<JSONObject> {
    val array = this ?: return emptyList()
    return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i) }
}

internal fun JSONArray?.toIntList(): List<Int> {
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
internal fun JSONArray?.toCombos(): List<HeroCombo> {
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

internal fun JSONArray?.toTrendDays(): List<HeroTrendDay> {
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
internal fun JSONObject?.toFloatMap(): Map<Int, Float> {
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
internal fun JSONArray?.toAcademyBuilds(): List<HeroAcademyBuild> {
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

internal fun JSONArray?.toDurationBuckets(): List<HeroDurationBucket> {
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

internal fun JSONArray?.toBuildComponents(): List<BuildComponent> {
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
internal fun JSONObject.optStr(key: String, def: String = ""): String {
    if (!has(key) || isNull(key)) return def
    return when (val value = opt(key)) {
        is String -> value
        is Number, is Boolean -> value.toString()
        null -> def
        else -> def
    }
}

internal fun JSONObject.optStrNonBlank(key: String, def: String): String =
    optStr(key, def).ifBlank { def }

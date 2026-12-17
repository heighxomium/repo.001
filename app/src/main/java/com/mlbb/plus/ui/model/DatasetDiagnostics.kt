package com.mlbb.plus.ui.model

import androidx.compose.runtime.Immutable

/**
 * One recorded problem with data the loader could not use.
 *
 * The tolerant readers in `JsonLoader.kt` still skip a malformed record instead of dropping the
 * whole list, but "skipped" is no longer invisible: every skip produces an issue that travels
 * with the snapshot into the Settings diagnostics card and the logcat line that already existed.
 *
 * @property source asset-relative path the record was read from, e.g. `catalog/heroes.json`.
 * @property subject the record identity the loader could establish (name, `id 42`, or `record`).
 * @property field the contract that failed (`id`, `name`, `file`, `sidecar`, `parse`).
 * @property detail one-line reason, safe to show to a user.
 */
@Immutable
data class DataIssue(
    val source: String,
    val subject: String,
    val field: String,
    val detail: String
) {
    /** `catalog/heroes.json — id 42 (name): missing or blank name; skipped`. */
    // `this.field`: a bare `$field` inside a getter resolves to the accessor's backing-field
    // soft keyword, which would demand an initializer this computed property does not have.
    val line: String get() = "$source — $subject (${this.field}): $detail"
}

/**
 * Immutable diagnostics published with a [GameDataSnapshot].
 *
 * Empty is the expected state for a validated generation: install-time validation
 * (`DatasetStore.validate`) rejects a dataset whose required references do not resolve, so issues
 * here mean the loader dropped something the validator did not catch (a corrupt bundled file, an
 * unknown sidecar id from a mixed read, or a record without identity keys).
 */
@Immutable
data class DatasetDiagnostics(val issues: List<DataIssue> = emptyList()) {
    val isEmpty: Boolean get() = issues.isEmpty()
    val issueCount: Int get() = issues.size

    /** Issues attributed to one asset path. */
    fun forSource(source: String): List<DataIssue> = issues.filter { it.source == source }

    /** Distinct asset paths that produced at least one issue, in first-seen order. */
    val sources: List<String> get() = issues.map { it.source }.distinct()

    /** One-line summary for the Settings diagnostics card. */
    val summary: String
        get() = when {
            issues.isEmpty() -> "no skipped records"
            sources.size == 1 -> "${issues.size} skipped in ${sources.first()}"
            else -> "${issues.size} skipped across ${sources.size} files"
        }

    companion object {
        val EMPTY = DatasetDiagnostics()
    }
}

/**
 * Load-scoped collector handed to the tolerant readers while one snapshot is built.
 *
 * A collector is never shared between loads and never read while loading: the repository turns it
 * into an immutable [DatasetDiagnostics] before publishing the snapshot. [DISCARD] keeps every
 * existing reader signature usable by callers that only want the records.
 */
internal open class DatasetDiagnosticsCollector {
    private val collected = mutableListOf<DataIssue>()

    open fun record(issue: DataIssue) {
        collected += issue
    }

    /** A record skipped because it lacks the identity keys every catalogue row must carry. */
    fun recordSkippedRecord(source: String, id: Int, name: String) {
        RequiredFields.identityIssue(source, id, name)?.let { record(it) }
    }

    /** A record the reader could not parse at all; the rest of the list is still returned. */
    fun recordRecordFailure(source: String, subject: String, failure: Throwable) {
        record(
            DataIssue(
                source = source,
                subject = subject,
                field = "parse",
                detail = failure.message?.takeIf { it.isNotBlank() } ?: failure.javaClass.simpleName
            )
        )
    }

    /** A whole asset that could not be read or parsed: every record it would have supplied is gone. */
    fun recordFileFailure(source: String, failure: Throwable) {
        record(
            DataIssue(
                source = source,
                subject = "file",
                field = "file",
                detail = failure.message?.takeIf { it.isNotBlank() } ?: failure.javaClass.simpleName
            )
        )
    }

    /** A sidecar row whose id is not in the catalogue (a mixed or stale read). */
    fun recordUnmatchedSidecarRow(source: String, container: String, id: Int) {
        record(
            DataIssue(
                source = source,
                subject = "id $id",
                field = "sidecar",
                detail = "no $container record with this id; row skipped"
            )
        )
    }

    fun toDiagnostics(): DatasetDiagnostics = DatasetDiagnostics(collected.toList())

    companion object {
        /** Drops everything; for readers that only want records, not a report. */
        val DISCARD: DatasetDiagnosticsCollector = object : DatasetDiagnosticsCollector() {
            override fun record(issue: DataIssue) = Unit
        }
    }
}

/**
 * The identity contract every catalogue record must satisfy: a positive `id` and a non-blank
 * `name`. Pure and public to the module so tests can assert the reason text without assets.
 */
internal object RequiredFields {
    const val ID = "id"
    const val NAME = "name"

    /** The reason a record was skipped, or null when its identity keys are usable. */
    fun identityIssue(source: String, id: Int, name: String): DataIssue? = when {
        id <= 0 && name.isBlank() ->
            DataIssue(source, "record", ID, "no id and no name; skipped")

        id <= 0 -> DataIssue(source, name, ID, "missing or non-positive id; skipped")
        name.isBlank() -> DataIssue(source, "id $id", NAME, "missing or blank name; skipped")
        else -> null
    }
}

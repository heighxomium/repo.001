package com.mlbb.plus.ui.state

/**
 * What the sign-in form will accept as a credential pair, defined once.
 *
 * The session manager refuses an invalid pair before it spends a round trip, and the form disables
 * its submit button on the same predicate -- two copies of this rule would let a greyed-out button
 * and a server call disagree about which inputs are submittable.
 */
internal val EMAIL_PATTERN = Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")

/** The Auth project's own minimum (project settings, `password_min_length`). Lowered nowhere. */
internal const val MIN_PASSWORD_LENGTH = 6

internal fun validEmail(email: String): Boolean = email.trim().matches(EMAIL_PATTERN)

internal fun validCredentials(email: String, password: String): Boolean =
    validEmail(email) && password.length >= MIN_PASSWORD_LENGTH

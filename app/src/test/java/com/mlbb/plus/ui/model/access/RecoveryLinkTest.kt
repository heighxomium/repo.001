package com.mlbb.plus.ui.model.access

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reset-link parser (P2.08): the one place a URI can change account state.
 *
 * It is a pure function precisely so these cases can be exhaustive without a device. What matters
 * is the shape of the refusals: anything that is not this app's reset link must end as
 * [RecoveryLink.Unusable] (do nothing) rather than as a session, because a permissive parser is
 * how a link from another app becomes a password reset for this one.
 */
class RecoveryLinkTest {
    private val token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.c2ln"
    private val refresh = "v1.Mf9a-_b.c2lnbmF0dXJl"

    @Test
    fun anImplicitFlowFragmentCarriesTheSession() {
        val link = RecoveryLinks.parse(
            "mlbbplus://auth/reset#access_token=$token&expires_in=3600&refresh_token=$refresh&token_type=bearer&type=recovery"
        )
        assertTrue(link is RecoveryLink.Session)
        link as RecoveryLink.Session
        assertEquals(token, link.accessToken)
        assertEquals(refresh, link.refreshToken)
    }

    @Test
    fun aConfirmationLinkIsToldApartFromAResetLinkByItsType() {
        // GoTrue's implicit-flow /verify appends `type`; a sign-up confirmation arrives with
        // type=signup on this same host and path, and the app signs in instead of asking for a
        // new password. A recovery link, and one with no type at all, stay resets.
        val confirmation = RecoveryLinks.parse(
            "mlbbplus://auth/reset#access_token=$token&expires_in=3600&refresh_token=$refresh&token_type=bearer&type=signup"
        )
        assertEquals(RecoveryLink.Session(token, refresh, fromConfirmation = true), confirmation)

        val recovery = RecoveryLinks.parse(
            "mlbbplus://auth/reset#access_token=$token&refresh_token=$refresh&type=recovery"
        )
        assertEquals(RecoveryLink.Session(token, refresh, fromConfirmation = false), recovery)

        val untyped = RecoveryLinks.parse("mlbbplus://auth/reset#access_token=$token&refresh_token=$refresh")
        assertEquals(RecoveryLink.Session(token, refresh, fromConfirmation = false), untyped)
    }

    @Test
    fun aQueryStringIsAcceptedToo() {
        val link = RecoveryLinks.parse("mlbbplus://auth/reset?access_token=$token&refresh_token=$refresh")
        assertEquals(RecoveryLink.Session(token, refresh), link)
    }

    @Test
    fun theHostAndPathAreCaseInsensitive() {
        assertEquals(
            RecoveryLink.Session(token, refresh),
            RecoveryLinks.parse("MLBBPLUS://AUTH/RESET#access_token=$token&refresh_token=$refresh")
        )
        assertEquals(
            RecoveryLink.Session(token, refresh),
            RecoveryLinks.parse("mlbbplus://auth/reset/#access_token=$token&refresh_token=$refresh")
        )
    }

    @Test
    fun aPercentEscapedValueIsDecoded() {
        val link = RecoveryLinks.parse("mlbbplus://auth/reset#access_token=a%2Bb&refresh_token=c%2Fd")
        assertEquals(RecoveryLink.Session("a+b", "c/d"), link)
    }

    @Test
    fun aPlusIsLeftAloneBecauseBase64UrlMayContainOne() {
        // Form decoding would turn this into a space and silently corrupt the token; the parser
        // decodes %XX only.
        assertEquals(
            RecoveryLink.Session("a+b", "c"),
            RecoveryLinks.parse("mlbbplus://auth/reset#access_token=a+b&refresh_token=c")
        )
    }

    @Test
    fun anotherSchemeHostOrPathIsNotThisAppLink() {
        listOf(
            "https://auth/reset#access_token=$token&refresh_token=$refresh",
            "mlbbplus://other/reset#access_token=$token&refresh_token=$refresh",
            "mlbbplus://auth/sign-in#access_token=$token&refresh_token=$refresh",
            "mlbbplus://auth/reset-elsewhere#access_token=$token&refresh_token=$refresh",
            "not a uri at all",
            "mlbbplus://auth",
            ""
        ).forEach { url ->
            assertEquals(url, RecoveryLink.Unusable, RecoveryLinks.parse(url))
        }
        assertEquals(RecoveryLink.Unusable, RecoveryLinks.parse(null))
    }

    @Test
    fun aLinkWithoutBothTokensChangesNothing() {
        listOf(
            "mlbbplus://auth/reset#access_token=$token",
            "mlbbplus://auth/reset#refresh_token=$refresh",
            "mlbbplus://auth/reset#",
            "mlbbplus://auth/reset"
        ).forEach { url -> assertEquals(url, RecoveryLink.Unusable, RecoveryLinks.parse(url)) }
    }

    @Test
    fun aServerSideErrorIsReportedAsARejectionNotASession() {
        val link = RecoveryLinks.parse(
            "mlbbplus://auth/reset#error=access_denied&error_code=otp_expired&error_description=Email+link+is+invalid+or+has+expired"
        )
        assertEquals(RecoveryLink.Rejected("otp_expired"), link)
        // A rejection must never carry tokens, even if one is smuggled alongside the error.
        assertFalse(link is RecoveryLink.Session)
        assertEquals(
            RecoveryLink.Rejected("access_denied"),
            RecoveryLinks.parse("mlbbplus://auth/reset#error=access_denied&access_token=$token&refresh_token=$refresh")
        )
    }

    @Test
    fun theFragmentWinsOverTheQueryForTheSameName() {
        assertEquals(
            RecoveryLink.Session("from-fragment", "refresh-from-fragment"),
            RecoveryLinks.parse(
                "mlbbplus://auth/reset?access_token=from-query&refresh_token=refresh-from-query" +
                    "#access_token=from-fragment&refresh_token=refresh-from-fragment"
            )
        )
    }

    @Test
    fun theRedirectTheAppAsksForIsTheOneItListensFor() {
        // The constant the recover request sends, the manifest's filter and the project's allow
        // list must agree; the first two are pinned here so a rename cannot silently break one.
        assertEquals("mlbbplus", RECOVERY_REDIRECT.substringBefore("://"))
        assertTrue(RECOVERY_REDIRECT.substringAfter("://").startsWith("auth/reset"))
        assertTrue(
            RecoveryLinks.parse("$RECOVERY_REDIRECT#access_token=$token&refresh_token=$refresh")
                is RecoveryLink.Session
        )
    }
}

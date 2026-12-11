package com.mlbb.plus.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RawDownloadTestTest {
    private val base = "https://raw.githubusercontent.com/heighxomium/repo.001/refs/heads/main/ruff.toml"

    @Test fun acceptsOnlyTheExpectedFileAndOptionalTemporaryToken() {
        assertTrue(isRawTestUrl(base))
        assertTrue(isRawTestUrl("$base?token=abc-123_456"))
        assertFalse(isRawTestUrl("$base?token=abc&other=1"))
        assertFalse(isRawTestUrl("$base?token="))
        assertFalse(isRawTestUrl("$base#fragment"))
        assertFalse(isRawTestUrl(base.replace("https://", "http://")))
        assertFalse(isRawTestUrl(base.replace("raw.githubusercontent.com", "raw.githubusercontent.com.evil.example")))
        assertFalse(isRawTestUrl(base.replace("ruff.toml", "other.toml")))
    }
}

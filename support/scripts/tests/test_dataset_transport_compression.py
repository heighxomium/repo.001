#!/usr/bin/env python3
"""Shape guards for the dataset transport's compression step.

The behaviour is tested where it lives: `supabase/functions/tests/dataset-delivery.test.mjs`
runs against the real handler (`node --experimental-strip-types --test`), and gzip on/off,
`q=0`, the magic bytes and the digest round trip are covered there. What cannot run in this
repository's Python suite is the *Kotlin* half — `DatasetApiClient` speaks `HttpURLConnection`,
which decompresses nothing by itself — so the invariants that keep the two halves agreeing are
pinned here as source shape, and the reasons are recorded with them.

The compression is deliberately opt-in. Every installed copy built before this change sends no
`Accept-Encoding` and receives the exact bytes it always did; a client that asks gets gzip and
must decompress it. These guards exist so neither side drifts into assuming the other.
"""
from __future__ import annotations

import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
BACKEND = ROOT / "support/supabase/functions/_shared/backend.ts"
CLIENT = ROOT / "app/src/main/java/com/mlbb/plus/ui/model/access/DatasetApiClient.kt"
INSTALLER = ROOT / "app/src/main/java/com/mlbb/plus/ui/model/access/PrivateDatasetInstaller.kt"
PROBES = ROOT / "support/scripts/probes/delivery_probes.py"


class BackendTests(unittest.TestCase):
    def setUp(self):
        self.source = BACKEND.read_text(encoding="utf-8")

    def test_compression_is_gated_on_the_request_not_applied_to_everyone(self):
        self.assertIn("function acceptsGzip(", self.source)
        # The gate is consulted when the route is built; an unconditional gzip would break every
        # installed client that never asked for it.
        self.assertIn("acceptsGzip(acceptEncoding)", self.source)
        self.assertIn('headers.set("Content-Encoding", "gzip")', self.source)

    def test_the_body_is_never_compressed_before_it_is_verified(self):
        """The size and digest checks must see the object's own bytes."""
        verified = self.source.index("sha256Hex(object.bytes)")
        compressed = self.source.index("gzipStream(object.bytes)")
        self.assertLess(verified, compressed, "compress only after the digest check")

    def test_the_compressed_response_claims_no_length(self):
        """The compressed size is unknown until the stream ends; a header would be a lie."""
        gzip_start = self.source.index('headers.set("Content-Encoding", "gzip")')
        gzip_block = self.source[gzip_start:]
        block_end = gzip_block.index("}\n")
        self.assertNotIn("Content-Length", gzip_block[:block_end])
        # The uncompressed branch keeps the length it has always sent.
        self.assertIn('headers.set("Content-Length", String(entry.size))', self.source)

    def test_file_responses_declare_the_encoding_as_a_cache_dimension(self):
        self.assertIn('headers.set("Vary", "Accept-Encoding")', self.source)


class ClientTests(unittest.TestCase):
    def setUp(self):
        self.source = CLIENT.read_text(encoding="utf-8")

    def test_only_the_streaming_request_asks_for_gzip(self):
        self.assertIn('if (streaming) "gzip" else "identity"', self.source)

    def test_the_body_is_decompressed_when_the_server_says_it_is_gzipped(self):
        self.assertIn("GZIPInputStream(body)", self.source)
        self.assertIn("connection.contentEncoding", self.source)

    def test_the_declared_length_is_only_compared_for_an_unencoded_body(self):
        """With gzip, `Content-Length` is the compressed size and would reject every response."""
        self.assertIn("if (!encoded && declared >= 0 && declared != expectedSize)", self.source)

    def test_the_installer_still_bounds_the_decompressed_stream(self):
        """A small gzip body can expand without limit; the byte budget is the guard."""
        installer = INSTALLER.read_text(encoding="utf-8")
        self.assertIn("total > entry.size", installer)
        self.assertIn("MAX_FILE_BYTES", installer)


class ProbeTests(unittest.TestCase):
    def test_the_live_probe_still_asks_for_identity(self):
        """A probe reads raw bytes and checks what it received, so it must not opt in."""
        self.assertNotIn("Accept-Encoding", PROBES.read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()

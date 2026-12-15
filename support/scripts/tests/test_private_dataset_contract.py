"""Cross-language contract vectors: the Python side must agree with ``contract.json``.

The Node backend and the Kotlin client load the same file, so a divergence in any language
fails its own suite instead of producing two components that disagree about what a legal
generation or path is.
"""
import hashlib
import json
import os
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from support.scripts.delivery import private_dataset_contract as contract


class ContractVectorTests(unittest.TestCase):
    def setUp(self):
        self.vectors = contract.load_contract_vectors()

    def test_limits_match_the_shared_vectors(self):
        limits = self.vectors["limits"]
        self.assertEqual(contract.MAX_FILE_BYTES, limits["max_file_bytes"])
        self.assertEqual(contract.MAX_TOTAL_BYTES, limits["max_total_bytes"])
        self.assertEqual(contract.MAX_FILES, limits["max_files"])
        self.assertEqual(contract.MAX_MANIFEST_BYTES, limits["max_manifest_bytes"])
        self.assertEqual(contract.MAX_PATH_CHARS, limits["max_path_chars"])

    def test_generation_grammar_vectors(self):
        self.assertEqual(self.vectors["generation_pattern"], contract.GENERATION_PATTERN.pattern)
        for generation in self.vectors["generation_valid"]:
            with self.subTest(generation=generation):
                self.assertEqual(contract.validate_generation(generation), generation)
        for generation in self.vectors["generation_invalid"]:
            with self.subTest(generation=generation), self.assertRaises(contract.ContractError):
                contract.validate_generation(generation)

    def test_path_vectors(self):
        for path in self.vectors["path_valid"]:
            with self.subTest(path=path):
                self.assertEqual(contract.validate_path(path), path)
        for path in self.vectors["path_invalid"]:
            with self.subTest(path=path), self.assertRaises(contract.ContractError):
                contract.validate_path(path)

    def test_forbidden_characters_are_rejected_in_every_ascii_padding(self):
        for character in self.vectors["forbidden_characters"]:
            for candidate in (f"a{character}b", f"{character}a/b", f"a/b{character}", f"a{character}/b.json"):
                with self.subTest(character=character, candidate=candidate), self.assertRaises(contract.ContractError):
                    contract.validate_path(candidate)

    def test_path_length_boundary(self):
        # A single segment is capped at 128 characters. MAX_PATH_CHARS bounds the total, so
        # reach it with valid segments: five of 101 plus a 7-character tail = 512 + 5 slashes.
        longest_valid = "/".join(["a" * 100] * 5 + ["y" * 7])
        self.assertEqual(len(longest_valid), contract.MAX_PATH_CHARS)
        self.assertEqual(contract.validate_path(longest_valid), longest_valid)
        with self.assertRaises(contract.ContractError):
            contract.validate_path(longest_valid + "a")
        largest_segment = "a" * 128
        self.assertEqual(contract.validate_path(largest_segment), largest_segment)
        with self.assertRaises(contract.ContractError):
            contract.validate_path("a" * 129)

    def test_generation_grammar_rejects_trailing_newline(self):
        # Python's ``$`` matches before a trailing newline; the anchored pattern plus fullmatch
        # must still reject "g-...\n", and Node/JVM must agree (their vectors load the same file).
        with self.assertRaises(contract.ContractError):
            contract.validate_generation("g-" + "a" * 32 + "\n")

    def test_non_ascii_and_unicode_lookalikes_are_rejected(self):
        for path in ("catalog/héroes.json", "catalog/heroes\u2028.json", "catalog/ﬁle.json"):
            with self.subTest(path=path), self.assertRaises(contract.ContractError):
                contract.validate_path(path)

    def test_manifest_fixture_is_canonical_and_verifies(self):
        manifest_info = self.vectors["manifest"]
        root = contract.CONTRACT_PATH.parent
        document = json.loads((root / manifest_info["fixture_file"]).read_text(encoding="utf-8"))
        self.assertEqual(contract.manifest_digest(document), manifest_info["canonical_sha256"])
        entries = contract.validate_manifest(document, expected_generation=manifest_info["generation"])
        self.assertEqual(len(entries), manifest_info["file_count"])
        # The fixture files are real: every declared hash must match the bytes on disk.
        fixtures = root / manifest_info["fixture_root"]
        for entry in entries:
            with self.subTest(path=entry["path"]):
                data = (fixtures / entry["path"]).read_bytes()
                self.assertEqual(len(data), entry["size"])
                self.assertEqual(hashlib.sha256(data).hexdigest(), entry["sha256"])

    def test_manifest_rejects_wrong_fields_duplicates_and_order(self):
        manifest_info = self.vectors["manifest"]
        root = contract.CONTRACT_PATH.parent
        document = json.loads((root / manifest_info["fixture_file"]).read_text(encoding="utf-8"))
        cases = []
        wrong_schema = dict(document, schema_version=2)
        cases.append(wrong_schema)
        extra_field = dict(document, extra=True)
        cases.append(extra_field)
        duplicate = dict(document, files=document["files"] + [document["files"][0]])
        cases.append(duplicate)
        unsorted_files = dict(document, files=list(reversed(document["files"])))
        cases.append(unsorted_files)
        # A manifest's own generation is valid by grammar; "changed during the update" is what
        # the expected_generation argument is for (asserted separately below).
        wrong_generation = dict(document, generation="g-" + "B" * 32)
        cases.append(wrong_generation)
        cases.append(dict(document, generation="g-" + "b" * 31))
        missing_files = {key: document[key] for key in ("schema_version", "generation")}
        cases.append(missing_files)
        for candidate in cases:
            with self.subTest(candidate=list(candidate)), self.assertRaises(contract.ContractError):
                contract.validate_manifest(candidate)
        with self.assertRaises(contract.ContractError):
            contract.validate_manifest(document, expected_generation="g-" + "b" * 32)

    def test_expected_bundled_set_is_the_install_set(self):
        paths = contract.expected_bundled_paths()
        # The Kotlin manifest check in validate_assets.py pins this set against the assets on
        # disk; here we only assert it is a sane, contract-valid set.
        self.assertGreater(len(paths), 60)
        self.assertEqual(paths, sorted(paths))
        for path in paths:
            contract.validate_path(path)

    def test_object_names_are_built_only_from_validated_values(self):
        generation = self.vectors["generation_valid"][0]
        self.assertEqual(
            contract.object_name_for_file(generation, "catalog/heroes.json"),
            f"datasets/{generation}/files/catalog/heroes.json",
        )
        self.assertEqual(contract.object_name_for_manifest(generation), f"datasets/{generation}/manifest.json")
        with self.assertRaises(contract.ContractError):
            contract.object_name_for_file("../evil", "catalog/heroes.json")
        with self.assertRaises(contract.ContractError):
            contract.object_name_for_file(generation, "../evil.json")


GENERATION = "g-" + "a" * 32


class PrivateDatasetManifestTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        (self.root / "catalog").mkdir()
        (self.root / "catalog" / "heroes.json").write_bytes(b'{"heroes":[]}')
        (self.root / "catalog" / "items.json").write_bytes(b'{"items":[]}')

    def test_canonical_order_and_hash(self):
        paths = ["catalog/items.json", "catalog/heroes.json"]
        built = contract.build_manifest(self.root, GENERATION, paths)
        self.assertEqual([row["path"] for row in built["files"]], sorted(paths))
        self.assertEqual(built["files"][0]["sha256"], hashlib.sha256(b'{"heroes":[]}').hexdigest())
        self.assertEqual(contract.encode_manifest(built), contract.encode_manifest(
            contract.build_manifest(self.root, GENERATION, list(reversed(paths)))
        ))

    def test_rejects_unsafe_paths_and_identifiers(self):
        for bad in ("../x.json", "/tmp/x.json", "a//b.json", "a/%2e%2e.json", "a\\b.json", "https://a/x.json"):
            with self.subTest(path=bad), self.assertRaises(contract.ContractError):
                contract.validate_path(bad)
        for bad in ("g-", "../x", "g-" + "A" * 32):
            with self.subTest(generation=bad), self.assertRaises(contract.ManifestError):
                contract.build_manifest(self.root, bad, ["catalog/heroes.json"])

    def test_rejects_empty_duplicate_missing_and_oversize(self):
        with self.assertRaises(contract.ManifestError):
            contract.build_manifest(self.root, GENERATION, [])
        with self.assertRaises(contract.ManifestError):
            contract.build_manifest(self.root, GENERATION, ["catalog/heroes.json"] * 2)
        with self.assertRaises(contract.ManifestError):
            contract.build_manifest(self.root, GENERATION, ["catalog/missing.json"])
        with patch.object(contract, "MAX_FILE_BYTES", 2), self.assertRaises(contract.ManifestError):
            contract.build_manifest(self.root, GENERATION, ["catalog/heroes.json"])
        (self.root / "empty.json").touch()
        with self.assertRaises(contract.ManifestError):
            contract.build_manifest(self.root, GENERATION, ["empty.json"])

    def test_rejects_symlinks_in_file_or_directory(self):
        os.symlink(self.root / "catalog" / "heroes.json", self.root / "linked.json")
        os.symlink(self.root / "catalog", self.root / "linked")
        for path in ("linked.json", "linked/heroes.json"):
            with self.subTest(path=path), self.assertRaises(contract.ManifestError):
                contract.build_manifest(self.root, GENERATION, [path])

    def test_current_bundled_json_can_be_measured(self):
        root = Path(__file__).resolve().parents[3] / "app/src/main/assets"
        paths = [path.relative_to(root).as_posix() for path in root.rglob("*.json")
                 if path.relative_to(root).as_posix() != "icons/manifest.json"]
        built = contract.build_manifest(root, GENERATION, paths)
        self.assertEqual(len(built["files"]), len(paths))
        self.assertLess(len(contract.encode_manifest(built)), contract.MAX_MANIFEST_BYTES)

    def test_rejects_aggregate_limit(self):
        with patch.object(contract, "MAX_TOTAL_BYTES", 4), self.assertRaises(contract.ManifestError):
            contract.build_manifest(self.root, GENERATION, ["catalog/heroes.json"])


if __name__ == "__main__":
    unittest.main()

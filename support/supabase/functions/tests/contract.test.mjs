// Cross-language contract vectors, backend side (support/docs/temp/temp.rep.1212.md#archive-private-dataset-contract).
// The same file is asserted by scripts/tests/test_private_dataset_contract.py and
// app/src/test/.../PrivateDatasetContractTest.kt.
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { test } from "node:test";

const contract = await import("../_shared/contract.ts");

const root = new URL("../../../scripts/testdata/private-dataset/", import.meta.url);
const vectors = JSON.parse(readFileSync(new URL("contract.json", root), "utf8"));
const manifest = JSON.parse(readFileSync(new URL("manifest.json", root), "utf8"));

test("limits match the shared vectors", () => {
  assert.equal(contract.MAX_FILE_BYTES, vectors.limits.max_file_bytes);
  assert.equal(contract.MAX_TOTAL_BYTES, vectors.limits.max_total_bytes);
  assert.equal(contract.MAX_FILES, vectors.limits.max_files);
  assert.equal(contract.MAX_MANIFEST_BYTES, vectors.limits.max_manifest_bytes);
  assert.equal(contract.MAX_PATH_CHARS, vectors.limits.max_path_chars);
});

test("generation grammar matches the shared vectors", () => {
  assert.equal(contract.GENERATION_PATTERN.source, vectors.generation_pattern);
  for (const value of vectors.generation_valid) assert.equal(contract.validateGeneration(value), value);
  for (const value of vectors.generation_invalid) {
    assert.throws(() => contract.validateGeneration(value), contract.ContractError, value);
  }
});

test("path grammar matches the shared vectors", () => {
  for (const value of vectors.path_valid) assert.equal(contract.validatePath(value), value);
  for (const value of vectors.path_invalid) {
    assert.throws(() => contract.validatePath(value), contract.ContractError, value);
  }
});

test("forbidden characters are rejected anywhere in a path", () => {
  for (const character of vectors.forbidden_characters) {
    for (const candidate of [`a${character}b`, `${character}a/b.json`, `a/b${character}`, `a${character}/b`]) {
      assert.throws(() => contract.validatePath(candidate), contract.ContractError, candidate);
    }
  }
});

test("manifest fixture validates and the declared generation can be pinned", () => {
  const entries = contract.validateManifest(manifest, vectors.manifest.generation);
  assert.equal(entries.length, vectors.manifest.file_count);
  assert.throws(() => contract.validateManifest(manifest, `g-${"b".repeat(32)}`), contract.ContractError);
});

test("manifest rejects duplicates, unknown fields, wrong schema and unordered entries", () => {
  const cases = [
    { ...manifest, schema_version: 2 },
    { ...manifest, extra: true },
    { ...manifest, files: manifest.files.concat([manifest.files[0]]) },
    { ...manifest, files: [...manifest.files].reverse() },
    { schema_version: 1, generation: manifest.generation },
    { ...manifest, files: manifest.files.map((entry) => ({ ...entry, extra: 1 })) },
    { ...manifest, generation: `g-${"B".repeat(32)}` },
  ];
  for (const candidate of cases) {
    assert.throws(() => contract.validateManifest(candidate), contract.ContractError, JSON.stringify(candidate).slice(0, 80));
  }
});

test("manifest enforces the file-size bound", () => {
  const oversized = { ...manifest, files: [{ ...manifest.files[0], size: contract.MAX_FILE_BYTES + 1 }] };
  assert.throws(() => contract.validateManifest(oversized), contract.ContractError);
  const zero = { ...manifest, files: [{ ...manifest.files[0], size: 0 }] };
  assert.throws(() => contract.validateManifest(zero), contract.ContractError);
});

test("file target parsing rejects encoding tricks before decoding", () => {
  const generation = vectors.generation_valid[0];
  assert.deepEqual(contract.parseFileTarget(`${generation}/catalog/heroes.json`), {
    generation,
    path: "catalog/heroes.json",
  });
  for (const raw of [
    `${generation}/catalog/%2e%2e/heroes.json`,
    `${generation}/catalog%2Fheroes.json`,
    `${generation}/catalog/heroes.json%00`,
    `${generation}/catalog\\heroes.json`,
    `${generation}//absolute.json`,
    `../${generation}/catalog/heroes.json`,
    "no-separator",
    `${generation}/`,
    `${generation}`,
  ]) {
    assert.throws(() => contract.parseFileTarget(raw), contract.ContractError, raw);
  }
});

test("object names are built only from validated values", () => {
  const generation = vectors.generation_valid[0];
  assert.equal(contract.objectNameForFile(generation, "catalog/heroes.json"), `datasets/${generation}/files/catalog/heroes.json`);
  assert.equal(contract.objectNameForManifest(generation), `datasets/${generation}/manifest.json`);
  assert.throws(() => contract.objectNameForFile(generation, "../x.json"), contract.ContractError);
  assert.throws(() => contract.objectNameForManifest("g-nope"), contract.ContractError);
});

test("manifest fixture files on disk match their declared hashes", async () => {
  const fixtures = new URL("fixtures/", root);
  const { createHash } = await import("node:crypto");
  for (const entry of manifest.files) {
    const bytes = readFileSync(new URL(entry.path, fixtures));
    assert.equal(bytes.length, entry.size, entry.path);
    assert.equal(createHash("sha256").update(bytes).digest("hex"), entry.sha256, entry.path);
  }
});

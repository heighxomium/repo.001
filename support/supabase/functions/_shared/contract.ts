// The private dataset contract, schema 1 (support/docs/temp/temp.rep.1212.md#archive-private-dataset-contract).
//
// This is the backend's copy of the constants and grammars in support/scripts/delivery/private_dataset_contract.py
// and the Kotlin PrivateDatasetContract. All three load support/scripts/testdata/private-dataset/contract.json
// and assert they agree with it, so a drift fails a test in the language that drifted.

export const SCHEMA_VERSION = 1;

export const MAX_FILE_BYTES = 8 * 1024 * 1024;
export const MAX_TOTAL_BYTES = 128 * 1024 * 1024;
export const MAX_FILES = 512;
export const MAX_MANIFEST_BYTES = 128 * 1024;
export const MAX_PATH_CHARS = 512;

export const GENERATION_PATTERN = /^g-[0-9a-f]{32}$/;
export const SEGMENT_PATTERN = /^[A-Za-z0-9._-]{1,128}$/;
export const SHA256_PATTERN = /^[0-9a-f]{64}$/;

/** Percent, backslash, URL delimiters and every C0 control character or DEL. */
export const FORBIDDEN_CHARACTERS = ["%", "\\", "?", "#", "\u007f"]
  .concat(Array.from({ length: 0x20 }, (_, code) => String.fromCharCode(code)));

export class ContractError extends Error {}

export function isAscii(value: string): boolean {
  return !/[^\x00-\x7f]/.test(value);
}

export function validateGeneration(generation: unknown): string {
  if (typeof generation !== "string" || !GENERATION_PATTERN.test(generation)) {
    throw new ContractError("invalid generation");
  }
  return generation;
}

/** Validate one decoded, relative POSIX dataset path (contract §3). */
export function validatePath(path: unknown): string {
  if (typeof path !== "string" || path.length === 0 || path.length > MAX_PATH_CHARS) {
    throw new ContractError("invalid path");
  }
  if (!isAscii(path) || path.startsWith("/")) throw new ContractError("invalid path");
  for (const character of FORBIDDEN_CHARACTERS) {
    if (path.includes(character)) throw new ContractError("invalid path");
  }
  for (const segment of path.split("/")) {
    if (!SEGMENT_PATTERN.test(segment) || segment === "." || segment === "..") {
      throw new ContractError("invalid path");
    }
  }
  return path;
}

export function validateSha256(digest: unknown): string {
  if (typeof digest !== "string" || !SHA256_PATTERN.test(digest)) {
    throw new ContractError("invalid digest");
  }
  return digest;
}

export function validateSize(size: unknown): number {
  if (typeof size !== "number" || !Number.isInteger(size) || size < 1 || size > MAX_FILE_BYTES) {
    throw new ContractError("invalid size");
  }
  return size;
}

export function objectNameForFile(generation: string, path: string): string {
  return `datasets/${validateGeneration(generation)}/files/${validatePath(path)}`;
}

export function objectNameForManifest(generation: string): string {
  return `datasets/${validateGeneration(generation)}/manifest.json`;
}

export interface ManifestEntry {
  path: string;
  size: number;
  sha256: string;
}

export interface Manifest {
  schema_version: number;
  generation: string;
  files: ManifestEntry[];
}

/**
 * Validate a decoded manifest and return its entries. The caller has already bounded the byte
 * length; this checks structure, schema, generation, order, duplicates and the size budget.
 */
export function validateManifest(document: unknown, expectedGeneration?: string): ManifestEntry[] {
  if (typeof document !== "object" || document === null || Array.isArray(document)) {
    throw new ContractError("manifest is not an object");
  }
  const record = document as Record<string, unknown>;
  const keys = Object.keys(record).sort();
  if (keys.length !== 3 || keys[0] !== "files" || keys[1] !== "generation" || keys[2] !== "schema_version") {
    throw new ContractError("manifest has unexpected fields");
  }
  if (record.schema_version !== SCHEMA_VERSION) throw new ContractError("unsupported schema");
  const generation = validateGeneration(record.generation);
  if (expectedGeneration !== undefined && generation !== expectedGeneration) {
    throw new ContractError("generation changed");
  }
  const files = record.files;
  if (!Array.isArray(files) || files.length < 1 || files.length > MAX_FILES) {
    throw new ContractError("file count out of bounds");
  }
  const entries: ManifestEntry[] = [];
  const seen = new Set<string>();
  let total = 0;
  for (const file of files) {
    if (typeof file !== "object" || file === null || Array.isArray(file)) {
      throw new ContractError("invalid entry");
    }
    const entry = file as Record<string, unknown>;
    const entryKeys = Object.keys(entry).sort();
    if (entryKeys.length !== 3 || entryKeys[0] !== "path" || entryKeys[1] !== "sha256" || entryKeys[2] !== "size") {
      throw new ContractError("entry has unexpected fields");
    }
    const path = validatePath(entry.path);
    if (seen.has(path)) throw new ContractError("duplicate path");
    seen.add(path);
    const size = validateSize(entry.size);
    total += size;
    if (total > MAX_TOTAL_BYTES) throw new ContractError("aggregate size exceeded");
    entries.push({ path, size, sha256: validateSha256(entry.sha256) });
  }
  const sorted = [...seen].sort();
  if (entries.length !== sorted.length || entries.some((entry, index) => entry.path !== sorted[index])) {
    throw new ContractError("entries are not ordered by path");
  }
  return entries;
}

/**
 * Extract and validate the raw generation/path pair from a `/file/...` request.
 *
 * The raw substring is checked before any decoding: a `%` or `\` anywhere is a rejection, so
 * there is no encoded-separator or double-encoding case to normalize. The value is then
 * percent-decoded once and re-validated, and must be byte-identical to the raw form.
 */
export function parseFileTarget(raw: string): { generation: string; path: string } {
  if (raw.includes("%") || raw.includes("\\")) throw new ContractError("invalid target");
  const separator = raw.indexOf("/");
  if (separator < 0) throw new ContractError("invalid target");
  const generation = validateGeneration(raw.slice(0, separator));
  const rawPath = raw.slice(separator + 1);
  if (rawPath.includes("%")) throw new ContractError("invalid target");
  let decoded: string;
  try {
    decoded = decodeURIComponent(rawPath);
  } catch {
    throw new ContractError("invalid target");
  }
  const path = validatePath(decoded);
  if (path !== rawPath) throw new ContractError("invalid target");
  return { generation, path };
}

/** A manifest's stored SHA-256 must be the digest of its canonical bytes (contract §4). */
export async function sha256Hex(bytes: Uint8Array): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", bytes as unknown as ArrayBuffer);
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

// Runs an isolated PostgreSQL instance; point EMBEDDED_POSTGRES_MODULE at the
// installed embedded-postgres package's dist/index.js (version 17.12.0-beta.19).
import assert from 'node:assert/strict';
import { readFile, mkdtemp, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { createServer } from 'node:net';
import { pathToFileURL } from 'node:url';

const { default: EmbeddedPostgres } = await import(pathToFileURL(process.env.EMBEDDED_POSTGRES_MODULE).href);
const dir = await mkdtemp(join(tmpdir(), 'dataset-gc-pg-'));
const socket = createServer();
await new Promise((resolve, reject) => socket.listen(0, '127.0.0.1', resolve).once('error', reject));
const port = socket.address().port;
await new Promise(resolve => socket.close(resolve));
const postgres = new EmbeddedPostgres({databaseDir: join(dir, 'db'), user: 'postgres', password: 'test', port, persistent: false, onLog: () => {}, onError: () => {}});
let a, b, started = false;
const gen = n => 'g-' + String(n).padStart(32, '0');
try {
  await postgres.initialise();
  await postgres.start(); started = true;
  a = postgres.getPgClient(); b = postgres.getPgClient();
  await a.connect(); await b.connect();
  await a.query('CREATE ROLE anon; CREATE ROLE authenticated; CREATE ROLE service_role');
  const dir = 'support/supabase/migrations/';
  const schema = await readFile(dir + '20261212000100_private_dataset_generation.sql', 'utf8');
  await a.query(schema.slice(schema.indexOf('-- ---- Generations'), schema.indexOf('-- ---- The test-phase tables')));
  await a.query(await readFile(dir + '20261215190000_dataset_retention.sql', 'utf8'));
  for (let n = 1; n <= 3; n++) {
    await a.query(`INSERT INTO dataset_generations(generation,file_count,total_bytes,manifest_sha256,manifest_path,created_by)
      VALUES($1,1,1,repeat('a',64),'datasets/'||$1||'/manifest.json','test')`, [gen(n)]);
    await a.query("UPDATE dataset_generations SET status='committed',committed_at=now()-interval '8 days' WHERE generation=$1", [gen(n)]);
  }
  await a.query('INSERT INTO dataset_active_generation(generation) VALUES ($1)', [gen(1)]);
  // GC holds the candidate lock; a publisher cannot activate until retirement commits.
  await a.query('BEGIN');
  assert.equal((await a.query('SELECT dataset_gc_claim($1) AS result', [gen(2)])).rows[0].result, 'waiting');
  await b.query("SET lock_timeout='250ms'");
  await assert.rejects(b.query("SELECT * FROM dataset_activate($1,'publisher',1)", [gen(2)]), /lock timeout/);
  await a.query('COMMIT');
  await assert.rejects(b.query("SELECT * FROM dataset_activate($1,'publisher',1)", [gen(2)]), /generation is not committed/);
  // Conversely activation holds the candidate and pointer locks until commit; cleanup
  // must wait, then see the newly retained generation and decline to retire it.
  await b.query('BEGIN');
  await b.query("SELECT * FROM dataset_activate($1,'publisher',1)", [gen(3)]);
  await a.query("SET lock_timeout='250ms'");
  await assert.rejects(a.query('SELECT dataset_gc_claim($1)', [gen(3)]), /lock timeout/);
  await b.query('COMMIT');
  assert.equal((await a.query('SELECT dataset_gc_claim($1) AS result', [gen(3)])).rows[0].result, 'skip');
  assert.equal((await a.query('SELECT generation FROM dataset_active_generation')).rows[0].generation, gen(3));
  console.log('Dataset GC concurrent publisher/retirement locking checks passed');
} finally {
  if (a) await a.end();
  if (b) await b.end();
  if (started) await postgres.stop();
  await rm(dir, {recursive:true, force:true});
}

// Isolated PostgreSQL-compatible integration test. Set PGLITE_MODULE to the absolute
// path of @electric-sql/pglite/dist/index.js, installed separately at version 0.6.3.
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { pathToFileURL } from 'node:url';

const { PGlite } = await import(pathToFileURL(process.env.PGLITE_MODULE).href);
const pg = new PGlite();
const path = 'support/supabase/migrations/';
const gen = n => 'g-' + String(n).padStart(32, '0');
const value = async (sql, params = []) => (await pg.query(sql, params)).rows[0];
try {
  await pg.exec('CREATE ROLE anon; CREATE ROLE authenticated; CREATE ROLE service_role;');
  const schema = await readFile(path + '20261212000100_private_dataset_generation.sql', 'utf8');
  await pg.exec(schema.slice(schema.indexOf('-- ---- Generations'), schema.indexOf('-- ---- The test-phase tables')));
  // Retired data present at migration gets a fresh grace period.
  for (let n = 1; n <= 8; n++) {
    await pg.query(`INSERT INTO dataset_generations (generation,file_count,total_bytes,manifest_sha256,manifest_path,created_by)
      VALUES ($1,1,1,repeat('a',64),'datasets/'||$1||'/manifest.json','test')`, [gen(n)]);
    if (n !== 5) await pg.query("UPDATE dataset_generations SET status='committed' WHERE generation=$1", [gen(n)]);
  }
  await pg.query("UPDATE dataset_generations SET status='retired' WHERE generation=$1", [gen(6)]);
  await pg.query(`UPDATE dataset_generations SET committed_at=now()-interval '8 days'
    WHERE generation = ANY($1::text[])`, [[1,2,3,4,6,8].map(gen)]);
  await pg.query('INSERT INTO dataset_active_generation (generation,previous1,previous2) VALUES ($1,$2,$3)', [gen(1),gen(2),gen(3)]);
  await pg.exec(await readFile(path + '20261215190000_dataset_retention.sql', 'utf8'));
  assert.deepEqual((await pg.query('SELECT * FROM dataset_gc_candidates()')).rows.map(r => r.generation), [gen(4),gen(8)]);
  for (const n of [1,2,3,5,6,7])
    assert.equal((await value('SELECT dataset_gc_claim($1) AS result', [gen(n)])).result, 'skip');
  assert.equal((await value('SELECT dataset_gc_claim($1) AS result', [gen(4)])).result, 'waiting');
  assert.equal((await value('SELECT dataset_gc_claim($1) AS result', [gen(4)])).result, 'skip');
  await assert.rejects(pg.query("SELECT * FROM dataset_activate($1,'late-publisher',1)", [gen(4)]), /generation is not committed/);
  // A candidate becoming active after enumeration must be refused at claim time.
  await pg.query("SELECT * FROM dataset_activate($1,'publisher',1)", [gen(8)]);
  assert.equal((await value('SELECT dataset_gc_claim($1) AS result', [gen(8)])).result, 'skip');
  // Age is advanced only for the test fixture, bypassing the immutable timestamp guard.
  await pg.exec('ALTER TABLE dataset_generations DISABLE TRIGGER dataset_gc_stamp_retirement');
  await pg.query("UPDATE dataset_generations SET retired_at=now()-interval '8 days' WHERE generation=$1", [gen(4)]);
  await pg.exec('ALTER TABLE dataset_generations ENABLE TRIGGER dataset_gc_stamp_retirement');
  assert.equal((await value('SELECT dataset_gc_claim($1) AS result', [gen(4)])).result, 'ready');
  await assert.rejects(pg.query('SELECT dataset_gc_complete($1, -1)', [gen(4)]), /deleted_count must be non-negative/);
  assert.equal((await value('SELECT dataset_gc_complete($1, 3) AS result', [gen(4)])).result, true);
  assert.equal((await value('SELECT dataset_gc_complete($1) AS result', [gen(4)])).result, false);
  await assert.rejects(
    pg.query('UPDATE dataset_generations SET gc_completed_at=NULL WHERE generation=$1', [gen(4)]),
    /gc completion timestamp is immutable/
  );
  assert.equal((await value('SELECT dataset_gc_claim($1) AS result', [gen(4)])).result, 'skip');
  const events = (await pg.query(
    'SELECT action, actor, objects_deleted FROM dataset_gc_events WHERE generation=$1 ORDER BY id',
    [gen(4)]
  )).rows;
  assert.deepEqual(events, [
    { action: 'retire', actor: 'dataset_gc', objects_deleted: null },
    { action: 'complete', actor: 'dataset_gc', objects_deleted: 3 }
  ]);
  assert.equal((await value("SELECT has_table_privilege('anon','public.dataset_gc_events','SELECT') AS ok")).ok, false);
  assert.equal((await value("SELECT has_table_privilege('service_role','public.dataset_gc_events','INSERT') AS ok")).ok, false);
  // Previous generations can still be rolled back after unrelated cleanup.
  await pg.query("SELECT * FROM dataset_activate($1,'rollback',2)", [gen(1)]);
  assert.equal((await value('SELECT generation FROM dataset_active_generation')).generation, gen(1));
  console.log('Dataset GC database integration checks passed');
} finally { await pg.close(); }

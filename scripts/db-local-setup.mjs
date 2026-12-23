#!/usr/bin/env node
/**
 * 将云端 public schema 基线与小 fixture 应用到本地 Supabase。
 * 仅操作本地容器 supabase_db_aitravel，不会连接云端。
 */
import { spawnSync } from "node:child_process";
import { readFileSync } from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const docker = process.env.DOCKER_BIN || "docker";

function runSqlFile(label, file) {
  const sql = readFileSync(path.join(ROOT, file), "utf8");
  console.log(`[db-local] applying ${label} (${file})`);
  const result = spawnSync(
    docker,
    ["exec", "-i", "supabase_db_aitravel", "psql", "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", "postgres"],
    { cwd: ROOT, input: sql, encoding: "utf8", timeout: 120_000 },
  );
  if (result.status !== 0) {
    console.error(result.stderr || result.error?.message || "psql failed");
    process.exit(result.status ?? 1);
  }
  console.log((result.stdout || "").trim().slice(-500));
}

runSqlFile("schema baseline", "supabase/local/schema.sql");
runSqlFile("note interactions", "supabase/snippets/20261218_note_interactions.sql");
runSqlFile("favorite categories", "supabase/snippets/20261221_favorite_categories.sql");
runSqlFile("trips", "supabase/snippets/20261221_trips.sql");
runSqlFile("trip lifecycle", "supabase/snippets/20261223_trip_lifecycle.sql");
runSqlFile("history and preferences", "supabase/snippets/20261222_history.sql");
runSqlFile("ledger", "supabase/snippets/20261223_ledger.sql");
runSqlFile("checklist", "supabase/snippets/20261223_checklist.sql");
runSqlFile("journal", "supabase/snippets/20261223_journal.sql");
runSqlFile("private journal images", "supabase/snippets/20261223_private_journal_images.sql");
runSqlFile("retro", "supabase/snippets/20261223_retro.sql");
runSqlFile("fixtures", "supabase/local/fixtures.sql");

const check = spawnSync(
  docker,
  ["exec", "supabase_db_aitravel", "psql", "-tAc", "select 'users='||count(*) from public.users; select 'notes='||count(*) from public.travel_note; select 'images='||count(*) from public.travel_note_image;"],
  { cwd: ROOT, encoding: "utf8", timeout: 30_000 },
);
console.log((check.stdout || "").trim());

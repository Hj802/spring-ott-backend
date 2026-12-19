#!/usr/bin/env bash
# EXPLAIN ANALYZE of the work list SQL on the same seed data as run_list_baseline.sh.
# The statements mirror what Hibernate generated in the integration tests (LIMIT offset, size+1).
# Run it when no measurement is in progress. Output: loadtest/results/explain-<timestamp>-<id>.txt
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

source loadtest/lib/containers.sh
mkdir -p loadtest/results
OUT=$(mktemp "loadtest/results/explain-$(date -u +%Y%m%dT%H%M%SZ)-XXXXXX")
trap remove_containers EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
start_database

# Same DDL Flyway applies; the hash is a placeholder because nobody logs in here.
sql < src/main/resources/db/migration/V1__create_core_schema.sql
python3 loadtest/seed/generate_catalog.py '$2b$10$placeholderplaceholderplaceholderplaceholderplace' \
  | sql >/dev/null

SELECT="SELECT w.id, w.title, w.poster_key, w.kind FROM works w WHERE w.status = 'PUBLISHED'"
ORDER="ORDER BY w.release_date DESC, w.id DESC"
{
  echo "# $(date -u +%FT%TZ), commit $(git rev-parse HEAD 2>/dev/null || echo unavailable), $MYSQL_IMAGE"
  sql -e "SELECT status, COUNT(*) FROM works GROUP BY status; SELECT COUNT(*) AS links FROM work_genres;"
  for name in home genre search home_last_page; do
    case $name in
      home) query="$SELECT $ORDER LIMIT 0, 21" ;;
      genre) query="$SELECT AND EXISTS (SELECT 1 FROM work_genres wg WHERE wg.work_id = w.id AND wg.genre_id = 7) $ORDER LIMIT 0, 21" ;;
      search) query="$SELECT AND w.title LIKE '%달%' ESCAPE '!' $ORDER LIMIT 0, 21" ;;
      home_last_page) query="$SELECT $ORDER LIMIT 4480, 21" ;;
    esac
    echo
    echo "## $name"
    echo "$query"
    sql -e "$query" >/dev/null   # warm the buffer pool once, as the load test does
    sql -e "EXPLAIN ANALYZE $query\\G" | sed -n '/EXPLAIN:/,$p'
  done
} > "$OUT"
mv "$OUT" "$OUT.txt"
echo "$OUT.txt"

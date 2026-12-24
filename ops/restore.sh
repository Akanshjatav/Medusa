#!/usr/bin/env bash
# Loads a backup from ops/backup.sh into a new, empty database. It refuses a database that already
# has tables, so it can never overwrite live data. See ops/RECOVERY.md.
#
#   ops/restore.sh backups/medusa-20261224T021500Z.dump
#
# Settings, all from the environment:
#   PGHOST, PGPORT, PGUSER, PGPASSWORD, PGDATABASE  the database to load into; create it first
#   MEDUSA_PG_CONTAINER  run pg_restore and psql inside this Docker container instead of locally
set -euo pipefail

file="${1:-}"
if [ -z "$file" ] || [ ! -f "$file" ]; then
  echo "Usage: ops/restore.sh <backup file>" >&2
  exit 2
fi
database="${PGDATABASE:-medusa_db}"

pg() {
  local tool="$1"; shift
  if [ -n "${MEDUSA_PG_CONTAINER:-}" ]; then
    docker exec -i -e PGPASSWORD="${PGPASSWORD:-}" "$MEDUSA_PG_CONTAINER" \
      "$tool" -U "${PGUSER:-medusa}" -d "$database" "$@"
  else
    "$tool" -d "$database" "$@"
  fi
}

# Read the whole file's table of contents first: a damaged or wrong file stops here.
if ! pg pg_restore --list < "$file" > /dev/null; then
  echo "$file is not a backup pg_restore can read. Nothing was changed." >&2
  exit 1
fi

tables=$(pg psql -At -c "select count(*) from pg_tables where schemaname not in ('pg_catalog', 'information_schema')")
if [ "$tables" != "0" ]; then
  echo "$database already has $tables tables. Restore only into a new, empty database. Nothing was changed." >&2
  exit 1
fi

# One transaction: either all of it is loaded, or nothing.
pg pg_restore --no-owner --no-privileges --exit-on-error --single-transaction < "$file"

migrations=$(pg psql -At -c "select count(*) from flyway_schema_history_core where success")
echo "Restored $file into $database ($migrations core migrations)."
echo "Next: start MEDUSA on it with the same MEDUSA_WEBHOOK_KEY and MEDUSA_TRANSFER_KEY, then open System health."

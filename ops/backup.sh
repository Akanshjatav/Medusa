#!/usr/bin/env bash
# Backs up the MEDUSA database to a compressed, timestamped file and keeps the newest ones.
# See ops/RECOVERY.md. Run it every night, for example from cron:
#   15 2 * * *  /opt/medusa/ops/backup.sh >> /var/log/medusa-backup.log 2>&1
#
# Settings, all from the environment:
#   PGHOST, PGPORT, PGUSER, PGPASSWORD, PGDATABASE  where the database is (standard PostgreSQL names)
#   MEDUSA_BACKUP_DIR    folder for the files, default ./backups
#   MEDUSA_BACKUP_KEEP   how many files to keep, default 14
#   MEDUSA_PG_CONTAINER  run pg_dump and psql inside this Docker container instead of locally,
#                        for a database in Docker without PostgreSQL tools on the host
set -euo pipefail

dir="${MEDUSA_BACKUP_DIR:-./backups}"
keep="${MEDUSA_BACKUP_KEEP:-14}"
database="${PGDATABASE:-medusa_db}"
case "$keep" in '' | *[!0-9]* | 0) echo "MEDUSA_BACKUP_KEEP must be a whole number above 0" >&2; exit 2 ;; esac

pg() {
  local tool="$1"; shift
  if [ -n "${MEDUSA_PG_CONTAINER:-}" ]; then
    # Inside the container the database is local to it.
    docker exec -i -e PGPASSWORD="${PGPASSWORD:-}" "$MEDUSA_PG_CONTAINER" \
      "$tool" -U "${PGUSER:-medusa}" -d "$database" "$@"
  else
    "$tool" -d "$database" "$@"
  fi
}

mkdir -p "$dir"
name="medusa-$(date -u +%Y%m%dT%H%M%SZ).dump"
partial="$dir/.$name.partial"
trap 'rm -f "$partial"' EXIT

# The custom format is compressed and lets pg_restore check the file before anything is loaded.
pg pg_dump --format=custom --compress=6 --no-owner --no-privileges > "$partial"
size=$(wc -c < "$partial" | tr -d ' ')
if [ "$size" -lt 1024 ]; then
  echo "The dump is only $size bytes; something went wrong. Nothing was kept." >&2
  exit 1
fi
mv "$partial" "$dir/$name"
trap - EXIT

# Tell the System health page. A failure here does not undo the backup.
host_name=$(hostname 2>/dev/null || echo unknown)
pg psql -v ON_ERROR_STOP=1 -q -v file="$name" -v size="$size" -v host="$host_name" <<'SQL' \
  || echo "Backed up, but could not record it in backup_runs." >&2
insert into backup_runs (file_name, size_bytes, host) values (:'file', :'size', :'host');
SQL

# Keep the newest files, delete the rest. Only files this script made match the pattern.
ls -1 "$dir"/medusa-*.dump 2>/dev/null | sort -r | tail -n +"$((keep + 1))" | while read -r old; do
  rm -f -- "$old"
done

echo "Backed up $database to $dir/$name ($size bytes)."

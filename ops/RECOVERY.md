# Backups and recovery

How to back up a MEDUSA installation, check the backups, and bring it back after a failure.

## What to keep safe

A backup of the database alone is not enough. Keep these somewhere other than the server, for
example in a password manager:

| What | Why |
| --- | --- |
| Database backups (`medusa-*.dump`) | All business data, users, settings and the audit log. |
| `MEDUSA_WEBHOOK_KEY` | Webhook secrets are stored encrypted with it. A restored copy without the same key can't send webhooks, and each webhook's secret then has to be set again. |
| `MEDUSA_TRANSFER_KEY` | Signs configuration packages. Packages exported before can't be imported with another key. |
| The JWT key file (`MEDUSA_JWT_PRIVATE_KEY_FILE`) | Without it everyone has to sign in again. That's harmless, so a new key is fine too. |
| Database user and password, `MEDUSA_INSTANCE_ID`, `MEDUSA_PUBLIC_BASE_URL` | Needed to start the restored copy. |

## Backing up

`ops/backup.sh` writes a compressed, timestamped dump and keeps the newest 14. It needs `pg_dump`
and `psql` (version 18), or Docker with the database in a container.

```
export PGHOST=localhost PGPORT=5432 PGUSER=medusa PGPASSWORD=... PGDATABASE=medusa_db
export MEDUSA_BACKUP_DIR=/var/backups/medusa
ops/backup.sh
```

If the database runs in Docker and the host has no PostgreSQL tools, also set
`MEDUSA_PG_CONTAINER` to the container's name (with the compose file: `medusa-postgres-1`).
`MEDUSA_BACKUP_KEEP` changes how many files are kept.

Run it every night. On Linux, with cron:

```
15 2 * * *  /opt/medusa/ops/backup.sh >> /var/log/medusa-backup.log 2>&1
```

On Windows, use Task Scheduler with Git Bash: program `C:\Program Files\Git\bin\bash.exe`,
arguments `-lc "/c/medusa/ops/backup.sh"`, with the settings above as user environment variables.

Each backup is recorded in the database, and **System health** under Administration shows how old
the newest one is. It turns amber after 26 hours and red after 7 days. Monitoring tools can read the
same from the `medusa_backup_age_seconds` metric.

Copy the backup folder off the server too (another disk, another machine or cloud storage). A
backup on the same disk is lost with that disk.

## Restoring

`ops/restore.sh` loads a backup into a **new, empty** database. It refuses a database that already
has tables, and it checks the whole file before it changes anything. The load is one transaction,
so it either finishes or leaves the database empty.

1. Stop MEDUSA, so nothing writes to the old database.
2. Create an empty database:
   ```
   createdb -U medusa medusa_restored
   ```
3. Load the backup:
   ```
   PGDATABASE=medusa_restored ops/restore.sh /var/backups/medusa/medusa-20261224T021500Z.dump
   ```
4. Start MEDUSA with `MEDUSA_DB_URL` pointing at the new database, and the **same**
   `MEDUSA_WEBHOOK_KEY` and `MEDUSA_TRANSFER_KEY` as before.
5. Check it:
   - Open **System health**. Everything should be green or amber. A late backup is expected.
   - Open **Stock check** in Inventory and run it. It should find no differences.
   - Look at a few recent documents you know.
6. When it's right, keep the old database for a while before you drop it.

Anything after the backup was taken is lost. Events and webhook deliveries that were waiting at
that moment are sent once MEDUSA starts. Receivers should use the event ID to ignore repeats.

## Practising

Try a restore every few months, so you know the backups work before you need them. Load the newest
backup into a separate database on another port or machine, start a second MEDUSA on it with a
different `MEDUSA_SERVER_PORT` and `MEDUSA_MANAGEMENT_PORT`, run the checks above, then delete it.

## Health and metrics

- `/actuator/health` on the main port says `UP` or `DOWN` and nothing else. Use it in load
  balancers.
- `/livez` and `/readyz` on the main port are for orchestrators such as Kubernetes. Readiness
  fails while the database can't be reached.
- The management port (`MEDUSA_MANAGEMENT_PORT`, default 9091) listens on 127.0.0.1 only and
  has no login:
  - `/actuator/health` shows every check in detail.
  - `/actuator/prometheus` has the metrics in Prometheus format: requests by endpoint and their
    times, database connections, memory, failed logins (`medusa_logins_failed_total`), events
    (`medusa_events_deliveries`), webhooks (`medusa_webhooks_deliveries`) and backup age.

  Run the monitoring agent on the same machine. Never expose this port on the internet.
  `MEDUSA_MANAGEMENT_ADDRESS` changes where it listens, for example to a private network
  address.

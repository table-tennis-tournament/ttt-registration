#!/usr/bin/env bash
# Runs backup.sh every BACKUP_INTERVAL_SECONDS (default: 5 hours).
# deploy.sh additionally runs a backup right before every update.
set -uo pipefail

interval="${BACKUP_INTERVAL_SECONDS:-18000}"
echo "Backup scheduler started: one backup every ${interval}s"

while true; do
  sleep "$interval"
  /usr/local/bin/backup.sh || echo "Backup failed, see output above" >&2
done

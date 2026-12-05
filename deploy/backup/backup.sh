#!/usr/bin/env bash
# Dumps the database, gzips it, uploads it with rclone, deletes old uploads
# and reports the result to healthchecks.io (if HEALTHCHECK_URL is set).
set -euo pipefail

: "${MARIADB_ROOT_PASSWORD:?MARIADB_ROOT_PASSWORD is not set}"
: "${MARIADB_DATABASE:?MARIADB_DATABASE is not set}"
db_host="${DB_HOST:-db}"
remote="${BACKUP_REMOTE:-gdrive:ttt-backups}"
retention="${BACKUP_RETENTION:-30d}"
healthcheck_url="${HEALTHCHECK_URL:-}"

report() {
  if [[ -n "$healthcheck_url" ]]; then
    curl -fsS -m 10 --retry 3 -o /dev/null "${healthcheck_url}$1" || echo "Could not reach healthchecks.io" >&2
  fi
}

file="/tmp/ttt-$(date -u +%Y-%m-%dT%H-%M-%SZ).sql.gz"
trap 'rm -f "$file"' EXIT

# Note: `set -e` does not apply inside a function called from `if`, hence the explicit `|| return 1`
backup() {
  echo "Dumping database '${MARIADB_DATABASE}'..."
  MYSQL_PWD="$MARIADB_ROOT_PASSWORD" mariadb-dump \
    --host="$db_host" --user=root \
    --single-transaction --routines --triggers --events \
    "$MARIADB_DATABASE" | gzip > "$file" || return 1

  # mariadb-dump writes this line last; without it the dump is incomplete
  if ! gzip -dc "$file" | tail -n 1 | grep -q "Dump completed"; then
    echo "Dump is incomplete" >&2
    return 1
  fi

  echo "Uploading $(basename "$file") ($(du -h "$file" | cut -f1)) to ${remote}..."
  rclone copyto "$file" "${remote}/$(basename "$file")" || return 1

  echo "Deleting uploads older than ${retention}..."
  rclone delete "$remote" --min-age "$retention" || return 1
}

report /start
if backup; then
  echo "Backup finished"
  report ""
else
  echo "Backup FAILED" >&2
  report /fail
  exit 1
fi

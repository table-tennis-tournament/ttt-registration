#!/usr/bin/env bash
# Restores a database backup. REPLACES all current data.
#   ./restore.sh --list                         list backups on Google Drive
#   ./restore.sh ttt-2026-12-05T15-00-00Z.sql.gz  restore a local file, or download it from Google Drive first
set -euo pipefail
cd "$(dirname "$0")"

remote="$(grep '^BACKUP_REMOTE=' .env | cut -d= -f2-)"
remote="${remote:-gdrive:ttt-backups}"

if [[ "${1:-}" == "--list" ]]; then
  docker compose exec -T backup rclone lsl "$remote" < /dev/null | sort -k2,3
  exit 0
fi

file="${1:?Usage: ./restore.sh --list | ./restore.sh <backup-file.sql.gz>}"
if [[ ! -f "$file" ]]; then
  echo "Downloading $file from $remote..."
  docker compose exec -T backup rclone cat "$remote/$(basename "$file")" < /dev/null > "$file" \
    || { rm -f "$file"; echo "Download failed - check the name with ./restore.sh --list" >&2; exit 1; }
fi
gzip -t "$file"

read -r -p "This REPLACES all data in the database with $file. Type 'restore' to continue: " answer || answer=""
[[ "$answer" == "restore" ]] || { echo "Aborted"; exit 1; }

echo "Stopping the app..."
docker compose stop app
echo "Importing $file..."
gzip -dc "$file" | docker compose exec -T db sh -c 'MYSQL_PWD="$MARIADB_ROOT_PASSWORD" exec mariadb -uroot "$MARIADB_DATABASE"'
echo "Starting the app..."
docker compose start app
echo "Restore finished"

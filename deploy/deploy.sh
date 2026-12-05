#!/usr/bin/env bash
# Deploys (or updates to) a release.
#   ./deploy.sh          start/update with APP_VERSION from .env
#   ./deploy.sh 1.2.0    set APP_VERSION=1.2.0 in .env, back up the database, then update
# Set SKIP_BACKUP=1 to update without the backup beforehand (not recommended).
set -euo pipefail
cd "$(dirname "$0")"

[[ -f .env ]] || { echo "Missing .env - run: cp .env.example .env and fill it in" >&2; exit 1; }
[[ -f rclone/rclone.conf ]] || echo "WARNING: rclone/rclone.conf missing - backups cannot be uploaded (see README)" >&2

version="$(grep '^APP_VERSION=' .env | cut -d= -f2)"
if [[ $# -ge 1 ]]; then
  version="${1#v}"
  [[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "Version must look like 1.2.0, got '$1'" >&2; exit 1; }
fi
# Shell variables override .env in docker compose; .env is only updated once the pull succeeded
export APP_VERSION="$version"
echo "Deploying version ${APP_VERSION}"

if [[ "${SKIP_BACKUP:-0}" != "1" && -n "$(docker compose ps -q --status running backup)" ]]; then
  echo "Backing up the database before the update..."
  docker compose exec -T backup backup.sh
fi

docker compose pull db app caddy
sed -i "s/^APP_VERSION=.*/APP_VERSION=${APP_VERSION}/" .env
docker compose build --pull backup
docker compose up -d --remove-orphans

echo "Waiting for the app to become healthy..."
for _ in $(seq 1 36); do
  status="$(docker inspect --format '{{.State.Health.Status}}' "$(docker compose ps -q app)" 2>/dev/null || true)"
  if [[ "$status" == "healthy" ]]; then
    docker image prune -f > /dev/null
    docker compose ps
    echo "Deployment finished"
    exit 0
  fi
  sleep 5
done

echo "App did not become healthy within 3 minutes. Check: docker compose logs app" >&2
exit 1

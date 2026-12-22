#!/usr/bin/env bash
# Dumps the database into backups/ and prints the name of the file. Dumps older than BACKUP_DAYS days
# (14 if not set) are deleted. docs/ops/deployment.md describes the daily cron job and how to restore.
#   ./backup.sh
set -euo pipefail
umask 077
cd "$(dirname "$0")"

mkdir -p backups
file=backups/topic_matching-$(date +%Y%m%d-%H%M%S).sql.gz
trap 'rm -f "$file.part"' EXIT

# Only a complete dump gets the final name
docker compose exec -T mysql sh -c \
  'MYSQL_PWD=$MYSQL_ROOT_PASSWORD exec mysqldump --user=root --single-transaction --skip-dump-date topic_matching' \
  | gzip > "$file.part"
mv "$file.part" "$file"

find backups -name 'topic_matching-*.sql.gz' -mtime +"${BACKUP_DAYS:-14}" -delete
echo "$file"

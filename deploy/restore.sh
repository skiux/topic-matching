#!/usr/bin/env bash
# Replaces the whole database with a dump made by backup.sh:
#   ./restore.sh backups/<name>.sql.gz
set -euo pipefail

file=$(realpath "${1:?usage: ./restore.sh backups/<name>.sql.gz}")
cd "$(dirname "$0")"
gzip --test "$file"

read -rp "This replaces all present data with $(basename "$file"). Type yes to continue: " answer
[[ $answer == yes ]] || exit 1

docker compose stop backend
docker compose up --detach --wait mysql
# The database is created again, because tables that are newer than the dump would get in the way of the migrations
{
  echo "DROP DATABASE IF EXISTS topic_matching; CREATE DATABASE topic_matching; USE topic_matching;"
  gunzip -c "$file"
} | docker compose exec -T mysql sh -c \
  'MYSQL_PWD=$MYSQL_ROOT_PASSWORD exec mysql --user=root --default-character-set=utf8mb4'
docker compose up --detach --wait backend

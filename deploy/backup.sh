#!/usr/bin/env bash
# Copia del database compressa, una al giorno, conservata 14 giorni:
#   crontab -e  →  30 3 * * * /home/formaai/ai-fitness-coach/deploy/backup.sh
# Ripristino:  gunzip -c FILE.sql.gz | docker compose exec -T db psql -U fitness -d fitness
set -euo pipefail
cd "$(dirname "$0")"
DIR="${BACKUP_DIR:-$HOME/backups}"
mkdir -p "$DIR"
chmod 700 "$DIR"
FILE="$DIR/formaai-$(date +%F).sql.gz"
docker compose exec -T db pg_dump -U fitness -d fitness --clean --if-exists | gzip > "$FILE.tmp"
mv "$FILE.tmp" "$FILE"
find "$DIR" -name 'formaai-*.sql.gz' -mtime +14 -delete
echo "Backup: $FILE ($(du -h "$FILE" | cut -f1))"

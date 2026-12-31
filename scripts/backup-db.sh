#!/usr/bin/env bash
# Backup do SQL Server do docker-compose.prod.yml: backup completo com CHECKSUM, conferido (RESTORE VERIFYONLY)
# e apagado depois de RETENCAO_DIAS. Rode no servidor, na pasta do projeto. Agende no cron, ex. todo dia as 3h:
#   0 3 * * * cd /opt/app && ./scripts/backup-db.sh >> /var/log/app-backup.log 2>&1
#
# Antes da primeira vez: mkdir -p backups && sudo chown 10001 backups   (o SQL Server roda como usuario 10001)
# IMPORTANTE: copie a pasta backups/ para FORA do servidor (outro disco, Azure Blob, S3...). Backup que mora no
# mesmo disco do banco some junto com ele.
#
# Restaurar (com a API parada):
#   docker compose -f docker-compose.prod.yml stop backend
#   docker compose -f docker-compose.prod.yml exec db bash -c \
#     'SQLCMDPASSWORD="$MSSQL_SA_PASSWORD" /opt/mssql-tools18/bin/sqlcmd -C -S localhost -U sa -b -Q \
#      "RESTORE DATABASE [appdb] FROM DISK=N'"'"'/var/opt/mssql/backups/ARQUIVO.bak'"'"' WITH REPLACE, CHECKSUM"'
#   docker compose -f docker-compose.prod.yml start backend
set -euo pipefail

COMPOSE_FILE="${COMPOSE_FILE:-docker-compose.prod.yml}"
DB_NAME="${DB_NAME:-appdb}"
RETENCAO_DIAS="${RETENCAO_DIAS:-14}"
PASTA_HOST="${PASTA_HOST:-backups}"

[[ "$DB_NAME" =~ ^[A-Za-z0-9_]+$ ]] || { echo "DB_NAME invalido: $DB_NAME" >&2; exit 1; }
[[ "$RETENCAO_DIAS" =~ ^[0-9]+$ ]] || { echo "RETENCAO_DIAS invalido: $RETENCAO_DIAS" >&2; exit 1; }

arquivo="${DB_NAME}-$(date -u +%Y%m%dT%H%M%SZ).bak"
destino="/var/opt/mssql/backups/${arquivo}"

# A senha do sa nunca aparece na linha de comando do servidor: vem da variavel do proprio conteiner.
sql() {
  docker compose -f "$COMPOSE_FILE" exec -T db bash -c \
    'SQLCMDPASSWORD="$MSSQL_SA_PASSWORD" /opt/mssql-tools18/bin/sqlcmd -C -S localhost -U sa -b -Q "$1"' _ "$1"
}

echo "$(date -u +%FT%TZ) backup de ${DB_NAME} -> ${PASTA_HOST}/${arquivo}"
sql "BACKUP DATABASE [${DB_NAME}] TO DISK = N'${destino}' WITH CHECKSUM, INIT, NAME = N'${arquivo}'"
sql "RESTORE VERIFYONLY FROM DISK = N'${destino}' WITH CHECKSUM"

find "$PASTA_HOST" -maxdepth 1 -name "${DB_NAME}-*.bak" -type f -mtime "+${RETENCAO_DIAS}" -print -delete
echo "$(date -u +%FT%TZ) ok"

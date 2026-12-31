#!/usr/bin/env bash
# Aplica os scripts de database/scripts em ordem, uma unica vez cada, validando checksum.
# Uso (dentro do container de migracao): ./apply.sh
# Variaveis: DB_HOST, DB_NAME, DB_USER, DB_PASSWORD, APP_DB_USER, APP_DB_PASSWORD, DB_TRUST_SERVER_CERT
#
# Regras:
#  - Script ja aplicado com o MESMO checksum  -> ignorado.
#  - Script ja aplicado com checksum DIFERENTE -> ERRO (alguem editou um script publicado; crie um novo).
#  - Script novo -> executado numa TRANSACAO junto com o registro em schema_version: ou entra inteiro, ou nada
#    (um erro no meio nao deixa o banco meio migrado). Script que nao pode rodar em transacao (ex.: ALTER DATABASE)
#    declara isso com a linha "-- sem-transacao" no cabecalho.
set -euo pipefail

DB_HOST="${DB_HOST:-db}"
DB_NAME="${DB_NAME:-appdb}"
DB_USER="${DB_USER:-sa}"
: "${DB_PASSWORD:?DB_PASSWORD e obrigatorio}"
# A senha vai por variavel de ambiente (SQLCMDPASSWORD), nunca na linha de comando (apareceria no "ps").
export SQLCMDPASSWORD="$DB_PASSWORD"
unset DB_PASSWORD

# Certificado do SQL Server: so confie em certificado autoassinado no ambiente local (DB_TRUST_SERVER_CERT=true).
TRUST=()
if [ "${DB_TRUST_SERVER_CERT:-false}" = "true" ]; then
  TRUST=(-C)
fi

SCRIPTS_DIR="$(cd "$(dirname "$0")/scripts" && pwd)"
SQLCMD="/opt/mssql-tools18/bin/sqlcmd"
# -I = QUOTED_IDENTIFIER ON (obrigatorio para indices filtrados; o sqlcmd o desliga por padrao).
run()   { "$SQLCMD" "${TRUST[@]}" -I -b -S "$DB_HOST" -U "$DB_USER" "$@"; }
query() { run -d "$DB_NAME" -h -1 -W -Q "SET NOCOUNT ON; $1" | tr -d '\r' | head -n1; }

echo "Aguardando SQL Server em $DB_HOST..."
for _ in $(seq 1 60); do run -Q "SELECT 1" >/dev/null 2>&1 && break; sleep 2; done
run -Q "SELECT 1" >/dev/null

run -Q "IF DB_ID(N'$DB_NAME') IS NULL CREATE DATABASE [$DB_NAME];"

TMP="$(mktemp)"
trap 'rm -f "$TMP"' EXIT

for file in $(ls "$SCRIPTS_DIR"/*.sql | sort); do
  name="$(basename "$file")"
  sum="$(sha256sum "$file" | cut -d' ' -f1)"

  # 000 cria a propria tabela de controle; e idempotente, entao sempre roda.
  if [ "$name" = "000_schema_control.sql" ]; then
    run -d "$DB_NAME" -i "$file"
    query "IF NOT EXISTS (SELECT 1 FROM dbo.schema_version WHERE script='$name') INSERT INTO dbo.schema_version(script,checksum) VALUES('$name','$sum');" >/dev/null || true
    continue
  fi

  applied="$(query "SELECT checksum FROM dbo.schema_version WHERE script='$name'" || true)"
  if [ -n "$applied" ]; then
    if [ "$applied" != "$sum" ]; then
      echo "ERRO: $name foi alterado depois de aplicado (checksum diverge). Nao edite scripts publicados; crie um novo." >&2
      exit 1
    fi
    echo "= $name (ja aplicado)"
    continue
  fi

  echo "+ aplicando $name"
  if grep -qiE '^--[[:space:]]*sem-transacao' "$file"; then
    run -d "$DB_NAME" -i "$file"
    query "INSERT INTO dbo.schema_version(script,checksum) VALUES('$name','$sum');" >/dev/null
  else
    {
      echo "SET XACT_ABORT ON;"
      echo "BEGIN TRANSACTION;"
      cat "$file"
      echo ""
      echo "INSERT INTO dbo.schema_version(script,checksum) VALUES('$name','$sum');"
      echo "COMMIT TRANSACTION;"
    } > "$TMP"
    run -d "$DB_NAME" -i "$TMP"
  fi
done

# Usuario de runtime da aplicacao (permissoes minimas). Usuario e senha chegam ao grants.sql como variaveis de
# ambiente (o sqlcmd as le como $(VAR)), nao pela linha de comando. A senha e validada contra um conjunto seguro de
# caracteres, pois e interpolada no SQL.
: "${APP_DB_USER:?APP_DB_USER e obrigatorio (usuario de runtime, ex.: app_runtime)}"
: "${APP_DB_PASSWORD:?APP_DB_PASSWORD e obrigatorio}"
[[ "$APP_DB_USER" =~ ^[A-Za-z_][A-Za-z0-9_]{2,63}$ ]] || { echo "APP_DB_USER invalido" >&2; exit 1; }
[[ "$APP_DB_PASSWORD" =~ ^[A-Za-z0-9@#%^*_+=.!-]{12,128}$ ]] || {
  echo "APP_DB_PASSWORD invalida: use 12+ caracteres entre letras, numeros e @#%^*_+=.!-" >&2; exit 1; }
# Politica do SQL Server: 3 das 4 classes (maiuscula, minuscula, numero, simbolo).
classes=0
[[ "$APP_DB_PASSWORD" =~ [A-Z] ]] && classes=$((classes + 1))
[[ "$APP_DB_PASSWORD" =~ [a-z] ]] && classes=$((classes + 1))
[[ "$APP_DB_PASSWORD" =~ [0-9] ]] && classes=$((classes + 1))
[[ "$APP_DB_PASSWORD" =~ [@#%^*_+=.!-] ]] && classes=$((classes + 1))
[ "$classes" -ge 3 ] || {
  echo "APP_DB_PASSWORD fraca: precisa misturar 3 de 4 tipos (maiuscula, minuscula, numero, simbolo @#%^*_+=.!-)" >&2; exit 1; }
[ "$APP_DB_USER" != "$DB_USER" ] || { echo "APP_DB_USER nao pode ser o mesmo usuario administrativo" >&2; exit 1; }

echo "* aplicando permissoes do usuario $APP_DB_USER"
export APP_DB_USER APP_DB_PASSWORD
run -d "$DB_NAME" -i "$(dirname "$0")/post/grants.sql"
echo "Banco em dia."

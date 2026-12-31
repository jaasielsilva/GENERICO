#!/usr/bin/env bash
# Renomeia a casca para um produto novo (Linux/macOS/Git Bash). Equivalente ao init-project.ps1.
# Uso: bash scripts/init-project.sh --package br.com.minhaempresa.produto --artifact produto --nome "Meu Produto"
set -euo pipefail

usage() { echo "Uso: $0 --package br.com.empresa.produto --artifact produto --nome \"Nome do Produto\"" >&2; exit 1; }
PACKAGE=""; ARTIFACT=""; NOME=""
while [ $# -gt 0 ]; do
  case "$1" in
    --package) PACKAGE="${2:-}"; shift 2 ;;
    --artifact) ARTIFACT="${2:-}"; shift 2 ;;
    --nome) NOME="${2:-}"; shift 2 ;;
    *) usage ;;
  esac
done
[[ "$PACKAGE" =~ ^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$ ]] || { echo "--package invalido" >&2; usage; }
[[ "$ARTIFACT" =~ ^[a-z][a-z0-9-]*$ ]] || { echo "--artifact invalido" >&2; usage; }
[[ -n "$NOME" && "$NOME" =~ ^[[:alnum:][:space:]._-]{2,60}$ ]] || { echo "--nome invalido (2 a 60 letras, numeros, espaco, . _ -)" >&2; usage; }

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
BACKEND="$ROOT/backend"
OLD_PACKAGE="com.example.app"
[ -d "$BACKEND/src/main/java/com/example/app" ] || { echo "Pacote $OLD_PACKAGE nao encontrado: a casca ja foi inicializada?" >&2; exit 1; }
[ "$PACKAGE" != "$OLD_PACKAGE" ] || { echo "Escolha um pacote diferente do padrao." >&2; exit 1; }
GROUP_ID="${PACKAGE%.*}"
NEW_PATH="${PACKAGE//.//}"

# 1) Move main e test para o novo pacote
for area in main test; do
  base="$BACKEND/src/$area/java"
  [ -d "$base/com/example/app" ] || continue
  mkdir -p "$base/$(dirname "$NEW_PATH")"
  mv "$base/com/example/app" "$base/$NEW_PATH"
  rmdir "$base/com/example" 2>/dev/null || true
  rmdir "$base/com" 2>/dev/null || true
done

# 2) package/import nos .java
find "$BACKEND/src" -name '*.java' -print0 | xargs -0 sed -i.bak "s/com\.example\.app/$PACKAGE/g"
find "$BACKEND/src" -name '*.java.bak' -delete

# 3) pom.xml: groupId, artifactId e name do projeto (nao do parent)
python3 - "$BACKEND/pom.xml" "$GROUP_ID" "$ARTIFACT" <<'PY'
import re, sys
path, group, artifact = sys.argv[1:4]
s = open(path, encoding='utf-8').read()
s, n = re.subn(r'(</parent>\s*<groupId>)[^<]+(</groupId>\s*<artifactId>)[^<]+(</artifactId>\s*<version>[^<]+</version>\s*<name>)[^<]+',
               lambda m: m.group(1) + group + m.group(2) + artifact + m.group(3) + artifact, s, count=1)
if n != 1:
    sys.exit("Nao achei groupId/artifactId/name do projeto no pom.xml")
open(path, 'w', encoding='utf-8').write(s)
PY

# 4) Nome do produto no frontend, no emissor do MFA e no remetente padrao
sed -i.bak "s/name: 'Casca Genérica'/name: '$NOME'/" "$ROOT/frontend/src/app/core/config/app-config.ts"
sed -i.bak "s#<title>Casca Generica</title>#<title>$NOME</title>#" "$ROOT/frontend/src/index.html"
sed -i.bak "s/\${MFA_ISSUER:Casca Generica}/\${MFA_ISSUER:$NOME}/" "$BACKEND/src/main/resources/application.yml"
find "$ROOT/frontend/src" "$BACKEND/src/main/resources" -name '*.bak' -delete

echo "Pronto. Pacote: $PACKAGE | groupId: $GROUP_ID | artifactId: $ARTIFACT | nome: $NOME"
echo "Proximos passos: cd backend && ./mvnw verify | preencha CLAUDE.md e docs/product/PRD.md | apague o modulo nota/ (e crie um script que remove a tabela)"

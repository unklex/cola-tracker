#!/usr/bin/env bash
# Деплой того, что сейчас в checkout: сборка образа с тегом коммита, предыдущий
# остаётся как :prev, перезапуск, ожидание healthy, проверка /health. От root:
#
#   sudo bash backend/deploy/deploy.sh
#
# На lyon его запускает автодеплой (unklex/lyon-ops) после fast-forward checkout'а
# (apps.d/cola-tracker.conf: DEPLOY_CMD=backend/deploy/deploy.sh). Скрипт не делает
# git pull и вообще не запускает git: checkout принадлежит пользователю deploy.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."   # папка backend
REPO_ROOT=..

SERVICE=colatracker
IMAGE=colatracker
HEALTH_TIMEOUT_S=90
DATA_UID=10001   # пользователь cola в Dockerfile

log() { printf '[deploy %s] %s\n' "$(date -u +%H:%M:%S)" "$*"; }

# Коммит из файлов .git, без запуска git
head_sha() {
  local head ref sha=""
  head=$(<"$REPO_ROOT/.git/HEAD")
  if [[ $head == "ref: "* ]]; then
    ref=${head#ref: }
    if [[ -f $REPO_ROOT/.git/$ref ]]; then
      sha=$(<"$REPO_ROOT/.git/$ref")
    elif [[ -f $REPO_ROOT/.git/packed-refs ]]; then
      sha=$(awk -v r="$ref" '$2 == r { print $1; exit }' "$REPO_ROOT/.git/packed-refs")
    fi
  else
    sha=$head
  fi
  [[ $sha =~ ^[0-9a-f]{40}$ ]] || return 1
  printf '%s' "$sha"
}

GIT_SHA=${AUTODEPLOY_NEW:-$(head_sha)} || { log "не удалось прочитать коммит"; exit 1; }
SHA=${GIT_SHA:0:7}
log "деплой $SHA${AUTODEPLOY_OLD:+, был ${AUTODEPLOY_OLD:0:7}}"

# Папка данных в корне репозитория (/opt/colatracker/data — её берёт бэкап lyon):
# создаётся при первом деплое, принадлежит пользователю контейнера
mkdir -p "$REPO_ROOT/data"
chown "$DATA_UID:$DATA_UID" "$REPO_ROOT/data"
chmod 700 "$REPO_ROOT/data"

# Настройки (COLA_AUTH_TOKEN, COLA_PORT) — в .env в корне репозитория (/opt/colatracker/.env,
# тоже попадает в бэкап lyon). Без него compose берёт значения по умолчанию.
compose() {
  if [[ -f $REPO_ROOT/.env ]]; then
    docker compose --env-file "$REPO_ROOT/.env" "$@"
  else
    docker compose "$@"
  fi
}

if docker image inspect "$IMAGE:latest" >/dev/null 2>&1; then
  docker tag "$IMAGE:latest" "$IMAGE:prev"
  log "точка отката: $IMAGE:prev"
fi

log "сборка $IMAGE:$SHA"
COLA_TAG=$SHA compose build --quiet
docker tag "$IMAGE:$SHA" "$IMAGE:latest"
log "запуск"
COLA_TAG=latest compose up -d

cid=$(compose ps -q "$SERVICE")
log "жду healthy (до ${HEALTH_TIMEOUT_S} с)"
deadline=$((SECONDS + HEALTH_TIMEOUT_S))
status=""
while (( SECONDS < deadline )); do
  status=$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$cid")
  [[ $status == healthy || $status == unhealthy ]] && break
  sleep 3
done
if [[ $status != healthy ]]; then
  log "$SERVICE: $status; последние строки лога:"
  compose logs --tail=40 "$SERVICE" || true
  log "ОШИБКА. Откат: docker tag $IMAGE:prev $IMAGE:latest && COLA_TAG=latest docker compose --env-file ../.env up -d  (из backend/)"
  exit 1
fi

hostport=$(compose port "$SERVICE" 8000)
log "health: $(curl -sS --max-time 5 "http://$hostport/health" || echo недоступен)"
compose ps
log "OK: $SHA работает"

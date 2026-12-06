# Cola Tracker backend v3 (SQLite)

FastAPI + SQLite в одном контейнере. Тесты: `python -m pytest -q` (временная база).

## Где работает

lyon (`78.46.150.214`), `/opt/colatracker`, наружу — `https://cola.cdn-node.top` (nginx + Cloudflare,
конфиг — `nginx-cola.conf`). Контейнер слушает `127.0.0.1:8006`.

| Что | Где на lyon |
| --- | --- |
| код | `/opt/colatracker` (checkout пользователя `deploy`) |
| база и фото | `/opt/colatracker/data` (`cola.db`, `photos/`) |
| настройки | `/opt/colatracker/.env` (`COLA_AUTH_TOKEN`, `COLA_PORT`) |
| nginx | `/etc/nginx/conf.d/cola.conf` |

## Деплой = мёрж в main

Автодеплой lyon (unklex/lyon-ops, `apps.d/cola-tracker.conf`) в течение ~2 минут после мёржа в `main`
подтягивает checkout и запускает `backend/deploy/deploy.sh`: сборка образа `colatracker:<sha>`, старый
остаётся `colatracker:prev`, ожидание healthy, проверка `/health`. Руками ничего не тянуть.

- Статус: `sudo /opt/lyon-ops/autodeploy/status.sh`, лог: `/var/log/autodeploy/cola-tracker.log`.
- Откат: revert PR на GitHub. Мгновенно: `systemctl stop autodeploy@cola-tracker.timer`, затем в
  `/opt/colatracker/backend`: `docker tag colatracker:prev colatracker:latest &&
  COLA_TAG=latest docker compose --env-file ../.env up -d`, потом revert и снова запустить таймер.

## Бэкап

Отдельного скрипта больше нет: `/opt/colatracker/data` и `.env` входят в общий бэкап lyon
(`lyon-backup`, база копируется SQLite backup API). Копии — Hetzner, `E:\lyon-backup` на ПК,
Яндекс.Диск, Storage Box (см. README lyon-ops, «Backups»).

На старом сервере (st77) бэкапы лежали на том же сервере и пропали вместе с ним — поэтому так.

Восстановление `cola.db` из бэкапа lyon:

```bash
gpg -d lyon-ГГГГММДД.tar.gz.gpg | tar -xzf - opt/colatracker/data
systemctl stop autodeploy@cola-tracker.timer
cd /opt/colatracker/backend && docker compose --env-file ../.env stop
cp ~/opt/colatracker/data/cola.db /opt/colatracker/data/cola.db
rm -f /opt/colatracker/data/cola.db-wal /opt/colatracker/data/cola.db-shm
chown -R 10001:10001 /opt/colatracker/data
docker compose --env-file ../.env start && systemctl start autodeploy@cola-tracker.timer
```

## Токен

Токен хранится в базе (таблица `meta`). `COLA_AUTH_TOKEN` из `.env` используется только при создании
новой базы; без него токен генерируется и печатается в лог. Приложение берёт его из `API_AUTH_TOKEN`
в `local.properties` — значения должны совпадать.

## Идемпотентность добавления

`POST /children/{id}/drink` принимает необязательный `request_id` (UUID от приложения). Повтор с тем же
ключом возвращает ту же запись и ничего не списывает второй раз — так «Повторить» в приложении безопасен
после обрыва связи. Тот же ключ для другой суммы или другого ребёнка — `409`.

## Управление

```bash
cd /opt/colatracker/backend
docker compose --env-file ../.env exec colatracker python manage.py add-child "Имя" 1250
docker compose --env-file ../.env exec colatracker python manage.py list
```

Перенос из v2 (`data.json`): `python manage.py import-json data.json` (только в пустую базу).

## Отладка

`COLA_DOCS=1` включает `/docs` и `/openapi.json` (по умолчанию выключены).

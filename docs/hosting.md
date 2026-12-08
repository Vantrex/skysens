# Hosting the backend

How the production backend runs, how it is deployed and how to get at its database. The files are in `deploy/` and
`backend/Dockerfile`. The design behind it (auth, database, rules) is in [architecture/bi.md](architecture/bi.md).

## Layout

| Part | Where | Notes |
|---|---|---|
| Public URL | `https://backend.skysens.vantrex.de` | Must equal `SKYSENS_PUBLIC_ORIGIN` and the mod's Backend URL exactly. It is part of the Mojang login hash and of every token: changing it logs everyone out and needs a mod release |
| TLS and reverse proxy | Apache on the host, `deploy/apache/skysens-backend.conf` | Let's Encrypt certificate (certbot, webroot). Port 80 only serves the ACME challenge and redirects; the API is https only. `/actuator` is denied |
| Backend | container `backend` in `deploy/compose.yaml` | Published on `127.0.0.1:8080` only. Profile `prod` |
| Database | container `db`, PostgreSQL 17, volume `skysens_db-data` | Published on `127.0.0.1:5432` only |
| Owner | a dedicated user (`skysens`) with a **rootless** Docker daemon | No password, no sudo, not in the `docker` group. A broken-out container or the account itself is not root |
| Secrets | `~/skysens/.env` of that user, mode 600 | `SKYSENS_JWT_SECRET`, `SKYSENS_DB_PASSWORD`, optional `SKYSENS_HYPIXEL_API_KEY` (collections and minions, Networth (API) view; without it those are off, the rest works); see `deploy/.env.example`. Never committed, never in tickets or logs |
| Backups | `~/backups/skysens-*.dump`, nightly, 14 days | `deploy/backup.sh` from `skysens-backup.timer`. They are on the same machine: copy them elsewhere if the data matters |

Both containers run as a non-root user with a read-only root filesystem, no capabilities, `no-new-privileges` and
memory and pid limits.

The DNS record has to be **DNS only** (not proxied) at Cloudflare: its free certificate covers one subdomain level
(`*.vantrex.de`), not a two-level name like `backend.skysens.vantrex.de`, and the server's own certificate is what clients must see.

## Client IP behind the proxy

The backend's per-IP auth rate limits use `request.getRemoteAddr()`, and the app's own profiles never trust forwarded
headers. Behind Apache every request would come from one address, so the stack sets
`SERVER_FORWARD_HEADERS_STRATEGY=native` (Tomcat's `RemoteIpValve`): the client address is then the right-most
`X-Forwarded-For` entry that is not a private address. That is safe only as long as both of these hold:

- the backend port is reachable from the host alone (`127.0.0.1:8080` in `compose.yaml`), and
- the proxy removes the client's own `X-Forwarded-For` before adding the real peer (`RequestHeader unset` in the
  vhost).

Don't set the variable anywhere else. Dev login is off in `prod`, so its loopback check is not affected.

## Database access

The database is not reachable from the network. On the server:

```bash
sudo -iu skysens
docker compose -f ~/skysens/compose.yaml exec db psql -U skysens skysens
```

From your own machine, through an SSH tunnel (IntelliJ, DataGrip and DBeaver have this built in as "SSH tunnel"):

```bash
ssh -N -L 5432:127.0.0.1:5432 <user>@<server>
# then connect to localhost:5432, database skysens, user skysens, password SKYSENS_DB_PASSWORD from ~/skysens/.env
```

### Premium players

Premium players (they may share their player scale, see
[shared-player-scale.md](architecture/shared-player-scale.md)) are rows added by hand, in `psql` as above:

```sql
INSERT INTO premium_player (player_uuid, added_at) VALUES ('<uuid with dashes>', CURRENT_TIMESTAMP);
DELETE FROM premium_player WHERE player_uuid = '<uuid with dashes>';
```

A change shows within 30 s; the player doesn't need to have logged in before.

## Deploying

`development` is the production source: every push to it that changes `backend/`, `shared/` or the Gradle files
(and the workflow itself) runs `.github/workflows/backend-image.yml`. It runs `:backend:test` (incl. the PostgreSQL
Testcontainers tests, which always run in CI), builds the jar and only then builds and pushes
`ghcr.io/vantrex/skysens-backend:latest` and `:<commit sha>`; a failing test means no push. Runs queue in order and a
running deploy is never cancelled. On the server `skysens-update.timer` runs `deploy/update.sh` every 5 minutes: it
pulls that image and restarts the backend if it changed. Flyway migrates the database at startup. Nothing in GitHub
can log in to the server.

So merging a backend PR into `development` deploys it. Changes that only touch the mod don't. To rebuild and deploy
the current `development` without a change: `gh workflow run backend-image.yml --ref development` (other refs are
ignored). After a deploy check `https://<host>/api/status` and the dashboard.

- The GHCR package must be public (GitHub → Packages → skysens-backend → Package settings), or the `skysens` user
  must `docker login ghcr.io` with a read-only token.
- Deploy the backend before releasing a mod build that needs a newer protocol.
- Until the registry image exists the server can run a locally built one: copy `backend/build/libs/backend.jar`,
  `backend/Dockerfile` and `backend/.dockerignore` to it (same layout), `docker build -t skysens-backend:local .`,
  and set `SKYSENS_IMAGE=skysens-backend:local` in `.env`. Leave `skysens-update.timer` disabled while that is set.

Rollback: set `SKYSENS_IMAGE=ghcr.io/vantrex/skysens-backend:<commit sha>` in `.env` (a sha whose run pushed an
image) and `docker compose up -d`; with a pinned sha the update timer pulls nothing new, so remove the line again
once the fix is on `development` (its deploy then replaces `:latest`). Reverting the commit on `development` also
works, it deploys the revert. A migration that already ran is not undone by either.

## Setting up a server from scratch

As root (Debian 12, Docker CE installed):

```bash
apt-get install docker-ce-rootless-extras uidmap slirp4netns certbot
adduser --disabled-password --gecos "SkySens backend" skysens && chmod 700 /home/skysens
loginctl enable-linger skysens          # its services start at boot without a login
```

As `skysens` (`XDG_RUNTIME_DIR=/run/user/$(id -u)` must be set, e.g. via `machinectl shell skysens@` or `ssh`):

```bash
dockerd-rootless-setuptool.sh install
echo 'export DOCKER_HOST=unix:///run/user/$(id -u)/docker.sock' >> ~/.bashrc
mkdir -p ~/skysens ~/backups && chmod 700 ~/backups
# copy deploy/compose.yaml, backup.sh, update.sh and systemd/ to ~/skysens, then:
cp ~/skysens/.env.example ~/skysens/.env && chmod 600 ~/skysens/.env    # fill in the secrets
docker compose -f ~/skysens/compose.yaml up -d
cp ~/skysens/systemd/* ~/.config/systemd/user/ && systemctl --user daemon-reload
systemctl --user enable --now skysens-backup.timer skysens-update.timer
```

As root again, the proxy (the `<IfModule mod_ssl.c>` block stays inactive until `ssl` is enabled, so the port-80
part can serve the challenge first):

```bash
cp skysens-backend.conf /etc/apache2/sites-available/backend.skysens.vantrex.de.conf
mkdir -p /var/www/letsencrypt && a2enmod proxy_http proxy_wstunnel headers && a2ensite backend.skysens.vantrex.de
systemctl reload apache2
certbot certonly --webroot -w /var/www/letsencrypt -d backend.skysens.vantrex.de \
  --deploy-hook "systemctl reload apache2"
a2enmod ssl && systemctl restart apache2
```

Open ports 80 and 443 in the host firewall; nothing else is needed.

The push channel (`/api/v1/push`, WebSocket, T087) goes through `mod_proxy_wstunnel` (the `ProxyPass ... ws://`
line in the config). One-time step as root on a server set up before T087:

```bash
a2enmod proxy_wstunnel
cp skysens-backend.conf /etc/apache2/sites-available/backend.skysens.vantrex.de.conf
apachectl configtest && systemctl reload apache2
```

Without it the mods fall back to fetching the patch notes on joining and every 10 minutes.

## Checks

```bash
curl -s https://backend.skysens.vantrex.de/api/status      # {"status":"ok","database":"ok",...}
curl -s -o /dev/null -w '%{http_code}\n' https://backend.skysens.vantrex.de/actuator/health    # 403
# push channel proxied: 401 without a token (a 404 or 502 means the WebSocket ProxyPass is missing)
curl -s -o /dev/null -w '%{http_code}\n' -H 'Connection: Upgrade' -H 'Upgrade: websocket' \
  -H 'Sec-WebSocket-Version: 13' -H 'Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==' \
  https://backend.skysens.vantrex.de/api/v1/push
docker compose -f ~/skysens/compose.yaml ps                 # both "healthy"
systemctl --user list-timers                                # backup (and update) timers
```

## Upkeep

- `postgres:17` and the JRE base image only change when pulled: `docker compose pull db && docker compose up -d`
  now and then for PostgreSQL minor releases; the backend image is rebuilt on every deploy.
- Restore a backup: `docker compose exec -T db pg_restore -U skysens -d skysens --clean --if-exists < file.dump`.
- Certificates renew by themselves (`certbot.timer`).

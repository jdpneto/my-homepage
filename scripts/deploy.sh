#!/usr/bin/env bash
#
# Redeploy the homepage + WebDAV stack to a Hetzner VPS.
#
# Default (safe):    pull main, rebuild app image, restart containers.
#                    All data volumes are preserved.
# --full (nuclear):  pull main, wipe pgdata/uploads/webdav_data, rebuild.
#                    Keeps caddy_data so Let's Encrypt certs are not re-issued.
#                    Destroys: blog posts, static pages, social links,
#                              site settings, uploads, WebDAV users and files.
#
# Config (override via env var or edit defaults below):
#   DEPLOY_SSH_TARGET       SSH target. Default: "davidneto@davidneto.eu"
#   DEPLOY_REMOTE_REPO      Path to repo on the VPS. Default: "~/my-homepage"
#   DEPLOY_COMPOSE_PROJECT  Compose project name (volume prefix).
#                           Default: "my-homepage" (the repo dir name).

set -euo pipefail

SSH_TARGET="${DEPLOY_SSH_TARGET:-davidneto@davidneto.eu}"
REMOTE_REPO="${DEPLOY_REMOTE_REPO:-~/my-homepage}"
COMPOSE_PROJECT="${DEPLOY_COMPOSE_PROJECT:-my-homepage}"

usage() {
    cat <<EOF
Usage: $0 [--full] [--yes]

  (default)    Safe redeploy: pull main, rebuild image, restart. Keeps data.
  --full       NUCLEAR: also wipe pgdata, uploads, webdav_data volumes.
               Caddy/LE certs (caddy_data) are preserved. Requires confirmation.
  --yes        Skip the confirmation prompt for --full.
  -h | --help  Print this help.

Target: $SSH_TARGET : $REMOTE_REPO   (compose project: $COMPOSE_PROJECT)
EOF
}

MODE=safe
ASSUME_YES=no
for arg in "$@"; do
    case "$arg" in
        --full)      MODE=full ;;
        --yes|-y)    ASSUME_YES=yes ;;
        -h|--help)   usage; exit 0 ;;
        *)           echo "unknown arg: $arg" >&2; usage; exit 2 ;;
    esac
done

if [[ "$MODE" == "full" && "$ASSUME_YES" != "yes" ]]; then
    cat >&2 <<EOF
!!! DESTRUCTIVE REDEPLOY TO $SSH_TARGET !!!

This will WIPE the following Docker volumes on the VPS:
  - ${COMPOSE_PROJECT}_pgdata       (blog posts, pages, social links, site settings, WebDAV users)
  - ${COMPOSE_PROJECT}_uploads      (site photo and other uploaded assets)
  - ${COMPOSE_PROJECT}_webdav_data  (every file any WebDAV user ever uploaded)

Preserved:
  - ${COMPOSE_PROJECT}_caddy_data   (Let's Encrypt certs — avoids LE rate limit)
  - Camera recordings on /mnt/HC_Volume_107526857 are NOT touched.

This is irreversible. Make sure you have a pg_dump or volume backup.

EOF
    read -rp "Type 'redeploy' to proceed: " confirm
    if [[ "$confirm" != "redeploy" ]]; then
        echo "aborted." >&2
        exit 1
    fi
fi

echo ">>> Deploying to $SSH_TARGET (mode: $MODE)"

ssh -T "$SSH_TARGET" \
    REMOTE_REPO="$REMOTE_REPO" \
    COMPOSE_PROJECT="$COMPOSE_PROJECT" \
    MODE="$MODE" \
    bash <<'REMOTE'
set -euo pipefail
cd "$REMOTE_REPO"

echo ">>> git fetch && reset to origin/main"
git fetch origin
git reset --hard origin/main

echo ">>> checking camera clip volume"
# The app bind-mounts /mnt/HC_Volume_107526857/cameras. The volume is mounted
# with `nofail`, so if Hetzner fails to attach it the path would silently be an
# empty directory on the root disk and clips would fill it. Refuse instead.
CAMERA_VOLUME=/mnt/HC_Volume_107526857
if ! mountpoint -q "$CAMERA_VOLUME" || [ ! -f "$CAMERA_VOLUME/cameras/volume-marker.txt" ]; then
    echo "!!! $CAMERA_VOLUME is not mounted or $CAMERA_VOLUME/cameras/volume-marker.txt is missing." >&2
    echo "!!! Refusing to deploy: camera clips would land on the root disk." >&2
    exit 1
fi

if [ "$MODE" = "full" ]; then
    echo ">>> compose down"
    docker compose down
    echo ">>> wiping data volumes (keeping caddy_data)"
    for v in "${COMPOSE_PROJECT}_pgdata" "${COMPOSE_PROJECT}_uploads" "${COMPOSE_PROJECT}_webdav_data"; do
        docker volume rm "$v" 2>/dev/null && echo "  removed $v" || echo "  $v: not present"
    done
fi

echo ">>> pulling base images (caddy, postgres)"
docker compose pull caddy postgres

echo ">>> rebuilding app image (no cache, fresh base images)"
# --pull: always fetch the latest JDK base images, otherwise the VPS keeps
# building on a stale cached base and never receives JDK security fixes.
docker compose build --pull --no-cache app

echo ">>> starting stack"
docker compose up -d

echo ">>> compose ps"
docker compose ps

echo ">>> app JVM version"
docker compose exec -T app java -version 2>&1 || true
REMOTE

echo ""
echo ">>> Waiting for app to become reachable (up to 120s)"
deadline=$(( $(date +%s) + 120 ))
last_code=000
while :; do
    last_code="$(curl -ksSI -o /dev/null -w '%{http_code}' "https://davidneto.eu/admin/login" || true)"
    # 2xx/3xx means Caddy reached the app and got a real response.
    if [[ "$last_code" =~ ^[23] ]]; then
        echo "  app reachable (got $last_code)"
        break
    fi
    if (( $(date +%s) >= deadline )); then
        echo "  timed out after 120s (last code: $last_code); continuing with checks anyway"
        echo "  recent app logs:"
        ssh -T "$SSH_TARGET" "cd $REMOTE_REPO && docker compose logs --tail=40 app" || true
        break
    fi
    sleep 3
done

echo ""
echo ">>> Post-deploy sanity checks"

check() {
    local desc="$1"; shift
    local expected="$1"; shift
    local code
    code="$(curl -ksSI -o /dev/null -w '%{http_code}' "$@" || true)"
    if [ "$code" = "$expected" ]; then
        echo "  OK    $desc ($code)"
    else
        echo "  FAIL  $desc (got $code, expected $expected)"
    fi
}

check "davidneto.eu homepage"                    "200" "https://davidneto.eu/"
check "www redirect / passthrough"               "200" "https://www.davidneto.eu/"
check "admin login page reachable"               "200" "https://davidneto.eu/admin/login"

# cloud.davidneto.eu accepts only post-quantum TLS (X25519MLKEM768, see Caddyfile);
# macOS curl (LibreSSL) can't connect, so this check speaks HTTP over an OpenSSL >= 3.5
# s_client, which also proves the PQ handshake works. Expect 401 (no credentials).
pq_openssl=""
for o in /opt/homebrew/bin/openssl /usr/local/bin/openssl openssl; do
    if command -v "$o" >/dev/null 2>&1 && "$o" list -kem-algorithms 2>/dev/null | grep -qi mlkem768; then
        pq_openssl="$o"; break
    fi
done
if [ -n "$pq_openssl" ]; then
    code="$(printf 'PROPFIND / HTTP/1.1\r\nHost: cloud.davidneto.eu\r\nDepth: 0\r\nConnection: close\r\n\r\n' \
        | "$pq_openssl" s_client -quiet -connect cloud.davidneto.eu:443 -servername cloud.davidneto.eu \
            -groups X25519MLKEM768 2>/dev/null | head -1 | awk '{print $2}')"
    if [ "$code" = "401" ]; then
        echo "  OK    cloud.davidneto.eu unauth over PQ TLS (401)"
    else
        echo "  FAIL  cloud.davidneto.eu unauth over PQ TLS (got ${code:-no response}, expected 401)"
    fi
else
    echo "  SKIP  cloud.davidneto.eu: no OpenSSL with ML-KEM here (brew install openssl@3)"
fi

echo ""
if [ "$MODE" = "full" ]; then
    cat <<EOF
>>> Nuclear redeploy complete. Next steps:
    1. Log in at https://davidneto.eu/admin/login with the ADMIN_USERNAME
       and ADMIN_PASSWORD from the VPS .env file.
    2. Recreate WebDAV users at https://davidneto.eu/admin/webdav-users.
    3. Recreate blog posts, pages, social links as needed.
    4. Recreate WebDAV user "cameras" with the SAME password and quota 14336 MB
       (the Mac mini uploader keeps its config; its recordings were not touched).
EOF
else
    echo ">>> Safe redeploy complete. All data preserved."
fi

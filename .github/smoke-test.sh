#!/usr/bin/env bash
# Starts the built image and checks that the tools really work inside it (Linux binaries, Python
# venv, ExifTool, GeoCLIP model). Only offline tools are run, so no searches go to third parties.
# Usage: bash .github/smoke-test.sh <image>
set -euo pipefail

IMAGE="$1"
NAME=osint-smoke
URL=http://127.0.0.1:8080
PHOTO=src/test/resources/gps-test.jpg

cleanup() {
    status=$?
    if [ "$status" -ne 0 ]; then
        echo "---- container log ----"
        docker logs "$NAME" 2>&1 | tail -n 100 || true
    fi
    docker rm -f "$NAME" >/dev/null 2>&1 || true
    exit "$status"
}
trap cleanup EXIT

step() { echo; echo "== $*"; }

step "start container"
docker run -d --name "$NAME" -p 127.0.0.1:8080:8080 -e OSINTLAB_AUTH_REQUIRED=false "$IMAGE" >/dev/null
for _ in $(seq 1 90); do
    health=$(docker inspect -f '{{.State.Health.Status}}' "$NAME")
    [ "$health" = healthy ] && break
    [ "$(docker inspect -f '{{.State.Running}}' "$NAME")" = true ] || { echo "container stopped"; exit 1; }
    sleep 2
done
[ "$health" = healthy ] || { echo "not healthy after 3 minutes: $health"; exit 1; }
echo "healthy"

step "runs as non-root"
[ "$(docker exec "$NAME" id -u)" != 0 ]

step "external tools are installed"
docker exec "$NAME" sh -c '
    set -e
    echo "exiftool $(exiftool -ver)"
    phoneinfoga version
    for t in sherlock maigret holehe toutatis crosslinked theHarvester dnstwist; do
        [ -x "/opt/venv/bin/$t" ] || { echo "missing: $t"; exit 1; }
    done
    /opt/venv/bin/python -c "import sherlock_project, maigret, holehe, toutatis, crosslinked, theHarvester, dnstwist, phonenumbers, browser_cookie3, geoclip, torch; print(\"python tools ok, torch\", torch.__version__)"
'

step "every tool is ready"
curl -fsS "$URL/api/tools" | jq -e 'length > 0 and all(.[]; .ready)' >/dev/null

step "phone lookup (Python + phonenumbers)"
curl -fsS -X POST --data-urlencode "target=+4915112345678" "$URL/api/run/phone" | jq -e '.valid == true'

step "PhoneInfoga (Linux binary)"
curl -fsS -X POST --data-urlencode "target=+4915112345678" "$URL/api/run/phoneinfoga" | jq -e '.footprints | length > 0'

step "file upload + File Metadata (ExifTool)"
id=$(curl -fsS -F "file=@$PHOTO" "$URL/api/files" | jq -r .id)
curl -fsS -X POST "$URL/api/file/exif?id=$id" \
    | jq -e '.reader == "ExifTool" and ((.gps.latitude - 48.8584) | fabs) < 0.0001 and ((.gps.longitude - 2.2945) | fabs) < 0.0001'

step "Photo Geolocation (GeoCLIP model baked into the image)"
curl -fsS --max-time 200 -X POST "$URL/api/file/geolocate?id=$id" | jq -e '.predictions | length > 0' >/dev/null
echo "predictions ok"

step "cross-site requests are blocked"
code=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H 'Sec-Fetch-Site: cross-site' "$URL/api/run/dorks?target=example.com")
[ "$code" = 403 ] || { echo "expected 403, got $code"; exit 1; }

echo
echo "All smoke tests passed"

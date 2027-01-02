#!/bin/sh
# Sends a new build of Uphill Test (Android) to the phones that have it. Uphill itself never hears of it: its files are in
# a pre-release called "test", which each build replaces. What to try goes in app/test-notes.txt: a sentence for the
# banner, then a line starting with "- " for each thing.
#   tools/test-release.sh          builds, signs and sends the next one
#   tools/test-release.sh build    only builds and signs it, into build/test-release
set -eu
cd "$(dirname "$0")/.."
R=Ahmed-Farook/uphill; URL="https://github.com/$R/releases/download/test"; OUT=build/test-release
rm -rf "$OUT"; mkdir -p "$OUT"
# GitHub hands out files from several addresses, and now and then one of them hangs, so this tries each in turn.
get() {
  H=release-assets.githubusercontent.com; F=$(mktemp)
  for ip in $(dig +short $H | grep -E '^[0-9.]+$'); do
    if curl -sfL --connect-timeout 6 -m 60 --resolve "$H:443:$ip" -o "$F" "$1"; then cat "$F"; rm -f "$F"; return 0; fi
  done
  rm -f "$F"; return 1
}
# Stops here if GitHub can't be reached, rather than giving out a number twice.
if gh release view test -R $R --json assets --jq '.assets[].name' > "$OUT/there" 2> "$OUT/why"; then
  LAST=0; if grep -qx test.json "$OUT/there"; then LAST=$(get "$URL/test.json" | node -p 'JSON.parse(require("fs").readFileSync(0)).tag_name.split(".").pop()'); fi
elif grep -q "release not found" "$OUT/why"; then LAST=0
else cat "$OUT/why" >&2; exit 1; fi
N=$((LAST + 1))
./gradlew --console=plain -q :app:assemblePreview -PtestBuild=$N
sh tools/sign-android.sh app/build/outputs/apk/preview/app-preview.apk "$OUT/Uphill-Test.apk" 2> "$OUT/why" || { cat "$OUT/why" >&2; exit 1; }
VERSION=$(node -p 'JSON.parse(require("fs").readFileSync("app/build/outputs/apk/preview/output-metadata.json")).elements[0].versionName')
case "$VERSION" in *."$N") ;; *) echo "Expected build $N, got $VERSION"; exit 1;; esac
node - "$VERSION" "$OUT" <<'JS'
const { createHash } = require('node:crypto'), { readFileSync, writeFileSync } = require('node:fs'), [version, out] = process.argv.slice(2);
const digest = 'sha256:' + createHash('sha256').update(readFileSync(out + '/Uphill-Test.apk')).digest('hex');
writeFileSync(out + '/test.json', JSON.stringify({ tag_name: 'v' + version, body: readFileSync('app/test-notes.txt', 'utf8').split('\n')[0], assets: [{ name: 'Uphill-Test.apk', digest }] }, null, 2) + '\n');
JS
echo "Built $VERSION"
[ "${1:-}" != build ] || exit 0
gh release view test -R $R >/dev/null 2>&1 || gh release create test -R $R --prerelease --latest=false --target main --title "Uphill Test" \
  --notes "Unfinished builds, for testing only. To use Uphill, take the [latest release](https://github.com/$R/releases/latest) instead." >/dev/null
# The app first: until test.json names it, no phone looks for it.
gh release upload test -R $R --clobber "$OUT/Uphill-Test.apk"
gh release upload test -R $R --clobber "$OUT/test.json"
for i in $(seq 12); do
  if get "$URL/test.json" | cmp -s - "$OUT/test.json" && get "$URL/Uphill-Test.apk" | cmp -s - "$OUT/Uphill-Test.apk"; then echo "Sent $VERSION"; exit; fi
  sleep 5
done
echo "GitHub doesn't hand out the new files yet"; exit 1

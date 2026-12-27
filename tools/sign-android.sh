#!/bin/sh
# Signs a release APK with Uphill's own key, in a way that phones with the first key's version accept as an update.
#   tools/sign-android.sh key              makes the key, once; it stays in ~/.uphill, outside this project
#   tools/sign-android.sh <in.apk> <out.apk>
# Up to 1.13 Uphill was signed with Android's development key. The lineage file is that key's word that the new
# one takes over: Android 9 and later then only accept the new key, Android 8 still knows the first.
set -eu
umask 077
D="$HOME/.uphill"; KEY="$D/uphill-release.p12"; LINE="$D/lineage"; FIRST="$HOME/.android/debug.keystore"
PASS="$D/password" # a file, so that the password never shows in a list of running programs
B=$(ls -d "${ANDROID_HOME:-$HOME/Library/Android/sdk}"/build-tools/* | tail -1)
if [ "${1:-}" = key ]; then
  [ ! -e "$KEY" ] || { echo "There already is a key: $KEY"; exit 1; }
  mkdir -p "$D"; chmod 700 "$D"
  openssl rand -base64 33 | tr -d '\n' > "$PASS"
  keytool -genkeypair -keystore "$KEY" -storetype PKCS12 -alias uphill -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 18250 \
    -dname "CN=Uphill" -storepass:file "$PASS" 2>/dev/null
  "$B/apksigner" rotate --out "$LINE" --old-signer --ks "$FIRST" --ks-pass pass:android --new-signer --ks "$KEY" --ks-pass "file:$PASS"
  keytool -list -v -keystore "$KEY" -storepass:file "$PASS" 2>/dev/null | grep -E "SHA1:"
  exit
fi
[ -z "$(find "$FIRST" -perm +077)" ] || { echo "Others can read $FIRST. Run: chmod 600 $FIRST"; exit 1; }
# Google's tool would leave Android 9 to 12 with the first key, unless told otherwise.
"$B/apksigner" sign --out "$2" --lineage "$LINE" --rotation-min-sdk-version 28 --ks "$FIRST" --ks-pass pass:android --next-signer --ks "$KEY" --ks-pass "file:$PASS" "$1"
rm -f "$2.idsig"
"$B/apksigner" verify --min-sdk-version 26 "$2"
"$B/apksigner" verify --min-sdk-version 28 --print-certs "$2" 2>/dev/null | grep -q "Signer.*certificate DN: CN=Uphill" || { echo "Android 9 and later would not get the new key"; exit 1; }
! "$B/apksigner" verify --min-sdk-version 28 --print-certs "$2" 2>/dev/null | grep -q "Signer.*CN=Android Debug" || { echo "Android 9 and later would still accept the first key"; exit 1; }

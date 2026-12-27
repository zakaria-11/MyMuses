#!/bin/sh
# Gate regresi My Muses: tes JVM + bridge + cek statis + versi.
#   sh tests/run-all.sh              -> gate source (CI + pra-build)
#   sh tests/run-all.sh --apk-only X -> verify-apk + fingerprint X
#   sh tests/run-all.sh X.apk        -> gate source + APK X
# Dipanggil build-manual.sh dan CI (workflow yang sama).
set -e
cd "$(dirname "$0")/.."

APK=""
APK_ONLY=0
for arg in "$@"; do
  case "$arg" in
    --apk-only) APK_ONLY=1 ;;
    *) APK="$arg" ;;
  esac
done

JAVA_HOME=${JAVA_HOME:-$HOME/jdk17}
if [ -x "$JAVA_HOME/bin/java" ]; then
  PATH="$JAVA_HOME/bin:$PATH"
fi
export PATH

if [ "$APK_ONLY" -eq 0 ]; then
  AJ=${ANDROID_JAR:-$HOME/android-sdk/platforms/android-35/android.jar}
  if [ ! -f "$AJ" ] && [ -n "$ANDROID_HOME" ]; then
    AJ=$(ls "$ANDROID_HOME"/platforms/*/android.jar 2>/dev/null | sort | tail -n 1)
  fi
  if [ ! -f "$AJ" ]; then
    echo "FAIL android.jar tidak ditemukan (set ANDROID_JAR/ANDROID_HOME)"
    exit 1
  fi
  OUT=$(mktemp -d)
  trap 'rm -rf "$OUT"' EXIT
  echo "== Tes JVM =="
  javac -encoding UTF-8 -cp "$AJ" -d "$OUT" \
    app/src/main/java/id/jek/museng/ApprovalPolicy.java \
    app/src/main/java/id/jek/museng/AppVersion.java \
    app/src/main/java/id/jek/museng/ApproveAllPolicy.java \
    app/src/main/java/id/jek/museng/BackPolicy.java \
    app/src/main/java/id/jek/museng/BridgeGatePolicy.java \
    app/src/main/java/id/jek/museng/FileChooserParser.java \
    app/src/main/java/id/jek/museng/HubPolicy.java \
    app/src/main/java/id/jek/museng/InternalIntentAuth.java \
    app/src/main/java/id/jek/museng/LinkPolicy.java \
    app/src/main/java/id/jek/museng/PanelLayoutPolicy.java \
    app/src/main/java/id/jek/museng/PreSendGate.java \
    app/src/main/java/id/jek/museng/SessionPoolPolicy.java \
    app/src/main/java/id/jek/museng/ViewTreeGuard.java \
    app/src/main/java/id/jek/museng/WebPermissionPolicy.java \
    tests/*Test.java
  for t in ApprovalPolicyTest ApproveAllPolicyTest BackPolicyTest \
      BridgeGatePolicyTest \
      HubPolicyTest InternalIntentAuthTest LinkPolicyTest \
      PanelLayoutPolicyTest \
      PreSendGateTest SessionPoolPolicyTest ViewTreeGuardTest \
      WebPermissionPolicyTest; do
    java -cp "$OUT" "id.jek.museng.$t" > "$OUT/$t.log" 2>&1 || {
      cat "$OUT/$t.log"; echo "FAIL $t"; exit 1; }
    tail -n 1 "$OUT/$t.log"
  done
  java -cp "$OUT" FileChooserParserTest
  echo "== Tes bridge =="
  node tests/bridge-send.test.js > "$OUT/bridge.log" 2>&1 || {
    cat "$OUT/bridge.log"; echo "FAIL bridge-send.test.js"; exit 1; }
  tail -n 1 "$OUT/bridge.log"
  echo "== Cek statis =="
  python3 tests/check-dialog.py
  python3 tests/check-view-tree.py
  python3 tests/check-version.py
  python3 tests/check-regressions.py > "$OUT/regressions.log" 2>&1 || {
    cat "$OUT/regressions.log"; echo "FAIL check-regressions.py"; exit 1; }
  tail -n 1 "$OUT/regressions.log"
fi

if [ -n "$APK" ]; then
  echo "== Verify APK =="
  python3 tests/verify-apk.py "$APK"
  echo "== Fingerprint sertifikat =="
  BT=${BUILD_TOOLS:-$HOME/android-sdk/build-tools/35.0.0}
  APKSIGNER="$BT/apksigner"
  if [ ! -x "$APKSIGNER" ] && [ -n "$ANDROID_HOME" ]; then
    APKSIGNER=$(ls "$ANDROID_HOME"/build-tools/*/apksigner 2>/dev/null | sort | tail -n 1)
  fi
  if [ -z "$APKSIGNER" ] || [ ! -x "$APKSIGNER" ]; then
    echo "FAIL apksigner tidak ditemukan (set BUILD_TOOLS/ANDROID_HOME)"
    exit 1
  fi
  EXPECTED=$(tr -d ' \n\r' < tests/expected-cert.txt)
  ACTUAL=$("$APKSIGNER" verify --print-certs "$APK" \
    | sed -n 's/.*certificate SHA-256 digest: //p' | head -n 1 \
    | tr -d ' :\n\r' | tr 'A-F' 'a-f')
  if [ "$ACTUAL" != "$EXPECTED" ]; then
    echo "FAIL fingerprint sertifikat beda dari yang terpasang"
    echo "  harap: $EXPECTED"
    echo "  dapat: $ACTUAL"
    exit 1
  fi
  echo "OK fingerprint sertifikat identik yang terpasang"
fi

echo "RUN_ALL_OK"

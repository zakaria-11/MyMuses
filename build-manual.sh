#!/bin/sh
# Build manual tanpa Gradle daemon (javac + aapt2 + d8 + apksigner).
set -e
export JAVA_HOME=${JAVA_HOME:-$HOME/jdk17}
export PATH=$JAVA_HOME/bin:$PATH
BT=$HOME/android-sdk/build-tools/35.0.0
AJ=$HOME/android-sdk/platforms/android-35/android.jar
cd "$(dirname "$0")"
mkdir -p build-manual/deps build-manual/gen

# androidx.webkit (MULTI_PROFILE) + annotation, dari Google Maven.
if [ ! -f build-manual/deps/webkit/classes.jar ]; then
  curl -fsSL -o build-manual/deps/webkit.aar \
    https://dl.google.com/dl/android/maven2/androidx/webkit/webkit/1.12.1/webkit-1.12.1.aar
  python3 -c "import zipfile,sys; zipfile.ZipFile(sys.argv[1]).extract('classes.jar', sys.argv[2])" \
    build-manual/deps/webkit.aar build-manual/deps/webkit
fi
if [ ! -f build-manual/deps/annotation.jar ]; then
  curl -fsSL -o build-manual/deps/annotation.jar \
    https://dl.google.com/dl/android/maven2/androidx/annotation/annotation/1.9.1/annotation-1.9.1.jar
fi

for a in api provider aidl shared; do
  if [ ! -f build-manual/deps/shizuku-$a/classes.jar ]; then
    curl -fsSL -o build-manual/deps/shizuku-$a.aar \
      https://repo1.maven.org/maven2/dev/rikka/shizuku/$a/13.1.5/$a-13.1.5.aar
    python3 -c "import zipfile,sys; zipfile.ZipFile(sys.argv[1]).extract('classes.jar', sys.argv[2])" \
      build-manual/deps/shizuku-$a.aar build-manual/deps/shizuku-$a
  fi
done

$BT/aapt2 compile --dir app/src/main/res -o build-manual/res.zip
$BT/aapt2 link -o build-manual/base.apk -I $AJ \
  --manifest app/src/main/AndroidManifest.xml \
  -A app/src/main/assets \
  --java build-manual/gen --min-sdk-version 29 --target-sdk-version 35 \
  --version-code 322 --version-name 3.2.2 build-manual/res.zip

rm -rf build-manual/classes build-manual/app-classes.jar build-manual/classes.dex
mkdir -p build-manual/classes
find app/src/main/java build-manual/gen -name '*.java' > build-manual/sources.txt
javac -encoding UTF-8 -source 17 -target 17 \
  -cp $AJ:build-manual/deps/webkit/classes.jar:build-manual/deps/annotation.jar:build-manual/deps/shizuku-api/classes.jar:build-manual/deps/shizuku-provider/classes.jar \
  -d build-manual/classes @build-manual/sources.txt
(cd build-manual/classes && jar cf ../app-classes.jar .)
$BT/d8 --lib $AJ --min-api 29 --output build-manual \
  build-manual/app-classes.jar \
  build-manual/deps/webkit/classes.jar \
  build-manual/deps/annotation.jar \
  build-manual/deps/shizuku-api/classes.jar \
  build-manual/deps/shizuku-provider/classes.jar \
  build-manual/deps/shizuku-aidl/classes.jar \
  build-manual/deps/shizuku-shared/classes.jar

python3 - <<'PY'
import zipfile, shutil
shutil.copy('build-manual/base.apk', 'build-manual/unsigned.apk')
with zipfile.ZipFile('build-manual/unsigned.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write('build-manual/classes.dex', 'classes.dex')
PY
$BT/zipalign -f 4 build-manual/unsigned.apk build-manual/aligned.apk
[ -f build-manual/debug.keystore ] || keytool -genkeypair -keystore build-manual/debug.keystore \
  -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 \
  -validity 10000 -dname 'CN=Android Debug,O=Android,C=US'
mkdir -p "$HOME/workspace/your_files"
$BT/apksigner sign --ks build-manual/debug.keystore --ks-pass pass:android \
  --key-pass pass:android --out "$HOME/workspace/your_files/MyMuses-v3.2.2.apk" \
  build-manual/aligned.apk
$BT/apksigner verify --print-certs "$HOME/workspace/your_files/MyMuses-v3.2.2.apk" | head -n 3
ls -lh "$HOME/workspace/your_files/MyMuses-v3.2.2.apk"
echo BUILD_OK

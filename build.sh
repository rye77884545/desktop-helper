#!/bin/bash
set -e
P="$(cd "$(dirname "$0")" && pwd)"
B="${BUILD_DIR:-$P/out}"
AJ="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
: "${KEYSTORE:?请设置 KEYSTORE=签名文件路径}"
: "${KS_PASS:?请设置 KS_PASS=签名密码}"
rm -rf $B; mkdir -p $B/gen $B/classes; cd $B
aapt package -f -m -J gen -M $P/AndroidManifest.xml -S $P/res -I $AJ -F app.unsigned.apk
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $AJ -d classes -Xlint:-options $(find $P/src gen -name "*.java") 2>&1 | { grep -v "Picked up\|^Note:" || true; }; test ${PIPESTATUS[0]} -eq 0
sed "s#/home/claude/buildg#$B#g; s#/usr/lib/android-sdk/platforms/android-23/android.jar#$AJ#g" $P/proguard.pro > $B/proguard.pro
proguard @$B/proguard.pro 2>&1 | { grep -v "Picked up" || true; } | tail -1
dalvik-exchange --dex --min-sdk-version=21 --output=classes.dex pg.jar 2>&1 | { grep -v "Picked up" || true; }
zip -q -j -9 app.unsigned.apk classes.dex
zipalign -f 4 app.unsigned.apk app.aligned.apk
apksigner sign --ks "$KEYSTORE" --ks-pass env:KS_PASS --min-sdk-version 21 --out ZhuoMianZhuShou-v$(grep -o "versionName=\"[^\"]*" $P/AndroidManifest.xml | cut -d\" -f2).apk app.aligned.apk 2>&1 | { grep -v "Picked up" || true; }
apksigner verify --min-sdk-version 21 ZhuoMianZhuShou-v$(grep -o "versionName=\"[^\"]*" $P/AndroidManifest.xml | cut -d\" -f2).apk 2>&1 | { grep -v "Picked up" || true; }
ls -la ZhuoMianZhuShou-v$(grep -o "versionName=\"[^\"]*" $P/AndroidManifest.xml | cut -d\" -f2).apk

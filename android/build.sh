#!/bin/bash
# Builds the APK without Gradle: aapt2 (resources), javac, d8 (dex), zipalign, apksigner.
# Needs JDK 17 and the Android SDK with platforms;android-35 and build-tools;35.0.1.
# Signing key: keystore/voicecommand.jks (created on the first run, NOT in the repo).
# Updates must always use the same key, otherwise Android will not install the new
# version over the old one.
set -euo pipefail
cd "$(dirname "$0")"

VERSION_NAME=1.0.0
VERSION_CODE=1
SDK=${ANDROID_HOME:-${HOME:-}/android-sdk}
BT=$SDK/build-tools/35.0.1
JAR=$SDK/platforms/android-35/android.jar
OUT=build
APK=$OUT/VoiceCommandService-$VERSION_NAME.apk

rm -rf $OUT && mkdir -p $OUT/classes $OUT/gen $OUT/dex

if [ ! -f keystore/voicecommand.jks ]; then
  mkdir -p -m 700 keystore
  head -c 24 /dev/urandom | base64 | tr -d '/+=' > keystore/password.txt
  keytool -genkeypair -keystore keystore/voicecommand.jks -alias voicecommand -keyalg RSA \
    -keysize 3072 -validity 10000 -dname "CN=Voice Command Service" \
    -storepass:file keystore/password.txt -keypass:file keystore/password.txt >/dev/null 2>&1
  echo "New signing key: keystore/voicecommand.jks (back it up!)"
fi
# Only the owner may read key and password; never pass the password as an argument (ps shows it)
chmod 700 keystore && chmod 600 keystore/voicecommand.jks keystore/password.txt

$BT/aapt2 compile --dir res -o $OUT/res.zip
$BT/aapt2 link -I $JAR --manifest AndroidManifest.xml -o $OUT/base.apk --java $OUT/gen \
  --min-sdk-version 31 --target-sdk-version 35 \
  --version-code $VERSION_CODE --version-name $VERSION_NAME $OUT/res.zip

javac --release 17 -Xlint:deprecation -cp $JAR -d $OUT/classes \
  $(find src $OUT/gen -name '*.java')
$BT/d8 --min-api 31 --lib $JAR --output $OUT/dex $(find $OUT/classes -name '*.class')

cp $OUT/base.apk $OUT/unsigned.apk
(cd $OUT/dex && zip -q ../unsigned.apk classes.dex)
$BT/zipalign -p -f 4 $OUT/unsigned.apk $OUT/aligned.apk
$BT/apksigner sign --ks keystore/voicecommand.jks --ks-pass file:keystore/password.txt \
  --out $APK $OUT/aligned.apk
$BT/apksigner verify $APK
echo "Done: $APK"

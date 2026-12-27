#!/bin/sh
set -e
cd "$(dirname "$0")"
AJ=${ANDROID_JAR:-/tmp/android.jar}; KEY=${KEYSTORE:-chave.keystore}; PASS=${KEYPASS:-minhasenha}
python3 build_ui.py ${TV_ASSETS:-../tv/assets}
rm -rf out && mkdir -p out/classes
javac -nowarn -source 8 -target 8 -bootclasspath "$AJ" -encoding UTF-8 -d out/classes src/br/ricardo/controle/*.java
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/classes
aapt package -f -M AndroidManifest.xml -S res -A assets -I "$AJ" -F out/base.apk
(cd out && aapt add base.apk classes.dex >/dev/null)
zipalign -f 4 out/base.apk out/aligned.apk
[ -f "$KEY" ] || keytool -genkeypair -keystore "$KEY" -alias tela -keyalg RSA -keysize 2048 -validity 20000 -storepass "$PASS" -keypass "$PASS" -dname CN=Tela >/dev/null 2>&1
apksigner sign --ks "$KEY" --ks-pass pass:"$PASS" --out Controle.apk out/aligned.apk
apksigner verify Controle.apk && ls -l Controle.apk

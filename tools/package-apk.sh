#!/usr/bin/env bash
set -euo pipefail
cd ~/workspace/re-hd-remaster-android
SDK=~/workspace/toolchains/android-sdk
BT=$SDK/build-tools/35.0.0
JDK=~/workspace/toolchains/jdk
NDK=$SDK/ndk/27.3.13750724
export JAVA_HOME=$JDK; export PATH=$JDK/bin:$PATH
OUT=final/re-hd-remaster-beta1_0.apk
rm -rf build-apk && mkdir -p build-apk/res build-apk/gen build-apk/classes build-apk/dex final
sed 's|<manifest |<manifest package="com.netherfiles.rehd" |' android/app/src/main/AndroidManifest.xml > build-apk/AndroidManifest.xml
$BT/aapt2 compile --dir android/app/src/main/res -o build-apk/res.zip
$BT/aapt2 link -o build-apk/base.apk -I $SDK/platforms/android-35/android.jar \
  --manifest build-apk/AndroidManifest.xml \
  -A android/app/src/main/assets --java build-apk/gen \
  --min-sdk-version 29 --target-sdk-version 35 \
  --version-code 44 --version-name "Beta 1.0" \
  build-apk/res.zip
find android/app/src/main/java rexglue-sdk/thirdparty/sdl3/android-project/app/src/main/java build-apk/gen -name '*.java' > build-apk/sources.txt
$JDK/bin/javac -encoding UTF-8 -source 17 -target 17 -cp $SDK/platforms/android-35/android.jar -d build-apk/classes @build-apk/sources.txt
$BT/d8 --lib $SDK/platforms/android-35/android.jar --min-api 29 --output build-apk/dex $(find build-apk/classes -name '*.class')
test -f build-apk/dex/classes.dex
cp build-apk/base.apk build-apk/unsigned.apk
cd build-apk/dex && zip -q -9 ../unsigned.apk classes*.dex && cd ../..
mkdir -p build-apk/lib/arm64-v8a
cp build-native/libmain.so build-native/libhardware.so build-native/libvulkan_hook.so build-apk/lib/arm64-v8a/
cp rexglue-sdk/out/android-arm64/librexgpu-xenos.so rexglue-sdk/out/android-arm64/librexruntime.so build-apk/lib/arm64-v8a/
cp $NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so build-apk/lib/arm64-v8a/
cp android/app/src/main/jniLibs/arm64-v8a/libvulkan_radeon.so build-apk/lib/arm64-v8a/
# vc25: MaliSX2 embutido de verdade (antes so RADV ia no APK e
# aparelho Mali caia no driver do sistema). Deflated junto com
# o RADV pra caber <100MB; extractNativeLibs=true extrai na
# instalacao, arquivo identico, desempenho intocado.
cp android/app/src/main/jniLibs/arm64-v8a/libvulkan_panvk_frist.so build-apk/lib/arm64-v8a/
cp android/app/src/main/jniLibs/arm64-v8a/libvulkan_panvk_faux.so build-apk/lib/arm64-v8a/
$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip --strip-unneeded build-apk/lib/arm64-v8a/*.so || true
cd build-apk && zip -q -9 unsigned.apk lib/arm64-v8a/libmain.so lib/arm64-v8a/librexruntime.so lib/arm64-v8a/libhardware.so lib/arm64-v8a/librexgpu-xenos.so lib/arm64-v8a/libc++_shared.so lib/arm64-v8a/libvulkan_hook.so lib/arm64-v8a/libvulkan_radeon.so lib/arm64-v8a/libvulkan_panvk_frist.so lib/arm64-v8a/libvulkan_panvk_faux.so && cd ..
python3 tools/make-integrity.py build-apk/unsigned.apk android/debug.keystore
$BT/zipalign -f -p 4 build-apk/unsigned.apk build-apk/aligned.apk
$BT/apksigner sign --ks android/debug.keystore --ks-pass pass:android --key-pass pass:android --out $OUT build-apk/aligned.apk
$BT/apksigner verify --print-certs $OUT | head -3 || true
$BT/aapt2 dump badging $OUT | head -3 || true
ls -lh $OUT; sha256sum $OUT

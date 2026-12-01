#!/usr/bin/env bash
set -euo pipefail
# Separate C++20 build with NDK28; keep the existing NDK25 Whisper/CPU build intact.
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC="$ROOT/vendor/reverb/app/src/main/cpp"
OUT="$ROOT/app/build/generated/reverb-vulkan/arm64-v8a"
BUILD="$ROOT/app/build/reverb-vulkan-native"
NDK="$ANDROID_HOME/ndk/28.2.13676358"
CMAKE="$ANDROID_HOME/cmake/3.22.1/bin/cmake"
mkdir -p "$OUT"
# No QNN runtime or backend registration. Native release method is new; synthesis is upstream.
python3 - "$SRC" <<'PY'
import pathlib,sys
src=pathlib.Path(sys.argv[1])
p=src/"reverb_jni.cpp"
s=p.read_text()
s=s.replace('loadAndBridgeBackend("libqnn_executorch_backend.so", "QnnBackend", /*required=*/false);','')
if "ReverbNative_nativeClose(" not in s:
    s+='''
extern "C" JNIEXPORT void JNICALL
Java_pl_reverb_npu_nativebridge_ReverbNative_nativeClose(JNIEnv*, jobject) {
    auto& state=getState();
    std::lock_guard<std::mutex> lock(state.mutex);
    state.codecEncoder.reset();state.codecDecoder.reset();state.backbone.reset();
    state.tokenizer.reset();state.qnnBuckets.clear();state.verbalizers.clear();
}
'''
p.write_text(s)
p=src/"reverb_preloader.cpp"
p.write_text(p.read_text().replace("libexecutorch.so","libexecutorch_vulkan_runtime.so"))
PY
"$CMAKE" -S "$SRC" -B "$BUILD" -G Ninja \
 -DCMAKE_MAKE_PROGRAM="$ANDROID_HOME/cmake/3.22.1/bin/ninja" \
 -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
 -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-29 -DANDROID_STL=c++_shared \
 -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON -DCMAKE_BUILD_TYPE=Release \
 -DCMAKE_CXX_FLAGS="-fexceptions -frtti -O3" \
 -DCMAKE_LIBRARY_OUTPUT_DIRECTORY="$OUT"
"$CMAKE" --build "$BUILD" --parallel 2 --target reverb_jni reverb_preloader
cp "$SRC/../jniLibs/arm64-v8a/libexecutorch.so" "$OUT/libexecutorch_vulkan_runtime.so"
cp "$SRC/../jniLibs/arm64-v8a/libvulkan_executorch_backend.so" "$OUT/"
# Distinct SONAMEs and DT_NEEDED links; otherwise the CPU AAR and the Vulkan
# distribution have identically named libraries in Android's nativeLibraryDir.
patchelf --page-size 16384 --set-soname libexecutorch_vulkan_runtime.so "$OUT/libexecutorch_vulkan_runtime.so"
for so in "$OUT/libreverb_jni.so" "$OUT/libvulkan_executorch_backend.so"; do
 if patchelf --print-needed "$so" | grep -Fxq libexecutorch.so; then
   patchelf --page-size 16384 --replace-needed libexecutorch.so libexecutorch_vulkan_runtime.so "$so"
 fi
done
readelf -d "$OUT/libreverb_jni.so"
readelf -d "$OUT/libvulkan_executorch_backend.so"
! readelf -d "$OUT/libreverb_jni.so" "$OUT/libvulkan_executorch_backend.so" | grep -E 'NEEDED.*\[libexecutorch\.so\]'
# NDK28 libc++ is shared by the Vulkan process; use it for all packaged consumers.
cp "$NDK/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android/libc++_shared.so" "$OUT/"

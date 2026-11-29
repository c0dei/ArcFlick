#!/usr/bin/env bash
set -euo pipefail

WORK_DIR="/home/mozc_builder/work/mozc"
OUT_DIR="/out"

mkdir -p "$OUT_DIR"

if [ ! -d "$WORK_DIR/.git" ]; then
  echo "=== Cloning google/mozc (shallow) ==="
  git clone --depth 1 https://github.com/google/mozc.git "$WORK_DIR"
fi

cd "$WORK_DIR/src"

echo "=== Running update_deps.py (downloads Android NDK etc.) ==="
python3 build_tools/update_deps.py --noqt

echo "=== Building //android/jni:mozc.arm64 (oss_android) ==="
bazelisk build \
  //android/jni:mozc.arm64 \
  --config oss_android \
  --config release_build

echo "=== Copying libmozc.so to $OUT_DIR ==="
cp -f bazel-out/arm64-v8a-opt-*/bin/android/jni/libmozc.so "$OUT_DIR/libmozc.so"

echo "=== Building //data_manager/oss:mozc.data (oss_linux) ==="
bazelisk build \
  //data_manager/oss:mozc.data \
  --config oss_linux \
  --config release_build

echo "=== Copying mozc.data to $OUT_DIR ==="
cp -f bazel-bin/data_manager/oss/mozc.data "$OUT_DIR/mozc.data"

ls -lh "$OUT_DIR/libmozc.so" "$OUT_DIR/mozc.data"
echo "=== DONE ==="

#!/usr/bin/env bash
# Cross-compile better-sqlite3 for Android arm64 (Bionic, Node 18 ABI) with
# the NDK clang directly.
#
# Why not `node-gyp rebuild --platform=android` (as in CI)? On an ARM64 Linux
# host node-gyp 13 silently used the host glibc toolchain despite the android
# flags, producing a .node that needs libc.so.6/libstdc++.so.6 — unloadable
# on Android, which killed the embedded server on first launch. This script
# invokes the NDK compilers explicitly (they are x86_64 binaries; on ARM64
# hosts they run via qemu-x86_64 binfmt, on x86_64 hosts natively) and is
# verified by mobile/verify-android-libs.py afterwards.
#
# Usage: build-better-sqlite3-android.sh <better-sqlite3-src-dir> <out.so>
# Env:   ANDROID_NDK_ROOT (default /tmp/android-sdk/ndk/26.1.10909125)
#        NODE_MOBILE_DIR  (default /tmp/node-mobile-dl/node-mobile)
#        ANDROID_API      (default 21)
set -euo pipefail

SRC_DIR="${1:?usage: build-better-sqlite3-android.sh <better-sqlite3-src> <out.so>}"
OUT="${2:?usage: build-better-sqlite3-android.sh <better-sqlite3-src> <out.so>}"
NDK="${ANDROID_NDK_ROOT:-/tmp/android-sdk/ndk/26.1.10909125}"
NODE_MOBILE_DIR="${NODE_MOBILE_DIR:-/tmp/node-mobile-dl/node-mobile}"
API="${ANDROID_API:-21}"
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
CC="$TOOLCHAIN/aarch64-linux-android${API}-clang"
CXX="$TOOLCHAIN/aarch64-linux-android${API}-clang++"
# Explicit sysroot: under qemu-x86_64 on an ARM64 host the clang driver
# derives its InstalledDir from the emulator path and picks up the host's
# /usr/include (glibc) instead of the Android sysroot.
SYSROOT_ARGS=(--sysroot="$(dirname "$TOOLCHAIN")/sysroot")
NODE_INC="$NODE_MOBILE_DIR/include/node"

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

# Defines from better-sqlite3's deps/defines.gypi (SQLITE_* build options).
DEFINES=(
  -DHAVE_INT16_T=1 -DHAVE_INT32_T=1 -DHAVE_INT8_T=1 -DHAVE_STDINT_H=1
  -DHAVE_UINT16_T=1 -DHAVE_UINT32_T=1 -DHAVE_UINT8_T=1 -DHAVE_USLEEP=1
  -DSQLITE_DEFAULT_CACHE_SIZE=-16000 -DSQLITE_DEFAULT_FOREIGN_KEYS=1
  -DSQLITE_DEFAULT_MEMSTATUS=0 -DSQLITE_DEFAULT_WAL_SYNCHRONOUS=1
  -DSQLITE_DQS=0 -DSQLITE_ENABLE_COLUMN_METADATA -DSQLITE_ENABLE_DBSTAT_VTAB
  -DSQLITE_ENABLE_DESERIALIZE -DSQLITE_ENABLE_FTS3 -DSQLITE_ENABLE_FTS4
  -DSQLITE_ENABLE_FTS5 -DSQLITE_ENABLE_GEOPOLY -DSQLITE_ENABLE_JSON1
  -DSQLITE_ENABLE_MATH_FUNCTIONS -DSQLITE_ENABLE_RTREE
  -DSQLITE_ENABLE_STAT4 -DSQLITE_ENABLE_UPDATE_DELETE_LIMIT
  -DSQLITE_LIKE_DOESNT_MATCH_BLOBS -DSQLITE_OMIT_DEPRECATED
  -DSQLITE_OMIT_PROGRESS_CALLBACK -DSQLITE_OMIT_SHARED_CACHE
  -DSQLITE_OMIT_TCL_VARIABLE -DSQLITE_SOUNDEX -DSQLITE_THREADSAFE=2
  -DSQLITE_TRACE_SIZE_LIMIT=32 -DSQLITE_USE_URI=0 -DNDEBUG
)

echo "Compiling sqlite3.c (Bionic, arm64) ..."
"$CC" "${SYSROOT_ARGS[@]}" -O3 -std=c99 -w -fPIC "${DEFINES[@]}" \
  -I"$SRC_DIR/deps/sqlite3" \
  -c "$SRC_DIR/deps/sqlite3/sqlite3.c" -o "$WORK/sqlite3.o"

echo "Compiling better_sqlite3.cpp (Node 18 headers) ..."
"$CXX" "${SYSROOT_ARGS[@]}" -O3 -std=c++20 -fPIC -DNODE_GYP_MODULE_NAME=better_sqlite3 \
  -I"$NODE_INC" -I"$SRC_DIR/deps/sqlite3" -I"$SRC_DIR/src" \
  -c "$SRC_DIR/src/better_sqlite3.cpp" -o "$WORK/better_sqlite3.o"

ar crs "$WORK/libsqlite3.a" "$WORK/sqlite3.o"

mkdir -p "$(dirname "$OUT")"
echo "Linking $OUT ..."
"$CXX" "${SYSROOT_ARGS[@]}" -shared -o "$OUT" "$WORK/better_sqlite3.o" "$WORK/libsqlite3.a" \
  -Wl,-Bsymbolic -Wl,--exclude-libs,ALL \
  -Wl,-soname,better_sqlite3.node

echo "Built $OUT"
readelf -d "$OUT" | grep NEEDED || true

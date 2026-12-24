#!/usr/bin/env bash
# Tests app/src/main/cpp/mmaudio.c (the AAudio output and mic) on Linux against a stand-in AAudio: MM-P198's device id
# read while the stream reopens, and MM-P202's woken writer. A few seconds. Usage: bash tools/native-test.sh [route|wake]
set -euo pipefail
cd "$(dirname "$0")/.."
CC=${CC:-cc}
command -v "$CC" >/dev/null || { echo "native test: no C compiler, skipped"; exit 0; }
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
src="app/src/main/cpp/mmaudio.c tools/native/fake_aaudio.c tools/native/mmaudio_test.c"
inc="-I tools/native/fake"
# address checker: a read of a closed (freed) stream fails the run
$CC -std=c11 -O1 -g -pthread -fsanitize=address -fno-omit-frame-pointer $inc $src -o "$out/asan"
"$out/asan" ${1:-}
# thread checker: shared state read without atomics fails the run (skipped where this compiler has none, and in
# precheck, NATIVE_QUICK=1, to keep it short)
[ "${NATIVE_QUICK:-0}" = 1 ] && exit 0
if $CC -std=c11 -O1 -g -pthread -fsanitize=thread $inc $src -o "$out/tsan" 2>/dev/null; then
  TSAN_OPTIONS="halt_on_error=1 report_signal_unsafe=0" setarch "$(uname -m)" -R "$out/tsan" ${1:-} || { echo "native test: thread checker failed"; exit 1; }
else
  echo "native test: no thread checker here, skipped that half"
fi

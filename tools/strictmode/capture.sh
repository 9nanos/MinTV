#!/usr/bin/env bash
# Runs a device-test command unchanged and records StrictMode log lines from the emulator meanwhile.
# Observation only: the exit status is always the wrapped command's, and every capture error is
# ignored. Usage: capture.sh <output-dir> -- <command> [args...]
out=${1:?output directory}
shift
[ "${1:-}" = -- ] && shift
mkdir -p "$out"
# A larger ring buffer keeps earlier violations if the stream below is interrupted.
adb logcat -G 16M >/dev/null 2>&1 || true
adb logcat -v threadtime -s 'StrictMode:*' > "$out/strictmode-stream.txt" 2>/dev/null &
stream_pid=$!
"$@"
status=$?
adb logcat -d -v threadtime -s 'StrictMode:*' > "$out/strictmode-dump.txt" 2>/dev/null || true
kill "$stream_pid" >/dev/null 2>&1 || true
wait "$stream_pid" 2>/dev/null || true
exit "$status"

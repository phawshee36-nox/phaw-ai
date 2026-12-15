#!/usr/bin/env bash
set -euo pipefail

: "${GITHUB_WORKSPACE:?GITHUB_WORKSPACE is required}"
APK="${GITHUB_WORKSPACE}/android-app/app/build/outputs/apk/preview/debug/app-preview-debug.apk"

echo "Checking preview APK at ${APK}"
if [[ ! -s "${APK}" ]]; then
  echo "Preview APK missing; available outputs:"
  find "${GITHUB_WORKSPACE}/android-app/app/build/outputs/apk" -maxdepth 5 -type f -name '*.apk' -print || true
  exit 1
fi

adb wait-for-device
installed=0
for attempt in 1 2 3; do
  echo "Preview APK install attempt ${attempt}/3"
  if adb install --no-streaming -r "${APK}"; then
    installed=1
    break
  fi
  echo "Install attempt failed; checking package service"
  adb wait-for-device || true
  adb shell getprop sys.boot_completed || true
  adb shell cmd package list packages >/dev/null 2>&1 || true
  sleep 8
done

if [[ "${installed}" -ne 1 ]]; then
  echo "Preview APK installation failed after three attempts"
  adb devices -l || true
  adb logcat -d -v time | tail -n 300 || true
  adb shell dumpsys package 2>&1 | tail -n 150 || true
  exit 1
fi

adb logcat -c
if ! adb shell am start -n com.phaw.ai.preview/com.phaw.ai.MainActivity; then
  echo "Preview activity failed to start"
  adb logcat -d -v time | tail -n 250 || true
  exit 1
fi
sleep 10
if ! adb shell pidof com.phaw.ai.preview >/dev/null; then
  echo "Preview process did not stay alive"
  adb shell dumpsys activity activities | tail -n 100 || true
  adb logcat -d -v time | tail -n 250 || true
  exit 1
fi
if ! adb shell dumpsys activity activities | grep -E 'ResumedActivity|mResumedActivity' | grep -q 'com.phaw.ai.preview'; then
  echo "Preview activity is not resumed"
  adb logcat -d -v time | tail -n 250 || true
  exit 1
fi
if adb logcat -d | grep -E 'FATAL EXCEPTION|Process: com.phaw.ai.preview' >/dev/null; then
  echo "Preview app crashed during emulator launch"
  adb logcat -d -v time | tail -n 250 || true
  exit 1
fi

echo "Preview APK installed and launched successfully in Android emulator."

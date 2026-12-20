#!/usr/bin/env bash
set -euo pipefail

: "${GITHUB_WORKSPACE:?GITHUB_WORKSPACE is required}"

verify_apk() {
  local channel="$1"
  local apk="$2"
  local package="$3"
  local label="$4"

  echo "Checking ${label} APK at ${apk}"
  if [[ ! -s "${apk}" ]]; then
    echo "${label} APK missing; available outputs:"
    find "${GITHUB_WORKSPACE}/android-app/app/build/outputs/apk" -maxdepth 5 -type f -name '*.apk' -print || true
    return 1
  fi

  adb wait-for-device
  local installed=0
  for attempt in 1 2 3; do
    echo "${label} APK install attempt ${attempt}/3"
    if adb install --no-streaming -r "${apk}"; then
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
    echo "${label} APK installation failed after three attempts"
    adb devices -l || true
    adb logcat -d -v time | tail -n 300 || true
    adb shell dumpsys package 2>&1 | tail -n 150 || true
    return 1
  fi

  adb logcat -c
  if ! adb shell am start -n "${package}/com.phaw.ai.MainActivity"; then
    echo "${label} activity failed to start"
    adb logcat -d -v time | tail -n 250 || true
    return 1
  fi
  sleep 10
  if ! adb shell pidof "${package}" >/dev/null; then
    echo "${label} process did not stay alive"
    adb shell dumpsys activity activities | tail -n 100 || true
    adb logcat -d -v time | tail -n 250 || true
    return 1
  fi
  if ! adb shell dumpsys activity activities | grep -E 'ResumedActivity|mResumedActivity' | grep -q "${package}"; then
    echo "${label} activity is not resumed"
    adb logcat -d -v time | tail -n 250 || true
    return 1
  fi
  if adb logcat -d | grep -E "FATAL EXCEPTION|Process: ${package}" >/dev/null; then
    echo "${label} app crashed during emulator launch"
    adb logcat -d -v time | tail -n 250 || true
    return 1
  fi

  echo "${label} APK installed and launched successfully in Android emulator."
}

verify_apk production "${GITHUB_WORKSPACE}/android-app/app/build/outputs/apk/production/debug/app-production-debug.apk" "com.phaw.ai" "Production"
verify_apk preview "${GITHUB_WORKSPACE}/android-app/app/build/outputs/apk/preview/debug/app-preview-debug.apk" "com.phaw.ai.preview" "Preview"

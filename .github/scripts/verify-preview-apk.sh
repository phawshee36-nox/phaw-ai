#!/usr/bin/env bash
set -euo pipefail

: "${GITHUB_WORKSPACE:?GITHUB_WORKSPACE is required}"

adb_shell() { timeout 15s adb shell "$@"; }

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
    if timeout 120s adb install --no-streaming -r "${apk}"; then
      installed=1
      break
    fi
    echo "Install attempt failed; checking package service"
    adb wait-for-device || true
    adb_shell getprop sys.boot_completed || true
    adb_shell cmd package list packages >/dev/null 2>&1 || true
    sleep 8
  done

  if [[ "${installed}" -ne 1 ]]; then
    echo "${label} APK installation failed after three attempts"
    adb devices -l || true
    adb logcat -d -v time | tail -n 300 || true
    adb_shell dumpsys package 2>&1 | tail -n 150 || true
    return 1
  fi

  # Avoid a first-run overlay-permission dialog from blocking the emulator UI.
  adb_shell appops set "${package}" SYSTEM_ALERT_WINDOW allow >/dev/null 2>&1 || true
  adb logcat -c
  if ! adb_shell am start -n "${package}/com.phaw.ai.MainActivity"; then
    echo "${label} activity failed to start"
    timeout 15s adb logcat -d -v time | tail -n 250 || true
    return 1
  fi

  local process_ready=0
  for attempt in $(seq 1 45); do
    if adb_shell pidof "${package}" >/dev/null 2>&1; then
      process_ready=1
      break
    fi
    sleep 2
  done
  if [[ "${process_ready}" -ne 1 ]]; then
    echo "${label} process did not stay alive after waiting 90 seconds"
    adb_shell dumpsys activity activities | tail -n 100 || true
    adb logcat -d -v time | tail -n 250 || true
    return 1
  fi

  local activity_resumed=0
  for attempt in $(seq 1 30); do
    if adb_shell dumpsys activity activities | grep -E 'ResumedActivity|mResumedActivity' | grep -q "${package}"; then
      activity_resumed=1
      break
    fi
    sleep 2
  done
  if [[ "${activity_resumed}" -ne 1 ]]; then
    echo "${label} activity is not resumed after waiting 60 seconds"
    adb logcat -d -v time | tail -n 250 || true
    return 1
  fi
  if timeout 15s adb logcat -d | grep -E "FATAL EXCEPTION|Process: ${package}" >/dev/null; then
    echo "${label} app crashed during emulator launch"
    adb logcat -d -v time | tail -n 250 || true
    return 1
  fi

  echo "${label} APK installed and launched successfully in Android emulator."
}

verify_apk production "${GITHUB_WORKSPACE}/android-app/app/build/outputs/apk/production/debug/app-production-debug.apk" "com.phaw.ai" "Production"
verify_apk preview "${GITHUB_WORKSPACE}/android-app/app/build/outputs/apk/preview/debug/app-preview-debug.apk" "com.phaw.ai.preview" "Preview"

#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
ANDROID_PROJECT="${ROOT}/android"
TOOLCHAIN_ROOT="${TOOLCHAIN_ROOT:-/Users/pp/AAA开发项目/gpt-mic/.tools}"
export JAVA_HOME="${JAVA_HOME:-${TOOLCHAIN_ROOT}/jdk17}"
export ANDROID_HOME="${ANDROID_HOME:-${TOOLCHAIN_ROOT}/android-sdk}"
export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME}}"
GRADLE_BIN="${GRADLE_BIN:-${TOOLCHAIN_ROOT}/gradle/gradle-8.13/bin/gradle}"
ADB_BIN="${ADB_BIN:-adb}"
SERIAL="${ADB_SERIAL:-e972a5773ddbc958}"
CHECK_ONLY=false

if [[ "${1:-}" == "--check" ]]; then
  CHECK_ONLY=true
elif [[ $# -gt 0 ]]; then
  echo "usage: $0 [--check]" >&2
  exit 2
fi

[[ -x "${JAVA_HOME}/bin/java" ]] || { echo "missing JDK: ${JAVA_HOME}" >&2; exit 2; }
[[ -f "${ANDROID_HOME}/platforms/android-36/android.jar" ]] || { echo "missing Android 36 SDK: ${ANDROID_HOME}" >&2; exit 2; }
[[ -x "${GRADLE_BIN}" ]] || { echo "missing Gradle: ${GRADLE_BIN}" >&2; exit 2; }
command -v "${ADB_BIN}" >/dev/null 2>&1 || { echo "adb is unavailable" >&2; exit 2; }
"${ADB_BIN}" -s "${SERIAL}" get-state >/dev/null
"${ADB_BIN}" -s "${SERIAL}" reverse tcp:8765 tcp:8765
"${ADB_BIN}" -s "${SERIAL}" reverse tcp:8780 tcp:8780

if [[ "${CHECK_ONLY}" == true ]]; then
  echo "serial=${SERIAL}"
  echo "java=${JAVA_HOME}/bin/java"
  echo "android_sdk=${ANDROID_HOME}"
  echo "gradle=${GRADLE_BIN}"
  echo "adb_reverse=tcp:8765->tcp:8765"
  echo "adb_reverse=tcp:8780->tcp:8780"
  exit 0
fi

"${ADB_BIN}" -s "${SERIAL}" shell \
  'su 0 sh -c "chmod 666 /dev/snd/pcmC0D0c /dev/snd/controlC0"'

cd "${ANDROID_PROJECT}"
"${GRADLE_BIN}" :app:testDebugUnitTest :app:assembleDebug

APK="${ANDROID_PROJECT}/app/build/outputs/apk/debug/app-debug.apk"
[[ -f "${APK}" ]] || { echo "APK was not generated: ${APK}" >&2; exit 2; }
"${ADB_BIN}" -s "${SERIAL}" install -r "${APK}"
"${ADB_BIN}" -s "${SERIAL}" shell am force-stop com.patientservice.dentalagent.debug
"${ADB_BIN}" -s "${SERIAL}" shell am start -W \
  -n com.patientservice.dentalagent.debug/com.patientservice.dentalagent.MainActivity

echo "apk=${APK}"
echo "package=com.patientservice.dentalagent.debug"

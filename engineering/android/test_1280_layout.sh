#!/usr/bin/env bash
set -euo pipefail

SERIAL="${ADB_SERIAL:-e972a5773ddbc958}"
PACKAGE="com.patientservice.dentalagent.debug"
ACTIVITY="${PACKAGE}/com.patientservice.dentalagent.MainActivity"

cleanup() {
  adb -s "${SERIAL}" shell wm size reset >/dev/null 2>&1 || true
  adb -s "${SERIAL}" shell am force-stop "${PACKAGE}" >/dev/null 2>&1 || true
  adb -s "${SERIAL}" shell am start -W -n "${ACTIVITY}" >/dev/null 2>&1 || true
}
trap cleanup EXIT

adb -s "${SERIAL}" shell wm size 1280x800
adb -s "${SERIAL}" shell am force-stop "${PACKAGE}"
adb -s "${SERIAL}" shell am start -W -n "${ACTIVITY}" >/dev/null
sleep 3
adb -s "${SERIAL}" shell uiautomator dump /sdcard/window-1280.xml >/dev/null
XML="$(adb -s "${SERIAL}" shell cat /sdcard/window-1280.xml | sed 's/></>\n</g')"

for LABEL in '① 诊前' '② 诊中' '③ 诊后' '显示全屏二维码' '开始诊中翻译'; do
  rg -q "text=\"${LABEL}\"" <<< "${XML}"
done

LINE="$(rg -m 1 'text="目标：' <<< "${XML}")"
BOUNDS="$(sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' <<< "${LINE}")"
read -r LEFT TOP RIGHT BOTTOM <<< "${BOUNDS}"
WIDTH=$((RIGHT - LEFT))
if (( WIDTH < 400 )); then
  echo "previsit summary is too narrow at 1280x800: ${WIDTH}px" >&2
  exit 1
fi

echo "1280x800 layout passed summary_width=${WIDTH}px"

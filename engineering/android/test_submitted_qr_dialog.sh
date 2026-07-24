#!/usr/bin/env bash
set -euo pipefail

SERIAL="${ADB_SERIAL:-e972a5773ddbc958}"
PACKAGE="com.patientservice.dentalagent.debug"
ACTIVITY="${PACKAGE}/com.patientservice.dentalagent.MainActivity"

adb -s "${SERIAL}" shell am force-stop "${PACKAGE}"
adb -s "${SERIAL}" shell am start -W -n "${ACTIVITY}" >/dev/null
sleep 3
adb -s "${SERIAL}" shell uiautomator dump /sdcard/window.xml >/dev/null

XML="$(adb -s "${SERIAL}" shell cat /sdcard/window.xml | sed 's/></>\n</g')"
rg -q '① 诊前' <<< "${XML}"
rg -q '✓ 诊前信息已提交' <<< "${XML}"
BUTTON="$(rg -m 1 'text="显示全屏二维码"' <<< "${XML}")"
BOUNDS="$(sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' <<< "${BUTTON}")"
read -r LEFT TOP RIGHT BOTTOM <<< "${BOUNDS}"
adb -s "${SERIAL}" shell input tap "$(((LEFT + RIGHT) / 2))" "$(((TOP + BOTTOM) / 2))"

sleep 2
adb -s "${SERIAL}" shell uiautomator dump /sdcard/window.xml >/dev/null
XML="$(adb -s "${SERIAL}" shell cat /sdcard/window.xml | sed 's/></>\n</g')"
rg -q '请患者使用手机扫码' <<< "${XML}"
rg -q '返回首页' <<< "${XML}"

echo "submitted visit QR dialog remains visible"

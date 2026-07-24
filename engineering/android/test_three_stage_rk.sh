#!/usr/bin/env bash
set -euo pipefail

SERIAL="${ADB_SERIAL:-e972a5773ddbc958}"
PACKAGE="com.patientservice.dentalagent.debug"
ACTIVITY="${PACKAGE}/com.patientservice.dentalagent.MainActivity"
XML=''

dump_xml() {
  adb -s "${SERIAL}" shell uiautomator dump /sdcard/window.xml >/dev/null
  XML="$(adb -s "${SERIAL}" shell cat /sdcard/window.xml | sed 's/></>\n</g')"
}

tap_text() {
  local label="$1" line bounds left top right bottom
  dump_xml
  line="$(rg -m 1 "text=\"${label}\"" <<< "${XML}")"
  bounds="$(sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' <<< "${line}")"
  read -r left top right bottom <<< "${bounds}"
  adb -s "${SERIAL}" shell input tap "$(((left + right) / 2))" "$(((top + bottom) / 2))"
}

adb -s "${SERIAL}" reverse tcp:8765 tcp:8765
adb -s "${SERIAL}" reverse tcp:8780 tcp:8780
adb -s "${SERIAL}" shell am force-stop "${PACKAGE}"
adb -s "${SERIAL}" shell am start -W -n "${ACTIVITY}" >/dev/null
sleep 3

dump_xml
rg -q 'text="① 诊前"' <<< "${XML}"
rg -q 'text="显示全屏二维码"' <<< "${XML}"
rg -q 'text="查看完整诊前信息"' <<< "${XML}"
! rg -q 'text="牙医说"' <<< "${XML}"

tap_text '查看完整诊前信息'
sleep 1
dump_xml
rg -q '疾病史：' <<< "${XML}"
rg -q '录音授权：已同意' <<< "${XML}"
! rg -q 'class="android.widget.EditText"' <<< "${XML}"

tap_text '② 诊中'
sleep 1
dump_xml
rg -q 'text="牙医说"' <<< "${XML}"
rg -q 'text="患者说"' <<< "${XML}"
! rg -q 'text="显示全屏二维码"' <<< "${XML}"

tap_text '③ 诊后'
sleep 3
dump_xml
rg -q 'text="患者版诊后小结"' <<< "${XML}"
rg -q 'text="显示患者手机二维码"' <<< "${XML}"
! rg -q 'text="显示全屏二维码"' <<< "${XML}"

echo "three-stage RK regression passed"

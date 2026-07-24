#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
FILE="${ROOT}/app/src/main/java/com/patientservice/dentalagent/MainActivity.java"
STATUS_FILE="${ROOT}/app/src/main/java/com/patientservice/dentalagent/ConsultationStatus.java"
MANIFEST="${ROOT}/app/src/main/AndroidManifest.xml"

rg -q '患者诊前登记' "${FILE}"
rg -q '显示全屏二维码' "${FILE}"
rg -q '开始诊中翻译' "${FILE}"
rg -q '诊前信息已提交，请点击开始诊中翻译' "${STATUS_FILE}"
rg -q '患者未授权 AI 辅助或采音' "${FILE}"
rg -q 'previsitCoordinator\.closeQr\(\)' "${FILE}"
rg -q 'previsitClient\.close\(\)' "${FILE}"
rg -q 'android:usesCleartextTraffic="true"' "${MANIFEST}"

echo "previsit UI contract passed"

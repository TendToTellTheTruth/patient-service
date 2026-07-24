#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
FILE="${ROOT}/app/src/main/java/com/patientservice/dentalagent/MainActivity.java"

for TEXT in '① 诊前' '② 诊中' '③ 诊后' '查看完整诊前信息' \
  '收起完整信息' '结束并生成小结' '显示患者手机二维码'; do
  rg -q "${TEXT}" "${FILE}"
done
rg -q 'showStage\(VisitStagePolicy\.Stage stage\)' "${FILE}"
rg -q 'buildPrevisitPage\(' "${FILE}"
rg -q 'buildConsultationPage\(' "${FILE}"
rg -q 'buildPostvisitPage\(' "${FILE}"
rg -q 'PostvisitCoordinator' "${FILE}"
! rg -q 'navigation\.setPadding\(dp\(420\)' "${FILE}"
rg -q 'navigation\.addView\(new SpaceView' "${FILE}"

echo "three-stage UI contract passed"

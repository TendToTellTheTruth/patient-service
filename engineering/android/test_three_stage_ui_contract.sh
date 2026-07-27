#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
FILE="${ROOT}/app/src/main/java/com/patientservice/dentalagent/MainActivity.java"

for TEXT in '① 建档' '② 诊前准备' '③ 诊中沟通' '④ 医生确认' '⑤ 患者查看' '查看完整诊前信息' \
  '收起完整信息' '结束并生成小结' '显示患者手机二维码' \
  '实时 Agent' '主诉与相关病史' '检查观察' '医生原话 / 已解释' \
  '方案 / 备选方案' '效果 / 风险 / 费用' '患者问题（待回答）' \
  '待确认关键实体' '患者诊前填写' '患者原话' '医生原话' '医生确认'; do
  rg -q "${TEXT}" "${FILE}"
done
rg -q 'showStage\(VisitStagePolicy\.Stage stage\)' "${FILE}"
rg -q 'buildPrevisitPage\(' "${FILE}"
rg -q 'buildConsultationPage\(' "${FILE}"
rg -q 'buildPostvisitPage\(' "${FILE}"
rg -q 'PostvisitCoordinator' "${FILE}"
! rg -q 'navigation\.setPadding\(dp\(420\)' "${FILE}"
! rg -q 'navigation\.addView\(new SpaceView' "${FILE}"
rg -q 'LanguagePairSelection\.labels\(\)' "${FILE}"
rg -q 'DeviceWorkflowClient' "${FILE}"
rg -q 'confirmIdentityAndBegin' "${FILE}"
! rg -q 'VISIT_ID = "RK-DEMO-001"' "${FILE}"
rg -q 'root\.addView\(buildStageNavigation\(\), matchWrap\(54\)\)' "${FILE}"
! rg -q 'root\.addView\(buildTopBar\(\)' "${FILE}"
! rg -q 'labeledSpinner\("患者"' "${FILE}"
! rg -q 'labeledSpinner\("牙医"' "${FILE}"

echo "five-stage UI contract passed"

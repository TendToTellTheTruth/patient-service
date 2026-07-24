#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"

bash -n "${ROOT}/scripts/start_local_server.sh"
bash -n "${ROOT}/scripts/build_install_rk.sh"
rg -q 'node src/server.js' "${ROOT}/scripts/start_local_server.sh"
rg -q 'adb.*reverse.*tcp:8765.*tcp:8765' "${ROOT}/scripts/build_install_rk.sh"
rg -q 'adb.*reverse.*tcp:8780.*tcp:8780' "${ROOT}/scripts/build_install_rk.sh"
rg -q 'com.patientservice.dentalagent.debug' "${ROOT}/scripts/build_install_rk.sh"
rg -q -- '--check' "${ROOT}/scripts/build_install_rk.sh"

echo "script checks passed"

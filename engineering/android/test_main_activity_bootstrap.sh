#!/usr/bin/env bash
set -euo pipefail

FILE="$(cd "$(dirname "$0")" && pwd)/app/src/main/java/com/patientservice/dentalagent/MainActivity.java"
set_content_line="$(rg -n 'setContentView\(buildUi\(\)\)' "${FILE}" | cut -d: -f1)"
hide_bars_line="$(rg -n '^        hideSystemBars\(\);' "${FILE}" | cut -d: -f1)"

if [[ -z "${set_content_line}" || -z "${hide_bars_line}" ]]; then
  echo "missing bootstrap call" >&2
  exit 1
fi

if (( set_content_line >= hide_bars_line )); then
  echo "hideSystemBars must run after setContentView installs the DecorView" >&2
  exit 1
fi

echo "activity bootstrap order passed"

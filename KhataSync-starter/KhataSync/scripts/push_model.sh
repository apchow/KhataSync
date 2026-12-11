#!/usr/bin/env bash
set -euo pipefail

if [ $# -lt 1 ]; then
  echo "Usage: ./scripts/push_model.sh /path/to/model.litertlm"
  exit 1
fi

MODEL_PATH="$1"
TARGET_DIR="/data/local/tmp/khatasync"

adb shell "mkdir -p ${TARGET_DIR}"
adb push "${MODEL_PATH}" "${TARGET_DIR}/gemma-4-e2b-it-int4.litertlm"
echo "Done. Model pushed to ${TARGET_DIR}/gemma-4-e2b-it-int4.litertlm"

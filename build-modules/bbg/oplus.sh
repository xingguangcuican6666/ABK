#!/usr/bin/env bash
(
  cd "$COMMON_ROOT"
  curl -fsSL https://github.com/vc-teahouse/Baseband-guard/raw/main/setup.sh -o setup-bbg.sh
  bash setup-bbg.sh
)

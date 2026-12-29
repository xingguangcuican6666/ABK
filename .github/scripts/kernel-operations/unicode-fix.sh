#!/usr/bin/env bash
set -euo pipefail

case "$1" in
  5.10|5.15) suffix='6.1-' ;;
  *) suffix='6.1+' ;;
esac
fix="${ACTION_BUILD:?}/patches/unicode_bypass_fix_${suffix}.patch"
if patch --batch --forward --dry-run -p1 < "$fix"; then
  patch --batch --forward -p1 < "$fix"
elif patch --batch --reverse --forward --dry-run -p1 < "$fix"; then
  echo "Unicode 修复已应用"
else
  echo "::error::无法应用或确认 Unicode 修复 $fix" >&2
  exit 1
fi

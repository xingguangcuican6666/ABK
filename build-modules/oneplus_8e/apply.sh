#!/usr/bin/env bash
# Run from common/drivers. The desktop builder shares this source.
test -f Makefile
cp "$GITHUB_WORKSPACE/hmbird_patch.c" .
grep -Fxq 'obj-y += hmbird_patch.o' Makefile || echo 'obj-y += hmbird_patch.o' >> Makefile

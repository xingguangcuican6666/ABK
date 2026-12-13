#!/usr/bin/env bash
[ -f lz4kd.patch ] && patch -p1 < lz4kd.patch || true
[ -f lz4k_oplus.patch ] && patch -p1 < lz4k_oplus.patch || true

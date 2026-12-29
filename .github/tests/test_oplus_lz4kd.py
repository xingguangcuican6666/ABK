from pathlib import Path
import runpy

import pytest

prepare = runpy.run_path(str(Path(__file__).parents[1] / "scripts/kernel-operations/oplus_lz4kd.py"))["prepare"]

OTHER = "diff -u a/lib/Makefile b/lib/Makefile\n"
PATCH = OTHER + """diff -u a/crypto/Makefile b/crypto/Makefile
--- a/crypto/Makefile
+++ b/crypto/Makefile
@@ -151,2 +151,4 @@
 obj-$(CONFIG_CRYPTO_LZ4) += lz4.o
+obj-$(CONFIG_CRYPTO_LZ4K) += lz4k.o
 obj-$(CONFIG_CRYPTO_LZ4HC) += lz4hc.o
+obj-$(CONFIG_CRYPTO_LZ4KD) += lz4kd.o
"""
BASE = "obj-$(CONFIG_CRYPTO_LZ4) += lz4.o\n"


def test_vendor_layout_and_repeated_build():
    vendor = BASE + "obj-y += vendor.o\nobj-$(CONFIG_CRYPTO_LZ4K)\t+= lz4k.o\n"
    rest, result = prepare(PATCH, vendor)
    assert rest == OTHER
    assert result == vendor + "obj-$(CONFIG_CRYPTO_LZ4KD) += lz4kd.o\n"
    assert prepare(PATCH, result) == (rest, result)


def test_conflicts_and_unexpected_patch_are_fatal():
    with pytest.raises(ValueError):
        prepare(PATCH, BASE + "obj-y += lz4kd.o\n")
    with pytest.raises(ValueError):
        prepare(PATCH + "+obj-y += new.o\n", BASE)
    with pytest.raises(ValueError):
        prepare(PATCH, "obj-y += vendor.o\n")

import pathlib
import subprocess
import sys
import tempfile
import unittest


ROOT = pathlib.Path(__file__).resolve().parents[2]
SCRIPT_PATH = ROOT / ".github" / "scripts" / "patch-erofs-lz4-margin.py"

DECOMPRESSOR_HEADER = """\
// SPDX-License-Identifier: GPL-2.0-only
#include "compress.h"
#include <linux/lz4.h>

#define LZ4_MAX_DISTANCE_PAGES\t(DIV_ROUND_UP(LZ4_DISTANCE_MAX, PAGE_SIZE) + 1)
#ifndef LZ4_DECOMPRESS_INPLACE_MARGIN
#define LZ4_DECOMPRESS_INPLACE_MARGIN(srcsize)  (((srcsize) >> 8) + 32)
#endif

struct z_erofs_lz4_decompress_ctx {
"""

LZ4_HEADER = """\
#ifndef __LZ4_H__
#define __LZ4_H__

#define LZ4_DECOMPRESS_INPLACE_MARGIN(compressedSize)          (((compressedSize) >> 8) + 32)

#endif
"""


class PatchErofsLz4MarginTests(unittest.TestCase):
    """ABK builds must not ship EROFS with the old 32-byte in-place margin.

    Upstream LZ4's fast decode loop copies matches in 64-byte steps and can
    overwrite input that has not been consumed yet; upstream LZ4 uses +65
    (PR #2104), matching the Xiaomi vendor kernel. The helper supports both
    the fs/erofs/decompressor.c layout (5.10-6.12) and the include/linux/lz4.h
    layout (6.18+).
    """

    def _run(self, kernel_dir: pathlib.Path):
        return subprocess.run(
            [sys.executable, str(SCRIPT_PATH), str(kernel_dir)],
            capture_output=True,
            text=True,
        )

    def _write(self, kernel_dir: pathlib.Path, relative: str, text: str) -> pathlib.Path:
        path = kernel_dir / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text, encoding="utf-8")
        return path

    def test_patches_decompressor_macro(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            kernel_dir = pathlib.Path(temp_dir)
            target = self._write(kernel_dir, "fs/erofs/decompressor.c", DECOMPRESSOR_HEADER)

            result = self._run(kernel_dir)

            self.assertEqual(result.returncode, 0, result.stderr)
            patched = target.read_text(encoding="utf-8")
            self.assertIn(
                "#define LZ4_DECOMPRESS_INPLACE_MARGIN(srcsize)  (((srcsize) >> 8) + 65)",
                patched,
            )
            self.assertNotIn("(((srcsize) >> 8) + 32)", patched)
            self.assertIn("raised EROFS LZ4 in-place decompression margin to 65", result.stdout)

    def test_idempotent_second_run_is_noop(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            kernel_dir = pathlib.Path(temp_dir)
            target = self._write(kernel_dir, "fs/erofs/decompressor.c", DECOMPRESSOR_HEADER)
            self.assertEqual(self._run(kernel_dir).returncode, 0)
            first_pass = target.read_text(encoding="utf-8")

            second = self._run(kernel_dir)

            self.assertEqual(second.returncode, 0, second.stderr)
            self.assertEqual(target.read_text(encoding="utf-8"), first_pass)
            self.assertIn("already 65", second.stdout)

    def test_patches_linux_lz4_header_layout(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            kernel_dir = pathlib.Path(temp_dir)
            target = self._write(kernel_dir, "include/linux/lz4.h", LZ4_HEADER)

            result = self._run(kernel_dir)

            self.assertEqual(result.returncode, 0, result.stderr)
            patched = target.read_text(encoding="utf-8")
            self.assertIn(
                "#define LZ4_DECOMPRESS_INPLACE_MARGIN(compressedSize)          "
                "(((compressedSize) >> 8) + 65)",
                patched,
            )
            self.assertNotIn("(((compressedSize) >> 8) + 32)", patched)

    def test_patches_header_and_guarded_fallback_together(self):
        expected_source = DECOMPRESSOR_HEADER.replace("+ 32", "+ 65")
        expected_header = LZ4_HEADER.replace("+ 32", "+ 65")
        for fallback in (32, 65):
            for header in (32, 65):
                with self.subTest(fallback=fallback, header=header), tempfile.TemporaryDirectory() as tmp:
                    root = pathlib.Path(tmp)
                    source = self._write(
                        root, "fs/erofs/decompressor.c", DECOMPRESSOR_HEADER.replace("+ 32", f"+ {fallback}")
                    )
                    lz4 = self._write(root, "include/linux/lz4.h", LZ4_HEADER.replace("+ 32", f"+ {header}"))

                    for _ in range(2):
                        result = self._run(root)
                        self.assertEqual(result.returncode, 0, result.stderr)
                        self.assertEqual(source.read_text(encoding="utf-8"), expected_source)
                        self.assertEqual(lz4.read_text(encoding="utf-8"), expected_header)

    def test_unknown_header_definition_does_not_partially_patch_fallback(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            source = self._write(root, "fs/erofs/decompressor.c", DECOMPRESSOR_HEADER)
            self._write(root, "include/linux/lz4.h", LZ4_HEADER.replace("+ 32", "+ 48"))

            result = self._run(root)

            self.assertEqual(result.returncode, 1)
            self.assertIn("lz4.h", result.stderr)
            self.assertEqual(source.read_text(encoding="utf-8"), DECOMPRESSOR_HEADER)

    def test_accepts_header_style_whitespace(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            kernel_dir = pathlib.Path(temp_dir)
            target = self._write(
                kernel_dir,
                "fs/erofs/decompressor.c",
                "#define LZ4_DECOMPRESS_INPLACE_MARGIN(srcsize)\t(((srcsize) >> 8) + 32)\n",
            )

            result = self._run(kernel_dir)

            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertIn(
                "#define LZ4_DECOMPRESS_INPLACE_MARGIN(srcsize)\t(((srcsize) >> 8) + 65)",
                target.read_text(encoding="utf-8"),
            )

    def test_missing_anchor_fails_loudly(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            kernel_dir = pathlib.Path(temp_dir)
            drifted = (
                "// upstream reshaped the macro\n"
                "#define LZ4_DECOMPRESS_INPLACE_MARGIN(srcsize) ((srcsize) >> 4)\n"
            )
            target = self._write(kernel_dir, "fs/erofs/decompressor.c", drifted)

            result = self._run(kernel_dir)

            self.assertEqual(result.returncode, 1)
            self.assertIn("LZ4_DECOMPRESS_INPLACE_MARGIN", result.stderr)
            self.assertEqual(target.read_text(encoding="utf-8"), drifted)

    def test_missing_source_fails_loudly(self):
        with tempfile.TemporaryDirectory() as temp_dir:
            result = self._run(pathlib.Path(temp_dir))

            self.assertEqual(result.returncode, 1)
            self.assertIn("fs/erofs/decompressor.c", result.stderr)

    def test_workflows_invoke_margin_fix(self):
        for workflow in ("build.yml", "oneplus-build.yml"):
            text = (ROOT / ".github" / "workflows" / workflow).read_text(encoding="utf-8")
            self.assertIn("patch-erofs-lz4-margin.py", text, workflow)


if __name__ == "__main__":
    unittest.main()

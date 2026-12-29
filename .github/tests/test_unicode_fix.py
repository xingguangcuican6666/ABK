import os
import subprocess
from pathlib import Path

import pytest

GITHUB = Path(__file__).parents[1]
SCRIPT = GITHUB / "scripts/kernel-operations/unicode-fix.sh"


def test_unicode_step_independent_of_root_and_features():
    workflow = (GITHUB / "workflows/build.yml").read_text()
    step, = (s for s in workflow.split("      - name: ") if "unicode-fix.sh" in s)
    assert "if:" not in step
    assert "inputs.kernel_version" in step
    assert "env.KERNEL_ROOT }}/common" in step


@pytest.mark.parametrize("version,suffix", [("5.10", "-"), ("5.15", "-"), ("6.1", "+"), ("6.18", "+")])
def test_unicode_fix(tmp_path, version, suffix):
    patches = tmp_path / "patches"
    patches.mkdir()
    (patches / f"unicode_bypass_fix_6.1{suffix}.patch").write_text(
        "--- a/sample\n+++ b/sample\n@@ -1 +1 @@\n-old\n+fixed\n"
    )
    source = tmp_path / "sample"

    def apply():
        return subprocess.run(["bash", str(SCRIPT), version], cwd=tmp_path,
                              env=dict(os.environ, ACTION_BUILD=str(tmp_path))).returncode

    source.write_text("old\n")
    assert apply() == 0
    assert source.read_text() == "fixed\n"
    assert apply() == 0
    assert source.read_text() == "fixed\n"
    source.write_text("unrelated\n")
    assert apply() != 0
    assert source.read_text() == "unrelated\n"

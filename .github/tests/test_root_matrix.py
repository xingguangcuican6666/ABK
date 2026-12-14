import json
from pathlib import Path
import sys

import pytest

sys.path.insert(0, str(Path(__file__).parents[1] / "scripts"))
import root_matrix as planner


@pytest.fixture(autouse=True)
def environment(monkeypatch):
    for name in ("MATRIX_ROOT_VARIANTS", "MATRIX_MODULES", "CPU"):
        monkeypatch.delenv(name, raising=False)


def test_discovery_and_scope(monkeypatch):
    plans = planner.matrices("Both")
    for rows in plans.values():
        assert {r["ksu_variant"] for r in rows} == {"None", "NyaSU", *planner.api["provider_catalog"]()}
    monkeypatch.setenv("MATRIX_ROOT_VARIANTS", "Official, BakaSU")
    assert planner.matrices("GKI") == {
        "gki": [{"ksu_variant": "Official"}, {"ksu_variant": "BakaSU"}], "oneplus": []
    }
    for value in ("Unknown", "None,None", "NyaSU,"):
        monkeypatch.setenv("MATRIX_ROOT_VARIANTS", value)
        with pytest.raises(ValueError):
            planner.matrices("Both")


def test_module_constraints(tmp_path, monkeypatch):
    (tmp_path / "module.prop").write_text(
        "id=fixture\nabkTargets=gki\nabkRoots=NyaSU\nabkExcludeCpuPrefix=mt\ndepends=abk_networking\n"
    )
    (tmp_path / "patchpack.json").write_text(json.dumps({
        "format": 1, "kernels": ["6.1"], "steps": [],
        "targets": {"android14-6.1": {"android14-6.1-2025-01_r1": [118]}},
    }))
    repos = [(tmp_path, "https://example.org/module")]
    monkeypatch.setattr(planner, "repositories", lambda base: repos)
    assert planner.matrices("Both") == {"gki": [{"ksu_variant": "NyaSU"}], "oneplus": []}
    accepts = planner.plan("gki", "NyaSU", repos)
    row = dict(android_version="android14", kernel_version="6.1", os_patch_level="2025-01", sub_level="118")
    assert accepts(row)
    for change in (dict(cpu="mt123"), dict(kernel_version="6.6"), dict(sub_level="119"),
                   dict(os_patch_level="2025-02")):
        assert not accepts(row | change)
    with pytest.raises(ValueError, match="No compatible"):
        planner.matrices("OnePlus")


def test_builtin_ranges_and_dependencies():
    for path in planner.catalog.glob("build-modules/*/patchpack.json"):
        meta = planner.api["read_manifest"](path.parent)
        assert list(meta.items("abkKernels")) == json.loads(path.read_text()).get("kernels", [])
    source = planner.catalog / "build-modules/oplus_lz4kd"
    accepts = planner.plan("oneplus", "None", [(source, "local")])
    assert accepts(dict(android_version="android14", kernel_version="6.1"))
    assert not accepts(dict(android_version="android16", kernel_version="6.12"))

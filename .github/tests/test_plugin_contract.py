"""Run the actual template, SDK and Control callbacks without a phone or kernel build."""
import json
import os
from pathlib import Path
import runpy
import shutil
import subprocess

import pytest

TESTS = Path(__file__).parent
host = runpy.run_path(str(TESTS.parent / "scripts/prepare-nyasu-build.py"))


@pytest.mark.parametrize("storage", ["runtime", "persistent"])
def test_plugin_contract(tmp_path, monkeypatch, storage):
    if not os.getenv("ABK_TEST_SDK_REPO") or not os.getenv("ABK_TEST_PLUGIN_TEMPLATE"):
        pytest.skip("Set ABK_TEST_SDK_REPO and ABK_TEST_PLUGIN_TEMPLATE to local checkouts")
    sdk = Path(os.environ["ABK_TEST_SDK_REPO"]).resolve()
    source = Path(os.environ["ABK_TEST_PLUGIN_TEMPLATE"]).resolve()
    template = tmp_path / "template"
    shutil.copytree(source, template, ignore=shutil.ignore_patterns(".git"))
    monkeypatch.syspath_prepend(str(sdk / "sdk"))
    from ksuhook import patchpack, plugin_settings

    assert not plugin_settings.generate([(template, host["read_manifest"](template).props)])
    shutil.copyfile(template / "files/settings/patchpack.settings.json", template / "patchpack.json")
    with (template / "module.prop").open("a") as stream:
        stream.write("\nabkSettings=files/settings/settings.json\nabkControlApi=1\n")

    settings = template / "files/settings/settings.json"
    spec = json.loads(settings.read_text())
    assert spec["storage"] == "runtime"
    if storage != "runtime":
        settings.write_text(json.dumps(dict(spec, storage=storage)))

    shim = tmp_path / "shim/linux"
    shim.mkdir(parents=True)
    for name in ("init", "printk", "kernel", "mutex", "string", "slab", "mm"):
        (shim / f"{name}.h").touch()
    catalogs = set()
    for variant in host["ROOT_SOLUTIONS"]:
        workspace = tmp_path / variant
        common = workspace / "common"
        (common / "drivers").mkdir(parents=True)
        (common / "drivers/Makefile").write_text("# drivers\n")
        pack, = host["discover_packs"](template, "local", root_solution=variant)
        for repo, action in patchpack.plan(template, workspace, "android14", "6.1", print):
            assert repo == "common"
            patchpack.apply_step(common, action, None)
        provider = None
        if variant != "None":
            provider = workspace / "provider"
            if variant == "NyaSU":
                shutil.copytree(sdk / "kernel/abk_control", provider / "kernel/abk_control")
            else:
                path = host["CATALOG"] / "root-providers" / host["PROVIDERS"][variant]
                (provider / "kernel").mkdir(parents=True)
                adapter = host["read_manifest"](path).props["abkControlAdapter"]
                host["stage_provider_control"](provider, sdk, adapter)
        host["stage_plugin_settings"](common, provider, [(pack, [])], sdk)
        catalogs.add((common / "drivers/abk_plugins/settings.inc").read_bytes())
        makefile = (common / "drivers/Makefile").read_text()
        assert "abk_example_build_note.o" in makefile and "abk_plugins/" in makefile
        exe = workspace / "test"
        subprocess.run(["cc", "-Wall", "-Werror", "-I", shim.parent, "-I", common / "include",
                        "-I", common, TESTS / "plugin_settings_host.c", "-o", exe], check=True)
        rows = subprocess.check_output([exe], text=True).splitlines()
        before, initial, enabled, reset, after = map(json.loads, rows)
        assert before == after == []
        assert initial[0]["spec"]["id"] == pack.module_id
        assert initial[0]["spec"]["storage"] == storage
        assert initial[0]["spec"]["i18n"]["zh"]["Log changes"] == "记录设置变化"
        assert initial[0]["spec"]["groups"][0]["items"][1]["visibleWhen"] == {"id": "enabled", "equals": 1}
        assert initial[0]["values"] == [0, 0, 1, 10, 0]
        assert enabled[0]["values"] == [1, 0, 1, 10, 1]
        assert reset[0]["values"] == [0, 0, 1, 10, 1]
    assert len(catalogs) == 1

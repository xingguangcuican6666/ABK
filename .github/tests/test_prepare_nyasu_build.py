from __future__ import annotations

import importlib.util
import shutil
import subprocess
import sys
from pathlib import Path

import pytest


SCRIPT = Path(__file__).parents[1] / "scripts" / "prepare-nyasu-build.py"
SPEC = importlib.util.spec_from_file_location("prepare_nyasu_build", SCRIPT)
assert SPEC and SPEC.loader
prepare = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = prepare
SPEC.loader.exec_module(prepare)


def git(repo: Path, *args: str) -> str:
    result = subprocess.run(
        ["git", "-C", str(repo), *args],
        check=True,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
    )
    return result.stdout.strip()


def init_repo(repo: Path, files: dict[str, str]) -> None:
    repo.mkdir(parents=True)
    subprocess.run(["git", "init", "-b", "main", str(repo)], check=True, capture_output=True)
    git(repo, "config", "user.name", "Test")
    git(repo, "config", "user.email", "test@example.invalid")
    for name, contents in files.items():
        path = repo / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(contents, encoding="utf-8")
    git(repo, "add", "-A")
    git(repo, "commit", "-m", "base")


def write_patch(path: Path, old: str, new: str, target: str = "kernel.txt") -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(
        f"""diff --git a/{target} b/{target}
--- a/{target}
+++ b/{target}
@@ -1 +1 @@
""" + f"-{old}\n+{new}\n",
        encoding="utf-8",
    )


def test_parse_repository_urls_uses_nonempty_lines_and_rejects_duplicates() -> None:
    assert prepare.parse_repository_urls("\n# optional\n https://example.test/a.git \nssh://git@example.test/b.git\n") == [
        "https://example.test/a.git",
        "ssh://git@example.test/b.git",
    ]
    with pytest.raises(prepare.BuildPreparationError, match="重复"):
        prepare.parse_repository_urls("https://example.test/a.git\nhttps://example.test/a.git")


def test_patch_matching_orders_common_line_and_exact_sublevel(tmp_path: Path) -> None:
    repo = tmp_path / "module-repo"
    pack_root = repo / "module"
    for directory, filename in (
        ("common", "03.patch"),
        ("common", "01.patch"),
        ("6.1", "02.patch"),
        ("6.1.118", "04.patch"),
        ("6.1.119", "ignored.patch"),
    ):
        patch = pack_root / "patches" / directory / filename
        patch.parent.mkdir(parents=True, exist_ok=True)
        patch.write_text("patch", encoding="utf-8")
    pack = prepare.ModulePack(pack_root, repo, "sample", "https://example.test/sample.git")

    assert [path.name for path in prepare.matching_patch_files(pack, "6.1", "118")] == [
        "01.patch",
        "03.patch",
        "02.patch",
        "04.patch",
    ]


def test_discover_patch_only_modules_for_none_root_solution(tmp_path: Path) -> None:
    repository = tmp_path / "module-repository"
    patch_module = repository / "patch-module"
    (patch_module / "patches/common").mkdir(parents=True)
    (patch_module / "patches/common/01.patch").write_text("patch", encoding="utf-8")
    sdk_only_module = repository / "sdk-only-module"
    sdk_only_module.mkdir(parents=True)
    (sdk_only_module / "module.prop").write_text("id=sdk_only\n", encoding="utf-8")
    (sdk_only_module / "hooks.toml").write_text("", encoding="utf-8")

    packs = prepare.discover_packs(
        repository,
        "https://example.test/modules.git",
        root_solution="None",
    )

    assert [(pack.module_id, pack.sdk_enabled) for pack in packs] == [("patch-module", False)]


@pytest.mark.parametrize(
    ("kernel_version", "sub_level"),
    [("../../outside", "118"), ("6.1", "../../outside")],
)
def test_patch_matching_rejects_values_that_are_not_kernel_version_components(
    tmp_path: Path, kernel_version: str, sub_level: str
) -> None:
    pack_root = tmp_path / "pack"
    pack_root.mkdir()
    pack = prepare.ModulePack(pack_root, pack_root, "sample", "https://example.test/sample.git")

    with pytest.raises(prepare.BuildPreparationError, match="无效的内核"):
        prepare.matching_patch_files(pack, kernel_version, sub_level)


def test_find_kernel_repo_selects_oneplus_common_git_tree(tmp_path: Path) -> None:
    platform = tmp_path / "kernel_platform"
    init_repo(platform, {"README": "OnePlus platform\n"})
    common = platform / "common"
    init_repo(common, {"Makefile": "VERSION = 6\nPATCHLEVEL = 1\nSUBLEVEL = 118\n", "drivers/Makefile": ""})

    assert prepare.find_kernel_repo(platform) == common.resolve()
    assert prepare.read_sublevel(platform) == "118"


def test_find_kernel_repo_accepts_gki_root_git_tree(tmp_path: Path) -> None:
    kernel = tmp_path / "gki"
    init_repo(kernel, {"Makefile": "VERSION = 6\nPATCHLEVEL = 1\nSUBLEVEL = 118\n", "drivers/Makefile": ""})

    assert prepare.find_kernel_repo(kernel) == kernel.resolve()
    assert prepare.read_sublevel(kernel) == "118"


def test_module_worktrees_apply_aggregate_sdk_once_per_clean_branch_and_merge(tmp_path: Path) -> None:
    nyasu = tmp_path / "NyaSU"
    init_repo(
        nyasu,
        {
            "kernel/Kbuild": "obj-y += core.o\n",
            "kernel/core.c": "int core(void) { return 0; }\n",
        },
    )
    kernel = tmp_path / "common"
    init_repo(
        kernel,
        {
            "kernel.txt": "base\n",
            "other.txt": "base-other\n",
            "drivers/Makefile": "obj-y += usb/\n",
            "drivers/Kconfig": "menu \"Drivers\"\nendmenu\n",
        },
    )
    pack_root = tmp_path / "pack-a"
    (pack_root / "module.prop").parent.mkdir(parents=True)
    (pack_root / "module.prop").write_text("id=sample_a\n", encoding="utf-8")
    (pack_root / "hooks.toml").write_text("", encoding="utf-8")
    write_patch(pack_root / "patches/common/01.patch", "base", "common")
    write_patch(pack_root / "patches/6.1/02.patch", "common", "line")
    write_patch(pack_root / "patches/6.1.118/03.patch", "line", "exact")
    pack = prepare.ModulePack(pack_root, pack_root, "sample_a", "https://example.test/a.git")
    pack_b_root = tmp_path / "pack-b"
    (pack_b_root / "patches/common").mkdir(parents=True)
    (pack_b_root / "module.prop").write_text("id=sample_b\n", encoding="utf-8")
    (pack_b_root / "hooks.toml").write_text("", encoding="utf-8")
    write_patch(pack_b_root / "patches/common/01.patch", "base-other", "changed-other", "other.txt")
    pack_b = prepare.ModulePack(pack_b_root, pack_b_root, "sample_b", "https://example.test/b.git")
    sdk_patch = tmp_path / "aggregate.patch"
    sdk_patch.write_text(
        """diff --git a/kernel/sdkgen.c b/kernel/sdkgen.c
new file mode 100644
--- /dev/null
+++ b/kernel/sdkgen.c
@@ -0,0 +1 @@
+/* aggregated SDK output */
""",
        encoding="utf-8",
    )

    prepare.prepare_module_worktrees(
        nyasu_root=nyasu,
        kernel_repo=kernel,
        packs=[pack, pack_b],
        sdk_patch=sdk_patch,
        kernel_version="6.1",
        sub_level="118",
        worktree_root=tmp_path / "worktrees",
    )
    prepare.integrate_nyasu(kernel, nyasu)

    assert (nyasu / "kernel/sdkgen.c").read_text(encoding="utf-8").startswith("/* aggregated")
    # Both clean module worktrees receive the same SDK aggregate patch; merging
    # the second tree must remain clean and retain the aggregate output once.
    assert len(git(nyasu, "log", "--merges", "--format=%s").splitlines()) == 2
    assert (kernel / "kernel.txt").read_text(encoding="utf-8") == "exact\n"
    assert (kernel / "other.txt").read_text(encoding="utf-8") == "changed-other\n"
    assert (kernel / "drivers/kernelsu").resolve() == (nyasu / "kernel").resolve()
    assert "obj-$(CONFIG_KSU) += kernelsu/" in (kernel / "drivers/Makefile").read_text(encoding="utf-8")
    assert 'source "drivers/kernelsu/Kconfig"' in (kernel / "drivers/Kconfig").read_text(encoding="utf-8")
    assert "Merge" in git(kernel, "log", "--format=%s", "-1")


def test_empty_module_list_skips_module_worktrees_and_sdk_patch(tmp_path: Path) -> None:
    nyasu = tmp_path / "NyaSU"
    init_repo(nyasu, {"kernel/Kbuild": "obj-y += core.o\n", "kernel/core.c": "int core(void) { return 0; }\n"})
    kernel = tmp_path / "common"
    init_repo(kernel, {"drivers/Makefile": "obj-y += usb/\n", "drivers/Kconfig": "menu \"Drivers\"\nendmenu\n"})
    nyasu_head = git(nyasu, "rev-parse", "HEAD")
    kernel_head = git(kernel, "rev-parse", "HEAD")
    worktree_root = tmp_path / "worktrees"

    prepare.prepare_module_worktrees(
        nyasu_root=nyasu,
        kernel_repo=kernel,
        packs=[],
        sdk_patch=tmp_path / "missing-sdk.patch",
        kernel_version="6.1",
        sub_level="118",
        worktree_root=worktree_root,
    )

    assert git(nyasu, "rev-parse", "HEAD") == nyasu_head
    assert git(kernel, "rev-parse", "HEAD") == kernel_head
    assert not worktree_root.exists()


def test_none_root_solution_applies_linux_patches_without_touching_nyasu(tmp_path: Path) -> None:
    kernel = tmp_path / "common"
    init_repo(kernel, {"kernel.txt": "base\n"})
    pack_root = tmp_path / "unmigrated-module"
    (pack_root / "patches/common").mkdir(parents=True)
    write_patch(pack_root / "patches/common/01.patch", "base", "patched")
    pack = prepare.ModulePack(
        pack_root,
        pack_root,
        "unmigrated-module",
        "https://example.test/unmigrated-module.git",
        sdk_enabled=False,
    )
    sdk_patch = tmp_path / "should-not-be-applied.patch"
    sdk_patch.write_text(
        """diff --git a/sdk-only.txt b/sdk-only.txt
new file mode 100644
--- /dev/null
+++ b/sdk-only.txt
@@ -0,0 +1 @@
+unexpected
""",
        encoding="utf-8",
    )

    prepare.prepare_module_worktrees(
        nyasu_root=None,
        kernel_repo=kernel,
        packs=[pack],
        sdk_patch=sdk_patch,
        kernel_version="6.1",
        sub_level="118",
        worktree_root=tmp_path / "worktrees",
    )

    assert (kernel / "kernel.txt").read_text(encoding="utf-8") == "patched\n"
    assert not (kernel / "sdk-only.txt").exists()


def test_nyasu_accepts_unmigrated_module_linux_patches_without_sdk_pack(tmp_path: Path) -> None:
    nyasu = tmp_path / "NyaSU"
    init_repo(nyasu, {"kernel/Kbuild": "obj-y += core.o\n", "kernel/core.c": "int core(void) { return 0; }\n"})
    kernel = tmp_path / "common"
    init_repo(
        kernel,
        {
            "kernel.txt": "base\n",
            "drivers/Makefile": "obj-y += usb/\n",
            "drivers/Kconfig": "menu \"Drivers\"\nendmenu\n",
        },
    )
    pack_root = tmp_path / "unmigrated-module"
    (pack_root / "patches/common").mkdir(parents=True)
    write_patch(pack_root / "patches/common/01.patch", "base", "patched")
    pack = prepare.ModulePack(
        pack_root,
        pack_root,
        "unmigrated-module",
        "https://example.test/unmigrated-module.git",
        sdk_enabled=False,
    )

    prepare.prepare_module_worktrees(
        nyasu_root=nyasu,
        kernel_repo=kernel,
        packs=[pack],
        sdk_patch=tmp_path / "missing-sdk.patch",
        kernel_version="6.1",
        sub_level="118",
        worktree_root=tmp_path / "worktrees",
    )
    prepare.integrate_nyasu(kernel, nyasu)

    assert (kernel / "kernel.txt").read_text(encoding="utf-8") == "patched\n"
    assert (kernel / "drivers/kernelsu").resolve() == (nyasu / "kernel").resolve()
    assert not (nyasu / "kernel/sdkgen").exists()


def test_prepare_none_clones_module_repos_without_cloning_or_integrating_nyasu(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch
) -> None:
    source_module = tmp_path / "source-module"
    init_repo(
        source_module,
        {
            "patches/common/01.patch": (
                "diff --git a/kernel.txt b/kernel.txt\n"
                "--- a/kernel.txt\n"
                "+++ b/kernel.txt\n"
                "@@ -1 +1 @@\n"
                "-base\n"
                "+patched\n"
            )
        },
    )
    kernel = tmp_path / "kernel"
    init_repo(
        kernel,
        {
            "Makefile": "VERSION = 6\nPATCHLEVEL = 1\nSUBLEVEL = 118\n",
            "kernel.txt": "base\n",
            "drivers/Makefile": "",
        },
    )
    url = "https://example.test/module.git"
    original_run = prepare.run
    clone_sources: list[str] = []

    def run_with_local_module_clone(command: list[str], *, cwd: Path | None = None, check: bool = True):
        if command[:2] == ["git", "clone"] and command[-2] == url:
            clone_sources.append(command[-2])
            shutil.copytree(source_module, Path(command[-1]))
            return subprocess.CompletedProcess(command, 0, "")
        return original_run(command, cwd=cwd, check=check)

    monkeypatch.setattr(prepare, "run", run_with_local_module_clone)
    nyasu = tmp_path / "NyaSU"

    prepare.prepare_build(
        root_solution="None",
        kernel_root=kernel,
        nyasu_root=nyasu,
        modules_input=url,
        kernel_version="6.1",
        sub_level="118",
        worktree_root=tmp_path / "worktrees",
    )

    assert clone_sources == [url]
    assert not nyasu.exists()
    assert (kernel / "kernel.txt").read_text(encoding="utf-8") == "patched\n"
    assert not (kernel / "drivers/kernelsu").exists()


def test_repeated_build_prunes_stale_module_worktree_branches(tmp_path: Path) -> None:
    nyasu = tmp_path / "NyaSU"
    init_repo(nyasu, {"kernel/Kbuild": "", "kernel/core.c": "base\n"})
    kernel = tmp_path / "common"
    init_repo(
        kernel,
        {"kernel.txt": "base\n", "drivers/Makefile": "", "drivers/Kconfig": ""},
    )
    kernel_base = git(kernel, "rev-parse", "HEAD")
    root = tmp_path / "repeatable-pack"
    (root / "patches/common").mkdir(parents=True)
    (root / "module.prop").write_text("id=repeatable\n", encoding="utf-8")
    (root / "hooks.toml").write_text("", encoding="utf-8")
    write_patch(root / "patches/common/01.patch", "base", "patched")
    pack = prepare.ModulePack(root, root, "repeatable", "https://example.test/repeatable.git")
    worktree_root = tmp_path / "worktrees"

    for _ in range(2):
        prepare.prepare_module_worktrees(
            nyasu_root=nyasu,
            kernel_repo=kernel,
            packs=[pack],
            sdk_patch=tmp_path / "missing-sdk.patch",
            kernel_version="6.1",
            sub_level="118",
            worktree_root=worktree_root,
        )
        assert (kernel / "kernel.txt").read_text(encoding="utf-8") == "patched\n"
        git(kernel, "reset", "--hard", kernel_base)
        # Local builds may remove the worktree directory during workspace reset,
        # leaving Git's worktree metadata and branch ref behind.
        shutil.rmtree(worktree_root)


def test_conflict_reports_module_name_and_conflicting_path(tmp_path: Path) -> None:
    nyasu = tmp_path / "NyaSU"
    init_repo(nyasu, {"kernel/Kbuild": "", "kernel/core.c": "base\n"})
    kernel = tmp_path / "common"
    init_repo(kernel, {"kernel.txt": "base\n", "drivers/Makefile": "", "drivers/Kconfig": ""})
    packs: list[prepare.ModulePack] = []
    for name, value in (("first", "first"), ("second", "second")):
        root = tmp_path / name
        (root / "patches/common").mkdir(parents=True)
        (root / "module.prop").write_text(f"id={name}\n", encoding="utf-8")
        (root / "hooks.toml").write_text("", encoding="utf-8")
        write_patch(root / f"patches/common/{name}.patch", "base", value)
        packs.append(prepare.ModulePack(root, root, name, f"https://example.test/{name}.git"))

    with pytest.raises(prepare.BuildPreparationError, match=r"second.*kernel.txt") as exc_info:
        prepare.prepare_module_worktrees(
            nyasu_root=nyasu,
            kernel_repo=kernel,
            packs=packs,
            sdk_patch=tmp_path / "no-sdk.patch",
            kernel_version="6.1",
            sub_level="118",
            worktree_root=tmp_path / "worktrees",
        )
    assert "::error::" not in str(exc_info.value)
    assert git(kernel, "status", "--porcelain") == ""


def test_builtin_and_exported_packs_have_identical_discovery(tmp_path):
    root = SCRIPT.parents[2] / "build-modules"
    packs = prepare.discover_packs(root, "local")
    assert len(packs) == len({p.module_id for p in packs}) == 12
    for pack in packs:
        assert pack.declarative and pack.sdk_enabled
        exported = tmp_path / pack.module_id
        shutil.copytree(pack.root, exported)
        for solution in ("None", "NyaSU"):
            external, = prepare.discover_packs(exported, "external", root_solution=solution)
            assert external.module_id == pack.module_id


def test_sdk_applies_combined_packs_and_rejects_conflict(tmp_path, monkeypatch):
    sdk = SCRIPT.parents[3] / "NyaSU" / "sdk"
    if not sdk.exists():
        pytest.skip("Requires a sibling NyaSU checkout")
    monkeypatch.setenv("ABK_INPUT_ANDROID_VERSION", "android14")
    kernel = tmp_path / "common"
    config = "arch/arm64/configs/gki_defconfig"
    init_repo(kernel, {"drivers/Makefile": "# drivers\n", config: "CONFIG_BASE=y\n",
                       "net/ipv4/Kconfig": "config TCP_CONG_BIC\n"})
    work = tmp_path / "work"
    (work / "sdk-only").mkdir(parents=True)
    (work / "sdk-only/sdk").symlink_to(sdk)
    monkeypatch.setenv("ABK_FEATURE_SUPP_OP", "true")
    monkeypatch.setenv("ABK_FEATURE_USE_NETWORKING", "true")
    packs = [prepare.discover_packs(path, url)[0] for path, url in prepare.builtin_repositories()]
    assert {p.module_id for p in packs} == {"abk_oneplus_8e", "abk_networking"}
    external = tmp_path / "external"
    shutil.copytree(SCRIPT.parents[2] / "build-modules/oplus_bbr", external)
    conflicting = prepare.discover_packs(external, "external")
    with pytest.raises(prepare.BuildPreparationError, match="CONFIG_TCP_CONG"):
        prepare.apply_patchpacks(None, kernel, packs + conflicting, "6.1", "118", work)
    assert not git(kernel, "status", "--porcelain")
    applied = prepare.apply_patchpacks(None, kernel, packs, "6.1", "118", work)
    assert len(applied) == 2
    assert (kernel / "drivers/hmbird_patch.c").is_file()
    assert "obj-y += hmbird_patch.o" in (kernel / "drivers/Makefile").read_text()
    assert "CONFIG_TCP_CONG_BBR=y" in (kernel / config).read_text()


def test_rootless_oplus_uses_sdk_without_external_urls(tmp_path, monkeypatch):
    sdk = SCRIPT.parents[3] / "NyaSU" / "sdk"
    if not sdk.exists():
        pytest.skip("Requires a sibling NyaSU checkout")
    work = tmp_path / "work"
    (work / "sdk-only").mkdir(parents=True)
    (work / "sdk-only/sdk").symlink_to(sdk)
    config = "arch/arm64/configs/gki_defconfig"
    kernel = tmp_path / "common"
    init_repo(kernel, {"drivers/Makefile": "# drivers\n", config: "CONFIG_BASE=y\n"})
    monkeypatch.setenv("ABK_TARGET", "oneplus")
    monkeypatch.setenv("ANDROID_VERSION", "android14")
    monkeypatch.setenv("ABK_FEATURE_USE_OPLUS_PROXY", "true")
    monkeypatch.setenv("ABK_FEATURE_USE_OPLUS_BBR", "true")
    args = dict(root_solution="None", kernel_root=tmp_path, nyasu_root=tmp_path / "unused",
                modules_input="", kernel_version="6.1", sub_level="118", worktree_root=work)
    monkeypatch.setenv("CPU", "mt6991")
    with pytest.raises(prepare.BuildPreparationError, match="abk_oplus_proxy"):
        prepare.prepare_build(**args)
    monkeypatch.setenv("CPU", "sm8650")
    prepare.prepare_build(**args)
    text = (kernel / config).read_text()
    assert "CONFIG_TCP_CONG_BBR=y" in text and "CONFIG_IP_SET_MAX=65534" in text
    assert not (tmp_path / "unused").exists()


@pytest.mark.parametrize("variant", ["Official", "BakaSU", "SukiSU"])
def test_provider_catalog(variant):
    import json
    import re

    root = SCRIPT.parents[2] / "root-providers" / prepare.PROVIDERS[variant]
    props = (root / "module.prop").read_text()
    assert re.search(r"^rootCommit=[0-9a-f]{40}$", props, re.M)
    packs = prepare.discover_packs(root, "builtin", root_solution=variant)
    assert len(packs) == 1 and packs[0].sdk_enabled
    steps = json.loads((root / "patchpack.json").read_text())["steps"]
    assert all(s["op"] == "replace" and s["path"].startswith("KernelSU/kernel/") for s in steps)
    changes = "\n".join(s["new"] for s in steps)
    assert "com.abk.kernel" in changes
    assert "34e5e843952277759603cd0f949770b24c868530d80d7baeff08776a7e132b16" in changes


@pytest.mark.parametrize("target", ["gki", "custom_source", "oneplus"])
@pytest.mark.parametrize("variant", prepare.ROOT_SOLUTIONS)
def test_stage_catalog(target, variant):
    root = None
    packs = []
    if variant in prepare.PROVIDERS:
        root = prepare.CATALOG / "root-providers" / prepare.PROVIDERS[variant]
        packs = prepare.discover_packs(root, "local", root_solution=variant)
    packs = prepare.resolve_dependencies(packs, target, variant)
    plan = prepare.resolve_catalog(packs, target, variant, "6.1", root)
    kinds = {m.kind: m.module_id for m in plan}
    assert kinds["kernel"] == f"abk_kernel_{target}"
    assert kinds["packager"] == ("abk_packager_anykernel3" if target == "oneplus" else "abk_packager_bundle")
    assert ("root" in kinds) == (variant != "None")
    assert [m.module_id for m in plan].count("abk_control") == int(variant in prepare.PROVIDERS)


def test_module_constraints_apply_to_external_and_builtin(tmp_path):
    pack = tmp_path / "fix"
    pack.mkdir()
    (pack / "patchpack.json").write_text('{"format":1,"steps":[]}')
    base = "id=test_fix\nname=fix\nversion=1\nversionCode=1\nabkSchema=1\n"
    local = prepare.discover_packs(prepare.CATALOG / "build-modules" / "bbg", "local")

    def resolve(properties):
        (pack / "module.prop").write_text(base + properties)
        external = prepare.discover_packs(pack, "external")
        return prepare.resolve_catalog(local + external, "gki", "None", "6.1")

    assert resolve("abkType=fix\ndepends=abk_bbg\nabkMinVersions=abk_bbg:100")[-1].kind == "fix"
    for invalid in ("abkType=root", "abkType=packager", "abkType=kernel", "abkType=unknown",
                    "abkKernels=5.10", "abkTargets=oneplus", "abkRoots=NyaSU", "conflicts=abk_bbg",
                    "depends=missing", "abkMinVersions=abk_bbg:101", "id=other", "abkSchema=8"):
        with pytest.raises(prepare.BuildPreparationError):
            resolve(invalid)


@pytest.mark.parametrize("variant", prepare.PROVIDERS)
def test_provider_control_manifest_and_access_scope(tmp_path, variant):
    sdk = SCRIPT.parents[3] / "NyaSU"
    catalog = prepare.CATALOG / "root-providers" / prepare.PROVIDERS[variant]
    metadata = prepare.read_manifest(catalog).props
    if not (sdk / ".git").exists():
        pytest.skip("Requires a sibling NyaSU checkout")
    provider = tmp_path / variant
    (provider / "kernel").mkdir(parents=True)
    prepare.stage_provider_control(provider, sdk, metadata["abkControlAdapter"])
    feature, = prepare.discover_packs(prepare.CATALOG / "build-modules/ntsync", "local")
    prepare.prepare_control(provider, [(feature, [])], "6.1", "118", tmp_path / "work",
                            variant=variant, branch=metadata["rootCommit"])
    control = provider / "kernel/abk_control"
    manifest = (control / "build_manifest.c").read_text()
    assert f'.kernelsu_variant = "{variant}"' in manifest
    assert metadata["rootCommit"] in manifest and "abk_ntsync" in manifest
    assert metadata["id"] not in manifest
    assert "do_abk_control_get_status" in (control / "bridge.h").read_text()
    bridge = (prepare.CONTROL_PACK / "patchpack.json").read_text()
    assert bridge.count(".perm_check = abk_control_allowed") == 2
    access = (control / "access.h").read_text()
    patch = (catalog / "patchpack.json").read_text()
    assert "only_root()" in access and "manager_or_root" not in access
    if variant == "BakaSU":
        assert "ksu_get_manager_signature_index_by_appid((u16)appid) == 1" in access
        assert "abk ? 1 : 0" in patch
    else:
        assert "abk_manager_uid(current_uid().val)" in access
        assert "static inline bool abk_manager_uid" in patch


@pytest.mark.parametrize("variant", ["None", "NyaSU"])
def test_control_cannot_be_injected_by_external_packs(tmp_path, variant):
    external = tmp_path / "copy"
    shutil.copytree(prepare.CONTROL_PACK, external)
    packs = prepare.discover_packs(external, "external", root_solution=variant)
    with pytest.raises(prepare.BuildPreparationError, match="abk_control"):
        prepare.resolve_catalog(packs, "gki", variant, "6.1")


def test_none_does_not_prepare_control(tmp_path, monkeypatch):
    def unexpected(*args, **kwargs):
        pytest.fail("None must not prepare ABK Control")
    monkeypatch.setattr(prepare, "stage_provider_control", unexpected)
    monkeypatch.setattr(prepare, "prepare_control", unexpected)
    monkeypatch.setattr(prepare, "builtin_repositories", lambda: [])
    prepare.prepare_build(root_solution="None", kernel_root=tmp_path, nyasu_root=tmp_path / "unused",
                          modules_input="", kernel_version="6.1", sub_level="118", worktree_root=tmp_path / "work")
    assert not list(tmp_path.iterdir())


def dependency_fixture(directory, module_id, props=""):
    directory.mkdir(parents=True)
    (directory / "module.prop").write_text(f"id={module_id}\nversionCode=20\n{props}\n")
    (directory / "patchpack.json").write_text('{"format":1,"steps":[]}')
    return prepare.discover_packs(directory, "local")[0]


def test_recursive_dependencies_and_explicit_selection(tmp_path, monkeypatch):
    monkeypatch.setattr(prepare, "CATALOG", tmp_path)
    root = dependency_fixture(tmp_path / "external", "root_module", "depends=a,b")
    builtins = tmp_path / "build-modules"
    dependency_fixture(builtins / "one", "a", "depends=shared")
    dependency_fixture(builtins / "two", "b", "depends=shared")
    leaf = dependency_fixture(builtins / "three", "shared")
    assert list(prepare.builtin_repositories()) == []
    for initial in [[root], [root, leaf], [leaf, root]]:
        result = prepare.resolve_dependencies(initial, "gki", "None")
        assert [p.module_id for p in result] == ["shared", "a", "b", "root_module"]
    dependency_fixture(builtins / "duplicate", "shared")
    with pytest.raises(prepare.BuildPreparationError, match="id 重复"):
        prepare.resolve_dependencies([root], "gki", "None")


def test_cycle_and_missing_dependency_show_chain(tmp_path):
    a = dependency_fixture(tmp_path / "one", "a", "depends=b")
    b = dependency_fixture(tmp_path / "two", "b", "depends=c")
    with pytest.raises(prepare.BuildPreparationError, match="a → b → c"):
        prepare.resolve_dependencies([a, b], "gki", "None")
    c = dependency_fixture(tmp_path / "three", "c", "depends=a")
    with pytest.raises(prepare.BuildPreparationError, match="a → b → c → a"):
        prepare.resolve_dependencies([a, b, c], "gki", "None")


@pytest.mark.parametrize("dep,extra,reason", [
    ("abk_control", "", "保留"),
    ("abk_oplus_bbr", "", "abkTargets"),
    ("abk_networking", "conflicts=abk_networking", "冲突"),
    ("abk_networking", "abkMinVersions=abk_networking:101", "versionCode"),
])
def test_validate_auto_dependencies(tmp_path, dep, extra, reason):
    pack = dependency_fixture(tmp_path / "external", "example", f"depends={dep}\n{extra}")
    result = prepare.resolve_dependencies([pack], "gki", "None")
    with pytest.raises(prepare.BuildPreparationError, match=reason):
        prepare.resolve_catalog(result, "gki", "None", "6.1")


@pytest.mark.parametrize("version", [3, 4])
def test_dependency_index_in_sync(version):
    overlay = (prepare.CATALOG / f"overlay-v{version}.yaml").read_text()
    assert "# BEGIN module index\n" + prepare.overlay_index(version) + "# END module index" in overlay


def test_provider_policy_requires_matching_reviewed_module(tmp_path):
    other = dependency_fixture(tmp_path / "other", "other", "abkProviderPolicy=abk_fido_key")
    with pytest.raises(prepare.BuildPreparationError, match="未审核"):
        prepare.reviewed_policy(other)
    fido = dependency_fixture(tmp_path / "fido", "abk_fido_key", "abkProviderPolicy=abk_fido_key")
    assert prepare.reviewed_policy(fido)["path"] == "KernelSU/kernel/selinux/rules.c"


def test_settings_absent_is_noop(tmp_path):
    pack, = prepare.discover_packs(prepare.CATALOG / "build-modules/bbg", "local")
    prepare.stage_plugin_settings(tmp_path, None, [(pack, [])], tmp_path)
    assert not list(tmp_path.iterdir())


def test_settings_rejects_unrecognized_transport(tmp_path):
    core = tmp_path / "core.c"
    core.write_text("unsupported")
    with pytest.raises(prepare.BuildPreparationError):
        prepare.attach_plugin_transport(core)
    assert core.read_text() == "unsupported"


@pytest.mark.parametrize("variant", prepare.ROOT_SOLUTIONS)
def test_plugin_settings_across_providers(tmp_path, variant):
    import os
    sdk = Path(os.getenv("ABK_TEST_SDK_REPO", SCRIPT.parents[3] / "NyaSU"))
    if not (sdk / "sdk/ksuhook/plugin_settings.py").is_file():
        pytest.skip("Requires a NyaSU checkout with plugin settings SDK v1")
    plugin = tmp_path / "demo"
    plugin.mkdir()
    (plugin / "module.prop").write_text("id=demo\nabkSettings=settings.json\nabkControlApi=1\n")
    (plugin / "patchpack.json").write_text('{"format":1,"steps":[]}')
    (plugin / "settings.json").write_text(
        '{"schema":1,"title":"Demo","groups":[{"id":"main","title":"Main","items":'
        '[{"id":"flag","title":"Flag","type":"switch","default":false}]}]}')
    pack, = prepare.discover_packs(plugin, "test", root_solution=variant)
    kernel = tmp_path / "common"
    (kernel / "drivers").mkdir(parents=True)
    (kernel / "drivers/Makefile").write_text("# drivers\n")
    provider = None
    if variant != "None":
        provider = tmp_path / "provider"
        if variant == "NyaSU":
            shutil.copytree(sdk / "kernel/abk_control", provider / "kernel/abk_control")
        else:
            path = prepare.CATALOG / "root-providers" / prepare.PROVIDERS[variant]
            (provider / "kernel").mkdir(parents=True)
            prepare.stage_provider_control(provider, sdk, prepare.read_manifest(path).props["abkControlAdapter"])
    prepare.stage_plugin_settings(kernel, provider, [(pack, [])], sdk)
    directory = kernel / "drivers/abk_plugins"
    assert '"demo"' in (directory / "settings.inc").read_text()
    assert (directory / "standalone.c").exists() == (provider is None)
    if provider:
        source = (provider / "kernel/abk_control/core.c").read_text()
        assert "abk_plugins_snapshot()" in source and "abk_plugins_command(command)" in source
    else:
        for name in ("selinux.c", "abk_manager.c", "abk_selinux.h", "abk_manager.h",
                     "abk_selinux_context.h", "identity.generated.h"):
            assert (directory / name).is_file(), name
        makefile = (directory / "Makefile").read_text()
        assert "security/selinux" in makefile
        assert "selinux.o" in makefile and "abk_manager.o" in makefile
        identity = (directory / "identity.generated.h").read_text()
        assert '#define ABK_MANAGER_PACKAGE "com.abk.kernel"' in identity
        assert '#define ABK_MANAGER_CERT_SIZE 1407' in identity
        assert '34e5e843952277759603cd0f949770b24c868530d80d7baeff08776a7e132b16' in identity


def test_settings_manager_identity_header_rejects_invalid_env(monkeypatch):
    monkeypatch.setenv("ABK_MANAGER_PACKAGE", "bad package!")
    with pytest.raises(prepare.BuildPreparationError):
        prepare.manager_identity_header()
    monkeypatch.setenv("ABK_MANAGER_PACKAGE", "com.abk.kernel")
    monkeypatch.setenv("ABK_MANAGER_CERT_SIZE", "0")
    with pytest.raises(prepare.BuildPreparationError):
        prepare.manager_identity_header()
    monkeypatch.setenv("ABK_MANAGER_CERT_SIZE", "1407")
    monkeypatch.setenv("ABK_MANAGER_CERT_SHA256", "abc")
    with pytest.raises(prepare.BuildPreparationError):
        prepare.manager_identity_header()


def test_settings_selinux_context_rewrite(tmp_path):
    test = Path(__file__).with_name("abk_selinux_context_test.c")
    include = prepare.CATALOG / "control-modules/abk_control/plugins"
    exe = tmp_path / "abk_selinux_context_test"
    result = subprocess.run(["cc", "-Wall", "-Wextra", f"-I{include}", str(test), "-o", str(exe)],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    assert subprocess.run([str(exe)], capture_output=True, text=True).returncode == 0


@pytest.mark.parametrize("sdk_only", [False, True])
def test_nyasu_checkout_uses_catalog_commit(tmp_path, monkeypatch, sdk_only):
    remote = tmp_path / "remote"
    init_repo(remote, {"sdk/version": "pinned", "kernel/version": "pinned"})
    commit = git(remote, "rev-parse", "HEAD")
    (remote / "sdk/version").write_text("newer")
    git(remote, "commit", "-am", "advance main")
    catalog = tmp_path / "build-catalog/nyasu"
    catalog.mkdir(parents=True)
    manifest = catalog / "module.prop"
    monkeypatch.setattr(prepare, "CATALOG", tmp_path)
    monkeypatch.setattr(prepare, "NYASU_REPOSITORY", remote.as_uri())
    dest = tmp_path / "checkout"
    for ref in ("main", commit):
        manifest.write_text(f"id=abk_root_nyasu\nabkType=root\nrootCommit={ref}\n")
        if ref == "main":
            with pytest.raises(prepare.BuildPreparationError, match="rootCommit"):
                prepare.checkout_nyasu(dest, sdk_only=sdk_only)
    assert prepare.checkout_nyasu(dest, sdk_only=sdk_only) == commit
    assert (dest / "sdk/version").read_text() == "pinned"
    assert (dest / "kernel/version").exists() == (not sdk_only)

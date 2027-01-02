#!/usr/bin/env python3
"""Prepare the selected root solution and selected module patch worktrees."""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
from functools import partial
import subprocess
import sys
import tempfile
from dataclasses import dataclass
from pathlib import Path
from urllib.parse import urlparse


NYASU_REPOSITORY = "https://github.com/xingguangcuican6666/NyaSU.git"
GIT_NAME = "ABK build orchestrator"
GIT_EMAIL = "abk-build@localhost"


class BuildPreparationError(RuntimeError):
    pass


@dataclass(frozen=True)
class ModulePack:
    root: Path
    repository_root: Path
    module_id: str
    repository_url: str
    sdk_enabled: bool = True
    declarative: bool = False


def run(command: list[str], *, cwd: Path | None = None, check: bool = True) -> subprocess.CompletedProcess[str]:
    try:
        return subprocess.run(
            command,
            cwd=cwd,
            check=check,
            text=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
        )
    except subprocess.CalledProcessError as exc:
        output = (exc.stdout or "").strip()
        rendered = " ".join(command)
        raise BuildPreparationError(f"命令失败: {rendered}\n{output}") from exc


def git(repo: Path, *args: str, check: bool = True) -> str:
    result = run(["git", "-C", str(repo), *args], check=check)
    return result.stdout.strip()


def select_children(repository: Path, selector: str) -> None:
    """Restrict the temporary checkout before the SDK plans patches."""
    path = repository / "patchpack.json"
    if path.is_symlink() or not path.is_file():
        raise BuildPreparationError("子模块选择需要仓库根目录的 patchpack.json")
    spec = json.loads(path.read_text(encoding="utf-8"))
    steps = spec["steps"]
    selected = set(selector.split(","))
    available = {step["child"] for step in steps if "child" in step}
    if "" in selected or not selected <= available:
        raise BuildPreparationError(f"无效子模块: {sorted(selected - available)}")
    spec["steps"] = [step for step in steps if "child" not in step or step["child"] in selected]
    for step in spec["steps"]:
        if "child" in step:
            # Explicit selection enables optional children, as in SDK single-child mode.
            step.pop("option", None)
    path.write_text(json.dumps(spec, ensure_ascii=False), encoding="utf-8")


def parse_repository_urls(raw: str) -> list[str]:
    """Parse the new line-delimited repository input without shell syntax."""
    urls: list[str] = []
    seen: set[str] = set()
    for line_number, line in enumerate(raw.replace("\r", "").splitlines(), start=1):
        url = line.strip()
        if not url or url.startswith("#"):
            continue
        if any(char.isspace() for char in url):
            raise BuildPreparationError(f"模块仓库第 {line_number} 行包含空白字符: {url}")
        parsed = urlparse(url)
        valid = parsed.scheme in {"https", "http", "ssh", "git"} and bool(parsed.netloc)
        valid = valid or url.startswith("git@") and ":" in url
        if not valid:
            raise BuildPreparationError(f"不支持的 NyaSU 模块仓库地址: {url}")
        if url in seen:
            raise BuildPreparationError(f"NyaSU 模块仓库地址重复: {url}")
        seen.add(url)
        urls.append(url)
    return urls


def safe_name(value: str) -> str:
    name = re.sub(r"[^A-Za-z0-9._-]+", "_", value).strip("._-")
    return name[:64] or "module"


CATALOG = Path(__file__).resolve().parents[2]


@dataclass(frozen=True)
class Manifest:
    module_id: str
    kind: str
    props: dict[str, str]

    def items(self, name: str) -> tuple[str, ...]:
        return tuple(v.strip() for v in self.props.get(name, "").split(",") if v.strip())

    def accepts(self, key: str, value: str) -> bool:
        allowed = self.items(key)
        return not allowed or value in allowed


def read_manifest(directory: Path) -> Manifest:
    path = directory / "module.prop"
    if not path.exists():
        return Manifest(safe_name(directory.name), "fix", {})
    props = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        key, sep, value = line.partition("=")
        if not sep:
            continue
        key = key.strip()
        if key in props:
            raise BuildPreparationError(f"{path}: 重复字段 {key}")
        props[key] = value.strip()
    module_id = props.get("id", "")
    kind = props.get("abkType", "feature")
    if not re.fullmatch(r"[a-zA-Z0-9_.-]+", module_id):
        raise BuildPreparationError(f"{path}: 缺少或无效的 id")
    if props.get("abkSchema", "1") != "1" or kind not in {"kernel", "root", "feature", "fix", "packager"}:
        raise BuildPreparationError(f"{path}: 不支持的模块协议或类型")
    if "abkSchema" in props and not (props.get("name") and props.get("version") and
                                      re.fullmatch("[0-9]+", props.get("versionCode", ""))):
        raise BuildPreparationError(f"{path}: 需要 name、version 和整数 versionCode")
    return Manifest(module_id, kind, props)


def provider_catalog():
    providers = {}
    for path in sorted((CATALOG / "root-providers").glob("*/module.prop")):
        meta = read_manifest(path.parent)
        variant = meta.props.get("abkVariant")
        if meta.kind != "root" or not variant or variant in (*providers, "NyaSU", "None"):
            raise BuildPreparationError(f"{path}: Root 实现声明无效或重复")
        providers[variant] = path.parent.name
    return providers


CONTROL_PACK = CATALOG / "control-modules/abk_control"
PROVIDERS = provider_catalog()
ROOT_SOLUTIONS = ("None", "NyaSU", *PROVIDERS)


def builtin_index() -> dict[str, Path]:
    """Index trusted local modules by manifest id, not by directory or URL."""
    index = {}
    for group in ("build-modules", "control-modules"):
        for path in sorted((CATALOG / group).glob("*/module.prop")):
            meta = read_manifest(path.parent)
            if meta.module_id in index:
                raise BuildPreparationError(f"内建模块 id 重复: {meta.module_id}")
            index[meta.module_id] = path.parent
    return index


def stage_manifests(target: str, variant: str):
    for path in sorted((CATALOG / "build-catalog").glob("*/module.prop")):
        meta = read_manifest(path.parent)
        if meta.accepts("abkTargets", target) and meta.props.get("abkVariant", variant) == variant:
            yield meta


def builtin_url(directory: Path) -> str:
    repo = os.getenv("GITHUB_REPOSITORY", "NawaMochi/ABK")
    revision = os.getenv("GITHUB_SHA", "codex/abk-ui-build-flow")
    return f"https://github.com/{repo}/tree/{revision}/{directory.relative_to(CATALOG)}"


def resolve_dependencies(packs: list[ModulePack], target: str, variant: str) -> list[ModulePack]:
    """Expand explicit roots and stage dependencies without fetching unselected repositories."""
    index = builtin_index()
    available = {}
    for pack in packs:
        if pack.module_id in available:
            raise BuildPreparationError(f"模块 id 重复: {pack.module_id}")
        available[pack.module_id] = pack
    ordered = []
    done = set()
    stack = []

    def visit(module_id):
        if module_id in done:
            return
        chain = " → ".join([*stack, module_id])
        if module_id in stack:
            raise BuildPreparationError(f"模块依赖成环: {chain}")
        if len(stack) >= 128:
            raise BuildPreparationError(f"模块依赖过深: {chain}")
        pack = available.get(module_id)
        if pack is None:
            directory = index.get(module_id)
            if directory is None:
                raise BuildPreparationError(f"缺少补丁依赖: {chain}")
            found = discover_packs(directory, builtin_url(directory), root_solution=variant)
            if len(found) != 1 or found[0].module_id != module_id:
                raise BuildPreparationError(f"依赖模块不可用: {chain}")
            pack = available[module_id] = found[0]
            print(f"自动依赖: {chain}")
        meta = read_manifest(pack.root)
        if stack and meta.kind not in {"feature", "fix"}:
            raise BuildPreparationError(f"依赖不能替换构建阶段: {chain}")
        stack.append(module_id)
        for dep in meta.items("depends"):
            visit(dep)
        stack.pop()
        done.add(module_id)
        ordered.append(pack)

    for stage in stage_manifests(target, variant):
        stack.append(stage.module_id)
        for dep in stage.items("depends"):
            visit(dep)
        stack.pop()
    for pack in packs:
        visit(pack.module_id)
    return ordered


def resolve_catalog(packs: list[ModulePack], target: str, variant: str, kernel: str | None,
                    provider_pack: Path | None = None) -> list[Manifest]:
    """Validate before staging edits. Matrix planning defers kernel and CPU checks to each row."""
    selected = list(stage_manifests(target, variant))
    for pack in packs:
        meta = read_manifest(pack.root)
        if meta.module_id == "abk_control" and (pack.root != CONTROL_PACK or provider_pack is None):
            raise BuildPreparationError("abk_control 是保留的内建模块")
        if meta.kind not in {"feature", "fix"} and not (
            meta.kind == "root" and provider_pack == pack.root and meta.props.get("abkVariant") == variant
        ):
            raise BuildPreparationError(f"{pack.module_id}: 不能从补丁模块替换构建阶段")
        selected.append(meta)
    by_id = {m.module_id: m for m in selected}
    if len(by_id) != len(selected):
        raise BuildPreparationError("模块 id 重复")
    for kind, expected in (("kernel", 1), ("packager", 1), ("root", int(variant != "None"))):
        if sum(m.kind == kind for m in selected) != expected:
            raise BuildPreparationError(f"{target}/{variant}: 需要 {expected} 个 {kind} 模块")
    for m in selected:
        for field, value in (("abkTargets", target), ("abkKernels", kernel), ("abkRoots", variant)):
            if value is not None and not m.accepts(field, value):
                raise BuildPreparationError(f"{m.module_id}: {field} 不支持 {value}")
        if kernel is not None and any(os.getenv("CPU", "").startswith(prefix) for prefix in m.items("abkExcludeCpuPrefix")):
            raise BuildPreparationError(f"{m.module_id}: 不支持当前 CPU")
        conflicts = set(m.items("conflicts")).intersection(by_id)
        if conflicts:
            raise BuildPreparationError(f"{m.module_id}: 模块冲突 {sorted(conflicts)}")
        for dep in m.items("depends"):
            if dep not in by_id or by_id[dep].kind not in {"feature", "fix"}:
                raise BuildPreparationError(f"{m.module_id}: 缺少补丁依赖 {dep}")
        for rule in m.items("abkMinVersions"):
            dep, _, minimum = rule.partition(":")
            actual = by_id[dep].props.get("versionCode", "") if dep in by_id else ""
            if not (minimum.isdecimal() and actual.isdecimal() and int(actual) >= int(minimum)):
                raise BuildPreparationError(f"{m.module_id}: 需要 {dep} versionCode >= {minimum}")
    return selected


def discover_packs(
    repository_root: Path,
    repository_url: str,
    *,
    root_solution: str = "NyaSU",
) -> list[ModulePack]:
    """Discover SDK packs and patch-only modules at a repository root or one level below it."""
    if root_solution not in ROOT_SOLUTIONS:
        raise BuildPreparationError(f"不支持的 Root 方案: {root_solution}")

    def module_kind(path: Path) -> tuple[bool, bool]:
        has_module_prop = (path / "module.prop").is_file()
        has_hooks = (path / "hooks.toml").is_file()
        has_patches = (path / "patches").is_dir()
        if (path / "patchpack.json").is_file():
            if not has_module_prop:
                raise BuildPreparationError(f"声明式模块缺少 module.prop: {path}")
            return True, True
        if has_module_prop and (has_hooks or has_patches):
            return True, has_patches
        if has_hooks and not has_module_prop:
            raise BuildPreparationError(f"NyaSU SDK 模块缺少 module.prop: {path}")
        return False, has_patches

    root_sdk, root_patches = module_kind(repository_root)
    if root_sdk or root_patches:
        roots = [repository_root]
    else:
        roots = []
        for child in sorted(repository_root.iterdir(), key=lambda item: item.name):
            if not child.is_dir() or child.name == ".git":
                continue
            is_sdk, has_patches = module_kind(child)
            if is_sdk or has_patches:
                roots.append(child)

    packs: list[ModulePack] = []
    found_module_root = False
    for root in roots:
        sdk_enabled, has_patches = module_kind(root)
        found_module_root = True
        if root_solution == "None" and not has_patches:
            continue
        if sdk_enabled:
            module_id = read_manifest(root).module_id
        else:
            module_id = safe_name(root.name)
        packs.append(ModulePack(
            root, repository_root, module_id, repository_url, sdk_enabled,
            declarative=(root / "patchpack.json").is_file(),
        ))

    if not packs:
        if root_solution == "None" and found_module_root:
            print(f"None Root 方案忽略没有 Linux 补丁的模块仓库: {repository_url}")
            return []
        expected = "patches/ 目录" if root_solution == "None" else "SDK 模块或 patches/ 目录"
        raise BuildPreparationError(
            f"模块仓库没有可用的 {expected}（仓库根或其直接子目录均未找到）: {repository_url}"
        )
    return packs


def read_sublevel(kernel_root: Path) -> str:
    common = kernel_root / "common"
    source_root = common if (common / "Makefile").is_file() else kernel_root
    makefile = source_root / "Makefile"
    if not makefile.is_file():
        raise BuildPreparationError(f"无法从源码读取内核 SUBLEVEL: {makefile}")
    match = re.search(r"^SUBLEVEL\s*=\s*(\d+)\s*$", makefile.read_text(errors="replace"), re.M)
    if not match:
        raise BuildPreparationError(f"Makefile 中没有数字 SUBLEVEL: {makefile}")
    return match.group(1)


def find_kernel_repo(kernel_root: Path) -> Path:
    """Select the actual Git tree which owns the Linux kernel drivers directory."""
    candidates = [kernel_root / "common", kernel_root]
    for candidate in candidates:
        if not (candidate / "drivers" / "Makefile").is_file():
            continue
        result = run(["git", "-C", str(candidate), "rev-parse", "--show-toplevel"], check=False)
        if result.returncode == 0 and Path(result.stdout.strip()).resolve() == candidate.resolve():
            return candidate.resolve()
    raise BuildPreparationError(
        f"找不到包含 drivers/Makefile 的内核 Git 工作树: {kernel_root}"
    )


def matching_patch_files(pack: ModulePack, kernel_version: str, sub_level: str) -> list[Path]:
    # These values become directory names under an untrusted module repository.
    # Keep the accepted kernel-line/sublevel syntax narrow so crafted inputs
    # cannot make patch discovery walk outside the module's patches/ directory.
    if not re.fullmatch(r"\d+\.\d+", kernel_version):
        raise BuildPreparationError(f"无效的内核版本线: {kernel_version}")
    if not re.fullmatch(r"\d+", sub_level):
        raise BuildPreparationError(f"无效的内核补丁等级: {sub_level}")
    patch_root = pack.root / "patches"
    if patch_root.is_symlink():
        raise BuildPreparationError(f"模块 patches/ 目录不能是符号链接: {patch_root}")
    directories = [
        patch_root / "common",
        patch_root / kernel_version,
        patch_root / f"{kernel_version}.{sub_level}",
    ]
    result: list[Path] = []
    seen: set[Path] = set()
    for directory in directories:
        if not directory.is_dir():
            continue
        if directory.is_symlink():
            raise BuildPreparationError(f"Linux 补丁目录不能是符号链接: {directory}")
        for path in sorted(directory.glob("*.patch"), key=lambda item: item.name):
            if path.is_symlink():
                raise BuildPreparationError(f"Linux 补丁不能是符号链接: {path}")
            resolved = path.resolve()
            try:
                resolved.relative_to(pack.root.resolve())
            except ValueError as exc:
                raise BuildPreparationError(f"Linux 补丁路径越出模块目录: {path}") from exc
            if resolved in seen:
                continue
            seen.add(resolved)
            result.append(path)
    return result


def configure_git_identity(repo: Path) -> None:
    git(repo, "config", "user.name", GIT_NAME)
    git(repo, "config", "user.email", GIT_EMAIL)


def ensure_clean(repo: Path, label: str) -> str:
    status = git(repo, "status", "--porcelain")
    if status:
        raise BuildPreparationError(f"{label} 必须在创建 NyaSU worktree 前保持干净:\n{status}")
    return git(repo, "rev-parse", "HEAD")


def create_worktree(repo: Path, path: Path, branch: str, base: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    git(repo, "worktree", "add", "-b", branch, str(path), base)
    configure_git_identity(path)


def cleanup_stale_module_worktrees(repo: Path, worktree_parent: Path, branch_prefix: str) -> None:
    """Remove only worktrees and branches owned by this build helper."""
    worktree_parent = worktree_parent.resolve()
    registered_paths: list[Path] = []
    for line in git(repo, "worktree", "list", "--porcelain").splitlines():
        if not line.startswith("worktree "):
            continue
        path = Path(line.removeprefix("worktree ")).resolve()
        try:
            path.relative_to(worktree_parent)
        except ValueError:
            continue
        registered_paths.append(path)

    for path in registered_paths:
        run(["git", "-C", str(repo), "worktree", "remove", "--force", str(path)], check=False)
    git(repo, "worktree", "prune")

    branches = git(
        repo,
        "for-each-ref",
        "--format=%(refname:short)",
        f"refs/heads/{branch_prefix}*",
    ).splitlines()
    for branch in branches:
        if branch.startswith(branch_prefix):
            git(repo, "branch", "-D", branch)


def commit_tree(worktree: Path, message: str) -> str:
    git(worktree, "add", "-A")
    git(worktree, "commit", "--allow-empty", "-m", message)
    return git(worktree, "rev-parse", "HEAD")


def apply_patch_file(worktree: Path, patch_file: Path, label: str) -> None:
    result = run(["git", "-C", str(worktree), "apply", "--check", str(patch_file)], check=False)
    if result.returncode != 0:
        raise BuildPreparationError(
            f"{label} 补丁无法应用: {patch_file}\n{result.stdout.strip()}"
        )
    run(["git", "-C", str(worktree), "apply", str(patch_file)])


def run_sdk(nyasu_root: Path, packs: list[ModulePack], output_patch: Path) -> None:
    sdk_packs = [pack for pack in packs if pack.sdk_enabled]
    if not sdk_packs:
        return
    sdk = nyasu_root / "sdk"
    if not (sdk / "ksuhook" / "__main__.py").is_file():
        raise BuildPreparationError(f"NyaSU 主分支没有 SDK 命令入口: {sdk}")
    common = [
        sys.executable,
        "-m",
        "ksuhook",
    ]
    pack_args = [str(pack.root) for pack in sdk_packs]
    for command in ("validate", "plan"):
        run(common + [command, "--repo", str(nyasu_root), "--packs", *pack_args], cwd=sdk, check=True)
    run(
        common + ["generate", "--repo", str(nyasu_root), "--packs", *pack_args, "--out", str(output_patch)],
        cwd=sdk,
        check=True,
    )
    if not output_patch.is_file():
        raise BuildPreparationError("NyaSU SDK generate 未生成汇总补丁")


def merge_module_commit(repo: Path, commit: str, module_id: str, tree_name: str) -> None:
    result = run(
        ["git", "-C", str(repo), "merge", "--no-ff", "--no-edit", commit],
        check=False,
    )
    if result.returncode == 0:
        return
    paths = git(repo, "diff", "--name-only", "--diff-filter=U", check=False)
    git(repo, "merge", "--abort", check=False)
    conflicts = ", ".join(path for path in paths.splitlines() if path) or "（未能列出冲突路径）"
    raise BuildPreparationError(
        f"合并模块 {module_id} 的 {tree_name} 树失败，冲突文件: {conflicts}\n{result.stdout.strip()}"
    )


def integrate_nyasu(kernel_repo: Path, nyasu_root: Path) -> None:
    drivers = kernel_repo / "drivers"
    makefile = drivers / "Makefile"
    kconfig = drivers / "Kconfig"
    if not makefile.is_file() or not kconfig.is_file():
        raise BuildPreparationError(f"目标内核缺少 drivers/Makefile 或 drivers/Kconfig: {drivers}")

    link = drivers / "kernelsu"
    target = (nyasu_root / "kernel").resolve()
    if not target.is_dir():
        raise BuildPreparationError(f"NyaSU 源码缺少 kernel/ 目录: {target}")
    if link.is_symlink():
        if link.resolve() != target:
            raise BuildPreparationError(f"目标内核已有指向其他位置的 kernelsu symlink: {link}")
    elif link.exists():
        raise BuildPreparationError(f"目标内核已存在 kernelsu 路径: {link}")
    else:
        link.symlink_to(target, target_is_directory=True)

    make_line = "obj-$(CONFIG_KSU) += kernelsu/"
    make_text = makefile.read_text(encoding="utf-8")
    if make_line not in make_text.splitlines():
        makefile.write_text(make_text.rstrip() + "\n" + make_line + "\n", encoding="utf-8")

    config_line = 'source "drivers/kernelsu/Kconfig"'
    config_text = kconfig.read_text(encoding="utf-8")
    if config_line not in config_text.splitlines():
        endmenu = list(re.finditer(r"^endmenu\s*$", config_text, re.M))
        if endmenu:
            index = endmenu[-1].start()
            config_text = config_text[:index] + config_line + "\n" + config_text[index:]
        else:
            config_text = config_text.rstrip() + "\n" + config_line + "\n"
        kconfig.write_text(config_text, encoding="utf-8")


def prepare_module_worktrees(
    *,
    nyasu_root: Path | None,
    kernel_repo: Path,
    packs: list[ModulePack],
    sdk_patch: Path,
    kernel_version: str,
    sub_level: str,
    worktree_root: Path,
) -> None:
    kernel_base = ensure_clean(kernel_repo, "Linux kernel tree")
    nyasu_base: str | None = None
    if nyasu_root is not None:
        nyasu_base = ensure_clean(nyasu_root, "NyaSU clone")
        cleanup_stale_module_worktrees(nyasu_root, worktree_root / "nyasu", "abk/nyasu-module-")
    cleanup_stale_module_worktrees(kernel_repo, worktree_root / "linux", "abk/linux-module-")
    if nyasu_root is not None:
        configure_git_identity(nyasu_root)
    configure_git_identity(kernel_repo)

    nyasu_commits: list[tuple[str, str]] = []
    kernel_commits: list[tuple[str, str]] = []
    has_sdk_patch = sdk_patch.is_file() and sdk_patch.stat().st_size > 0
    for index, pack in enumerate(packs, start=1):
        branch_suffix = f"{index:03d}-{safe_name(pack.module_id)}"
        kernel_worktree = worktree_root / "linux" / branch_suffix
        kernel_branch = f"abk/linux-module-{branch_suffix}"

        if nyasu_root is not None and nyasu_base is not None and has_sdk_patch:
            nyasu_worktree = worktree_root / "nyasu" / branch_suffix
            nyasu_branch = f"abk/nyasu-module-{branch_suffix}"
            create_worktree(nyasu_root, nyasu_worktree, nyasu_branch, nyasu_base)
            apply_patch_file(nyasu_worktree, sdk_patch, f"模块 {pack.module_id} 的 SDK 汇总")
            nyasu_commit = commit_tree(
                nyasu_worktree,
                f"ABK: apply aggregated NyaSU SDK packs for {pack.module_id}",
            )
            nyasu_commits.append((pack.module_id, nyasu_commit))

        patch_files = matching_patch_files(pack, kernel_version, sub_level)
        if not patch_files:
            print(f"模块 {pack.module_id}: 没有匹配 {kernel_version}.{sub_level} 的 Linux 补丁")
            continue
        create_worktree(kernel_repo, kernel_worktree, kernel_branch, kernel_base)
        for patch_file in patch_files:
            print(f"模块 {pack.module_id}: 应用 Linux 补丁 {patch_file.relative_to(pack.root)}")
            apply_patch_file(kernel_worktree, patch_file, f"模块 {pack.module_id} 的 Linux")
        kernel_commit = commit_tree(kernel_worktree, f"ABK: apply Linux patches for {pack.module_id}")
        kernel_commits.append((pack.module_id, kernel_commit))

    if nyasu_root is not None:
        for module_id, commit in nyasu_commits:
            merge_module_commit(nyasu_root, commit, module_id, "NyaSU")
    for module_id, commit in kernel_commits:
        merge_module_commit(kernel_repo, commit, module_id, "Linux")


def builtin_repositories():
    """Select sources only. Both origins go through discover_packs and SDK planning."""
    for directory in sorted((CATALOG / "build-modules").iterdir()):
        key = directory.name
        if not (directory / "module.prop").is_file():
            continue
        meta = read_manifest(directory)
        if "abkFlag" not in meta.props and "abkInput" not in meta.props:
            continue  # Dependency-only module, no direct workflow switch.
        flag = meta.props.get("abkFlag", "")
        if not re.fullmatch(r"ABK_(FEATURE|BUILD)_[A-Z0-9_]+", flag):
            raise BuildPreparationError(f"{key}: 缺少有效的 abkFlag")
        if os.getenv(flag, "").lower() in (meta.items("abkValues") or ("true",)):
            yield directory, builtin_url(directory)


def host_operations(android, kernel, sublevel, operations, workspace):
    """Only build-host code is executable. No script path or argument comes from a pack."""
    scripts = Path(__file__).resolve().parent / "kernel-operations"
    checkout = scripts.parents[2]
    oplus = os.getenv("ABK_TARGET") == "oneplus"
    allowed = {"bbg", "oplus_zram", "oplus_lz4kd", "oplus_unicode"} if oplus else {
        "bbg", "networking", "zram", "ntsync", "virtualization", "rekernel"
    }
    unknown = operations - allowed
    if unknown:
        raise BuildPreparationError(f"构建目标不支持宿主操作: {sorted(unknown)}")

    def execute(name, tree):
        tree = tree.resolve()
        tmp = tree.parent / "resources"
        tmp.mkdir(exist_ok=True)
        config = tree / "arch/arm64/configs/gki_defconfig"
        slot = os.getenv("ABK_BUILD_VIRTUALIZATION_SUPPORT", "on")
        env = dict(os.environ, KERNEL_ROOT=str(tree.parent), COMMON_ROOT=str(tree),
                   DEFCONFIG=str(config), DEFCONFIG_PATH=str(config), RUNNER_TEMP=str(tmp),
                   WORKSPACE=str(workspace), GITHUB_WORKSPACE=str(checkout),
                   ABK_TARGET="oneplus" if oplus else "gki", ABK_ANDROID_VERSION=android,
                   ABK_KERNEL_VERSION=kernel, KERNEL_VERSION=kernel, ABK_SUB_LEVEL=sublevel,
                   ABK_VIRTUALIZATION_SUPPORT="on" if slot == "off" else slot,
                   ABK_DROIDSPACES_DEFAULT_REF="v7.5.0",
                   EFFECTIVE_USE_LZ4KD="true" if "oplus_lz4kd" in operations else "false",
                   GITHUB_ENV=str(tmp / "outputs"))
        env.pop("BASH_ENV", None)

        def script(filename, cwd=tree):
            subprocess.run(["bash", "-euo", "pipefail", str(scripts / (filename + ".sh"))],
                           cwd=cwd, env=env, check=True)

        if name in {"oplus_zram", "oplus_unicode"} and not (workspace / "kernel_patches").exists():
            run(["git", "clone", "--depth=1", "https://github.com/Xiaomichael/kernel_patches.git",
                 str(workspace / "kernel_patches")])
        if name == "virtualization":
            # .orig is often gitignored and absent from a detached worktree.
            shutil.copyfile(config, tmp / "defconfig.orig")
            env["ABK_DEFCONFIG_BASE"] = str(tmp / "defconfig.orig")
            script("virtualization_fetch")
            if os.getenv("GITHUB_ENV"):
                with Path(os.environ["GITHUB_ENV"]).open("a") as output:
                    for line in (tmp / "outputs").read_text().splitlines():
                        if line.startswith(("VIRTUALIZATION_PATCHES_REF=", "VIRTUALIZATION_PATCHES_SHA=")):
                            print(line, file=output)
            env["VIRTUALIZATION_SUPPORT_PATCHES"] = str(
                tmp / "virtualization-support-patches/Documentation/resources/kernel-patches/GKI")
        if name == "bbg":
            script("bbg", tree.parent)
            if oplus:
                script("oplus_bbg_config")
            return
        script(name, tree.parent if name == "rekernel" else tree)
        if name == "zram":
            script("zram_config", tree.parent)

    return {name: partial(execute, name) for name in allowed}


def checkout_nyasu(destination: Path, *, sdk_only: bool = False) -> str:
    """The same catalog revision supplies native NyaSU and SDK-only builds."""
    commit = read_manifest(CATALOG / "build-catalog/nyasu").props.get("rootCommit", "")
    if not re.fullmatch(r"[0-9a-f]{40}", commit):
        raise BuildPreparationError("NyaSU rootCommit 无效")
    destination.mkdir(parents=True)
    git(destination, "init", "-q")
    git(destination, "remote", "add", "origin", NYASU_REPOSITORY)
    if sdk_only:
        git(destination, "sparse-checkout", "set", "sdk")
    git(destination, "fetch", "--no-tags", "--depth=1", "origin", commit)
    git(destination, "checkout", "-B", "main", commit)
    if git(destination, "rev-parse", "HEAD") != commit:
        raise BuildPreparationError("NyaSU 源码版本不匹配")
    print(f"NyaSU {'SDK' if sdk_only else 'Root'}: {commit}")
    return commit


def checkout_provider(variant: str, destination: Path) -> tuple[Path, str]:
    # Only the checked-in catalog may choose an upstream or a manager patch.
    pack = Path(__file__).resolve().parents[2] / "root-providers" / PROVIDERS[variant]
    props = read_manifest(pack).props
    url, commit = props["rootRepository"], props["rootCommit"]
    if not url.startswith("https://") or not re.fullmatch("[a-f0-9]{40}", commit):
        raise BuildPreparationError(f"{variant} 源码地址或提交无效")
    if destination.exists() or destination.is_symlink():
        raise BuildPreparationError(f"Root 源码目录已存在: {destination}")
    run(["git", "clone", "--no-checkout", "--single-branch", "--branch", "main", url, str(destination)])
    git(destination, "checkout", "-B", "main", commit)
    if git(destination, "rev-parse", "HEAD").strip() != commit:
        raise BuildPreparationError(f"{variant} 源码版本不匹配")
    print(f"Root: {variant} {url}@{commit}")
    return pack, url


def reviewed_policy(pack: ModulePack):
    policy = read_manifest(pack.root).props.get("abkProviderPolicy")
    if not policy:
        return None
    path = CONTROL_PACK / "policies" / f"{pack.module_id}.json"
    if policy != pack.module_id or not path.is_file():
        raise BuildPreparationError(f"{pack.module_id}: 未审核的 Root 策略")
    step = json.loads(path.read_text())
    if step.get("op") != "replace" or not step["path"].startswith("KernelSU/"):
        raise BuildPreparationError(f"{pack.module_id}: 无效的 Root 策略")
    return step


def apply_patchpacks(
    nyasu: Path | None, kernel: Path, packs: list[ModulePack], kernel_version: str,
    sublevel: str, worktree_root: Path, *, provider: Path | None = None, provider_pack: Path | None = None,
) -> list[tuple[ModulePack, list[str]]]:
    """Plan Linux and NyaSU edits together, keeping each dependency group isolated."""
    worktree_root.mkdir(parents=True, exist_ok=True)
    sdk_root = nyasu or worktree_root / "sdk-only"
    if not nyasu and not sdk_root.exists():
        checkout_nyasu(sdk_root, sdk_only=True)
    sdk = sdk_root / "sdk"
    if not (sdk / "ksuhook" / "patchpack.py").is_file():
        raise BuildPreparationError("当前 NyaSU SDK 不支持 patchpack.json")
    android = os.environ.get("ABK_INPUT_ANDROID_VERSION") or os.environ.get("ANDROID_VERSION")
    if not android or not re.fullmatch(r"android[0-9]+", android):
        raise BuildPreparationError("缺少 Android 版本")
    sys.path.insert(0, str(sdk))
    try:
        from ksuhook import orchestrator as engine, patchpack
    finally:
        sys.path.pop(0)

    if not hasattr(patchpack, "ConfigMerge") or not hasattr(engine, "ordered_modules"):
        raise BuildPreparationError("当前 NyaSU SDK 缺少配置合并和模块依赖排序，请升级 SDK")
    repos = {"common": kernel}
    if provider is not None:
        if nyasu is not None or provider_pack is None:
            raise BuildPreparationError("只能同时选择一种 Root 实现")
        repos["KernelSU"] = provider
    elif nyasu:
        repos["KernelSU"] = nyasu
    by_root = {p.root: p for p in packs}
    applied = []
    with tempfile.TemporaryDirectory(prefix="sdk-", dir=worktree_root) as tmp:
        root = Path(tmp)
        (root / "common").symlink_to(kernel.resolve(), target_is_directory=True)
        try:
            modules = engine.discover_modules([p.root for p in packs if p.sdk_enabled])
            modules.extend(engine.ModuleInfo(p.root, p.module_id, 50, ())
                           for p in packs if not p.sdk_enabled)
            cycle = engine.detect_cycle(modules)
            if cycle:
                raise BuildPreparationError(f"模块依赖成环: {cycle}")
            plans = []
            operations = set()
            for group in engine.group_modules(modules):
                edits = {}
                for module in engine.ordered_modules(group.modules):
                    pack = by_root[module.root]
                    # NyaSU-specific hooks and policies do not target unrelated source trees.
                    provider_module = pack.root in (provider_pack, CONTROL_PACK)
                    allowed_repos = repos if provider is None or provider_module else {"common"}
                    children = []
                    before = sum(map(len, edits.values()))
                    if pack.declarative:
                        policy = reviewed_policy(pack) if provider and not provider_module else None
                        for repo, action in patchpack.plan(pack.root, root, android, kernel_version, print):
                            if repo not in allowed_repos:
                                if policy is None or action[1] != policy:
                                    continue
                                policy = None
                            if action[1]["op"] == "host":
                                operation = action[1]["name"]
                                if operation in operations:
                                    raise BuildPreparationError(f"重复的宿主操作: {operation}")
                                operations.add(operation)
                            edits.setdefault(repo, []).append(action)
                            child = action[1].get("child")
                            if child and child not in children:
                                children.append(child)
                        if policy is not None:
                            raise BuildPreparationError(f"{pack.module_id}: Root 策略缺失或内容不匹配")
                    for path in matching_patch_files(pack, kernel_version, sublevel):
                        edits.setdefault("common", []).append(path)
                    for path in module.patches_for(android, kernel_version):
                        if path.is_symlink() or not path.resolve().is_relative_to(pack.root.resolve()):
                            raise BuildPreparationError(f"非法补丁路径: {path}")
                        for repo, body in engine.route_patch(path.read_text(encoding="utf-8")).items():
                            if repo in allowed_repos:
                                edits.setdefault(repo, []).append(body)
                    if sum(map(len, edits.values())) > before or (nyasu and (pack.root / "hooks.toml").is_file()):
                        applied.append((pack, children))
                    print(f"{module.id}: {sum(map(len, edits.values())) - before} 个补丁步骤")
                plans.append((group.name, edits))

            handlers = host_operations(android, kernel_version, sublevel, operations, root)
            states = {}
            for name, repo in repos.items():
                configure_git_identity(repo)
                states[name] = engine.RepoState(name, repo, engine.snapshot_base(repo))
            pending = []
            for name, state in states.items():
                merged = root / "merged" / name
                state.worktree(merged)
                try:
                    configs = patchpack.ConfigMerge()
                    driver_lines = []
                    for index, (label, edits) in enumerate(plans):
                        if not edits.get(name):
                            continue
                        tree = root / str(index) / name
                        state.worktree(tree)
                        try:
                            original = patchpack.config_snapshot(tree) if name == "common" else None
                            makefile = tree / "drivers/Makefile"
                            initial = makefile.read_bytes() if name == "common" and makefile.is_file() else None
                            for item in edits[name]:
                                if isinstance(item, Path):
                                    apply_patch_file(tree, item, label)
                                elif isinstance(item, str):
                                    patch = root / "routed.patch"
                                    patch.write_text(item, encoding="utf-8")
                                    run(["git", "apply", "-p2", str(patch)], cwd=tree)
                                else:
                                    patchpack.apply_step(tree, item, run, handlers=handlers,
                                                         configs=configs, label=label)
                            if original is not None:
                                configs.collect(tree, original, label)
                            if initial and makefile.is_file() and not makefile.is_symlink():
                                updated = makefile.read_bytes()
                                if updated.startswith(initial) and updated != initial:
                                    driver_lines.extend(updated[len(initial):].splitlines(keepends=True))
                                    makefile.write_bytes(initial)
                            delta = state.diff(tree)
                        finally:
                            state.drop_worktree(tree)
                        if delta:
                            patch = root / "group.patch"
                            patch.write_text(delta, encoding="utf-8")
                            apply_patch_file(merged, patch, label)
                    if name == "common":
                        configs.write(merged)
                        if driver_lines:
                            makefile = merged / "drivers/Makefile"
                            if makefile.is_symlink() or not makefile.is_file():
                                raise BuildPreparationError("drivers/Makefile 合并冲突")
                            with makefile.open("ab") as stream:
                                stream.writelines(dict.fromkeys(driver_lines))
                    if name == "KernelSU" and nyasu is not None:
                        engine.configure_nyasu_manager(
                            merged, os.environ.get("ABK_MANAGER_CERT_SIZE", "1407"),
                            os.environ.get("ABK_MANAGER_CERT_SHA256", "34e5e843952277759603cd0f949770b24c868530d80d7baeff08776a7e132b16"),
                        )
                        hooks = [p for p in packs if p.sdk_enabled and (p.root / "hooks.toml").is_file()]
                        if hooks:
                            patch = root / "hooks.patch"
                            run_sdk(merged, hooks, patch)
                            apply_patch_file(merged, patch, "SDK")
                    delta = state.diff(merged)
                    if delta:
                        patch = root / f"{name}.patch"
                        patch.write_text(delta, encoding="utf-8")
                        run(["git", "apply", "--check", str(patch)], cwd=state.path)
                        pending.append((state.path, patch))
                finally:
                    state.drop_worktree(merged)
            for repo, patch in pending:
                run(["git", "apply", str(patch)], cwd=repo)
        except (engine.PatchError, OSError, ValueError, KeyError, TypeError, subprocess.CalledProcessError) as exc:
            raise BuildPreparationError(f"模块编排失败: {exc}") from exc
    return applied


def stage_provider_control(provider: Path, sdk_root: Path, adapter: str) -> None:
    """Use only the control implementation pinned by the local provider catalog."""
    if adapter not in {"identity", "signature"}:
        raise BuildPreparationError("未知的 ABK Control 身份适配器")
    commit = read_manifest(CONTROL_PACK).props["abkControlCommit"]
    if not re.fullmatch(r"[a-f0-9]{40}", commit):
        raise BuildPreparationError("ABK Control 提交无效")
    if run(["git", "-C", str(sdk_root), "cat-file", "-e", f"{commit}^{{commit}}"],
           check=False).returncode:
        git(sdk_root, "fetch", "--depth=1", "--no-tags", NYASU_REPOSITORY, commit)

    def source(path):
        return subprocess.run(["git", "-C", str(sdk_root), "show", f"{commit}:kernel/{path}"],
                              check=True, text=True, stdout=subprocess.PIPE).stdout

    kernel = provider / "kernel"
    control = kernel / "abk_control"
    control.mkdir()
    shutil.copyfile(CONTROL_PACK / f"{adapter}.h", control / "access.h")
    header = kernel / "include/linux/abk_control.h"
    header.parent.mkdir(parents=True, exist_ok=True)
    header.write_text(source("include/linux/abk_control.h"), encoding="utf-8")
    for name in ("core.c", "manifest.sh"):
        (control / name).write_text(source(f"abk_control/{name}"), encoding="utf-8")
    dispatch = source("supercall/dispatch.c")
    marker = "/* ABK_CONTROL_SUPERCALL_BRIDGE */"
    bridge, end, _ = dispatch.partition(marker)[2].partition("\n#endif")
    if dispatch.count(marker) != 1 or not end or bridge.count("static int do_abk_control_") != 2:
        raise BuildPreparationError("ABK Control 接口与固定版本不匹配")
    (control / "bridge.h").write_text("// SPDX-License-Identifier: GPL-2.0\n" + bridge + "\n", encoding="utf-8")


def attach_plugin_transport(core: Path) -> None:
    """Extend only the two operations behind the existing provider permission check."""
    text = core.read_text(encoding="utf-8")
    end = r'ret = abk_control_buf_append(&buf, "\n  ]\n}\n");'
    command = 'if (!strcmp(verb, "enable"))'
    if text.count(end) != 1 or text.count(command) != 1 or text.count("#include <linux/abk_control.h>") != 1:
        raise BuildPreparationError("ABK Control 版本不支持插件设置 v1")
    text = text.replace(end, r'''{
		char *plugins = abk_plugins_snapshot();

		ret = abk_control_buf_append(&buf, "\n  ],\n  \"abk_plugins\": ");
		if (!ret)
			ret = abk_control_buf_append(&buf, plugins ? plugins : "[]");
		kvfree(plugins);
		if (!ret)
			ret = abk_control_buf_append(&buf, "\n}\n");
	}''')
    # Forward the original bounded bytes before the old parser splits the buffer.
    marker = "cursor = strim(command);"
    if text.count(marker) != 1:
        raise BuildPreparationError("ABK Control 命令入口不匹配")
    text = text.replace(marker, '''if (!strncmp(command, "plugin ", 7)) {
		if (count >= sizeof(command) || memchr(command, 0, count))
			return -EINVAL;
		return abk_plugins_command(command);
	}
	''' + marker)
    text = text.replace("#include <linux/abk_control.h>",
                        "#include <linux/abk_control.h>\n#include <linux/abk_plugins_internal.h>")
    core.write_text(text, encoding="utf-8")


def manager_identity_header() -> str:
    """Compile the ABK manager package and certificate metadata into None builds."""
    values = {}
    env_path = CATALOG / "app/signing/abk-manager-cert.env"
    if env_path.is_file():
        for line in env_path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, _, value = line.partition("=")
            values[key.strip()] = value.strip().strip("'\"")
    package = os.getenv("ABK_MANAGER_PACKAGE") or values.get("ABK_MANAGER_PACKAGE", "com.abk.kernel")
    size = os.getenv("ABK_MANAGER_CERT_SIZE") or values.get("ABK_MANAGER_CERT_SIZE", "1407")
    digest = (os.getenv("ABK_MANAGER_CERT_SHA256") or
              values.get("ABK_MANAGER_CERT_SHA256",
                         "34e5e843952277759603cd0f949770b24c868530d80d7baeff08776a7e132b16")).lower()
    if not re.fullmatch(r"[A-Za-z0-9_.]+", package):
        raise BuildPreparationError(f"ABK 管理器包名无效: {package}")
    if not re.fullmatch(r"(?:0x[0-9a-fA-F]+|[0-9]+)", size):
        raise BuildPreparationError(f"ABK 管理器证书长度无效: {size}")
    size_value = int(size, 16) if size.lower().startswith("0x") else int(size, 10)
    if not 0 < size_value <= 65535:
        raise BuildPreparationError(f"ABK 管理器证书长度无效: {size}")
    if not re.fullmatch(r"[0-9a-f]{64}", digest):
        raise BuildPreparationError("ABK 管理器证书 SHA-256 无效")
    return (
        "// SPDX-License-Identifier: GPL-2.0\n"
        "#ifndef ABK_MANAGER_IDENTITY_GENERATED_H\n"
        "#define ABK_MANAGER_IDENTITY_GENERATED_H\n"
        f"#define ABK_MANAGER_PACKAGE \"{package}\"\n"
        f"#define ABK_MANAGER_CERT_SIZE {size_value}\n"
        f"#define ABK_MANAGER_CERT_SHA256 \"{digest}\"\n"
        "#endif\n"
    )


def stage_plugin_settings(kernel: Path, control_root: Path | None, applied, sdk_root: Path) -> None:
    packs = [(pack.root, read_manifest(pack.root).props) for pack, _ in applied]
    if not any("abkSettings" in props for _, props in packs):
        return
    sdk = sdk_root / "sdk"
    if not (sdk / "ksuhook/plugin_settings.py").is_file():
        raise BuildPreparationError("声明 abkSettings 需要支持插件设置 v1 的 SDK")
    # Run the build host SDK in isolation, without importing Python from plugin directories.
    script = ("import json,sys; from pathlib import Path; sys.path.insert(0,sys.argv[1]); "
              "from ksuhook.plugin_settings import generate; "
              "print(generate((Path(p),props) for p,props in json.load(sys.stdin)),end='')")
    result = subprocess.run([sys.executable, "-I", "-c", script, str(sdk.resolve())],
                            input=json.dumps([(str(p.resolve()), meta) for p, meta in packs]),
                            text=True, capture_output=True)
    if result.returncode:
        raise BuildPreparationError(f"插件设置声明无效: {result.stderr.strip()}")
    if not result.stdout:
        raise BuildPreparationError("插件设置清单为空")

    source = CONTROL_PACK / "plugins"
    directory = kernel / "drivers/abk_plugins"
    include = kernel / "include/linux"
    makefile = kernel / "drivers/Makefile"
    if any(p.is_symlink() for p in [kernel / "drivers", kernel / "include", include, makefile]):
        raise BuildPreparationError("插件设置目标路径不能是符号链接")
    directory.mkdir()
    include.mkdir(parents=True, exist_ok=True)
    for name, dest in (("abk_plugin.h", "abk_plugin.h"), ("internal.h", "abk_plugins_internal.h")):
        with (include / dest).open("xb") as stream:
            stream.write((source / name).read_bytes())
    shutil.copyfile(source / "core.c", directory / "core.c")
    (directory / "settings.inc").write_text(result.stdout, encoding="ascii")
    objects = ["core.o"]
    if control_root is not None:
        attach_plugin_transport(control_root / "kernel/abk_control/core.c")
        (directory / "Makefile").write_text("obj-y += " + " ".join(objects) + "\n")
    else:
        shutil.copyfile(source / "standalone.c", directory / "standalone.c")
        for name in ("selinux.c", "abk_manager.c", "abk_selinux.h", "abk_manager.h",
                     "abk_selinux_context.h"):
            shutil.copyfile(source / name, directory / name)
        (directory / "identity.generated.h").write_text(manager_identity_header(), encoding="ascii")
        objects.extend(["standalone.o", "selinux.o", "abk_manager.o"])
        includes = (
            "ccflags-y += -I$(srctree)/security/selinux -I$(srctree)/security/selinux/include"
            " -I$(objtree)/security/selinux"
            " -include $(srctree)/include/uapi/asm-generic/errno.h\n"
            "obj-y += " + " ".join(objects) + "\n"
        )
        (directory / "Makefile").write_text(includes, encoding="ascii")
    with makefile.open("a", encoding="utf-8") as stream:
        stream.write("\nobj-y += abk_plugins/\n")


def prepare_control(root_source, applied, kernel_version, sublevel, work, *, variant="NyaSU", branch="main"):
    """Freeze metadata before Kleaf or a clean build strips the runner environment."""
    work.mkdir(parents=True, exist_ok=True)
    rows = []
    for index, (pack, children) in enumerate(applied):
        directory = pack.root
        if not (directory / "module.conf").is_file():
            directory = work / f"metadata-{index}"
            directory.mkdir(exist_ok=True)
            props = {}
            prop = pack.root / "module.prop"
            if prop.is_file():
                for line in prop.read_text(encoding="utf-8").splitlines():
                    key, _, value = line.partition("=")
                    props[key.strip()] = value.strip()
            fields = {"ID": pack.module_id, "NAME": props.get("name") or pack.module_id,
                      "VERSION": props.get("version", ""), "DESCRIPTION": props.get("description", "")}
            (directory / "module.conf").write_text(
                "".join(f"ABK_MODULE_{key}={value}\n" for key, value in fields.items()), encoding="utf-8")
        for child in children or [""]:
            values = ["after_patch", str(directory), pack.repository_url,
                      "module_set_child" if child else "module", pack.repository_url, child]
            if any(re.search(r"[\t\r\n]", v) for v in values):
                raise BuildPreparationError("模块清单包含非法分隔符")
            rows.append("\t".join(values) + "\n")
    manifest = work / "control.tsv"
    env = dict(os.environ, CUSTOM_EXTERNAL_MODULES_MANIFEST=str(manifest),
               ABK_BUILD_KSU_VARIANT=variant, ABK_BUILD_KSU_BRANCH=branch,
               ABK_BUILD_KERNEL_VERSION=kernel_version, ABK_BUILD_SUB_LEVEL=sublevel,
               ABK_BUILD_ANDROID_VERSION=os.getenv("ABK_INPUT_ANDROID_VERSION") or os.getenv("ANDROID_VERSION", ""),
               ABK_BUILD_OS_PATCH_LEVEL=os.getenv("ABK_INPUT_OS_PATCH_LEVEL", ""))
    if not env.get("ABK_BUILD_VERSION"):
        env["ABK_BUILD_VERSION"] = f"{kernel_version}.{sublevel}"
    if not env.get("ABK_BUILD_BUILD_TIME"):
        from datetime import datetime, timezone
        env["ABK_BUILD_BUILD_TIME"] = datetime.now(timezone.utc).isoformat(timespec="seconds")
    if variant != "NyaSU" and not env.get("ABK_BUILD_TIME"):
        env["ABK_BUILD_TIME"] = env["ABK_BUILD_BUILD_TIME"]
    for key in ("USE_BBG", "ENABLE_SUSFS", "USE_KPM"):
        env.setdefault("ABK_FEATURE_" + key, os.getenv(key, "false"))
    # Record effective built-in flags, including modules pulled in only by dependencies.
    for pack, _ in applied:
        if pack.root.parent != CATALOG / "build-modules":
            continue
        meta = read_manifest(pack.root)
        flag = meta.props.get("abkFlag", "")
        if flag.startswith("ABK_FEATURE_"):
            env[flag] = "true"
        elif flag == "ABK_BUILD_VIRTUALIZATION_SUPPORT" and env.get(flag) not in meta.items("abkValues"):
            env[flag] = "on"
    manifest.write_text("".join(rows), encoding="utf-8")
    control = root_source / "kernel/abk_control"
    generated = control / "build_manifest.c"
    subprocess.run(["bash", str(control / "manifest.sh"), str(generated)], env=env, check=True)
    if variant != "NyaSU":
        # Provider Kbuild compiles the frozen manifest directly.
        print(f"{variant} ABK Control 清单已生成，共 {len(rows)} 条记录")
        return
    # Use the precomputed source even when the kernel build runs in a sandbox.
    kbuild = root_source / "kernel/Kbuild"
    text = kbuild.read_text(encoding="utf-8")
    anchor = 'cmd_abk_manifest = bash "$<" "$@"'
    if text.count(anchor) != 1:
        raise BuildPreparationError("NyaSU 缺少预期的 ABK Control 清单生成规则")
    text = text.replace(anchor, 'cmd_abk_manifest = cp "$<" "$@"').replace(
        "$(KSU_KERNEL_DIR)/abk_control/manifest.sh FORCE", "$(KSU_KERNEL_DIR)/abk_control/build_manifest.c FORCE")
    kbuild.write_text(text, encoding="utf-8")
    print(f"ABK Control 清单已生成，共 {len(rows)} 条记录")


def prepare_build(
    *,
    root_solution: str,
    kernel_root: Path,
    nyasu_root: Path,
    modules_input: str,
    kernel_version: str,
    sub_level: str | None,
    worktree_root: Path,
) -> None:
    if root_solution not in ROOT_SOLUTIONS:
        raise BuildPreparationError(f"不支持的 Root 方案: {root_solution}")
    urls = parse_repository_urls(modules_input)
    active_nyasu_root: Path | None = None
    if root_solution == "NyaSU":
        if nyasu_root.exists():
            raise BuildPreparationError(f"NyaSU clone 目标已存在: {nyasu_root}")
        nyasu_commit = checkout_nyasu(nyasu_root)
        configure_git_identity(nyasu_root)
        active_nyasu_root = nyasu_root

    module_repositories: list[tuple[Path, str]] = []
    for index, entry in enumerate(urls, start=1):
        url, marker, selector = entry.partition("#children=")
        repository_name = safe_name(url.rstrip("/").rsplit("/", 1)[-1].removesuffix(".git"))
        destination = worktree_root.parent / f"nyasu-module-{index:02d}-{repository_name}"
        run(["git", "clone", "--depth", "1", "--branch", "main", "--single-branch", url, str(destination)])
        if marker:
            select_children(destination, selector)
        module_repositories.append((destination, url))

    provider = None
    provider_pack = None
    if root_solution in PROVIDERS:
        provider = kernel_root / "KernelSU"
        provider_pack, url = checkout_provider(root_solution, provider)
        module_repositories.append((provider_pack, url))
    module_repositories.extend(builtin_repositories())
    packs = [
        pack
        for repository_root, url in module_repositories
        for pack in discover_packs(repository_root, url, root_solution=root_solution)
    ]
    target = os.getenv("ABK_TARGET", "gki")
    packs = resolve_dependencies(packs, target, root_solution)
    catalog = resolve_catalog(packs, target, root_solution, kernel_version, provider_pack)
    print("构建模块:", ", ".join(f"{m.kind}/{m.module_id}" for m in catalog))

    if not packs and active_nyasu_root is None:
        print("None Root 方案未选择外部模块，跳过模块补丁准备")
        return

    kernel_repo = find_kernel_repo(kernel_root)
    # GKI LTS uses X until the kernel source is checked out.
    current_sublevel = read_sublevel(kernel_root) if not sub_level or sub_level == "X" else sub_level
    if sub_level == "X":
        print(f"LTS 模块补丁匹配使用源码版本: {kernel_version}.{current_sublevel}", flush=True)
    applied = []
    android = os.getenv("ABK_INPUT_ANDROID_VERSION") or os.getenv("ANDROID_VERSION", "")
    needs_sdk = any(p.sdk_enabled or (p.root / "patches" / f"{android}-{kernel_version}").is_dir()
                    for p in packs)
    if packs and (active_nyasu_root or needs_sdk):
        applied = apply_patchpacks(active_nyasu_root, kernel_repo, packs, kernel_version,
                                   current_sublevel, worktree_root,
                                   provider=provider, provider_pack=provider_pack)
    elif packs:
        # Plain Linux patches need no SDK checkout for rootless builds.
        prepare_module_worktrees(
            nyasu_root=None, kernel_repo=kernel_repo, packs=packs,
            sdk_patch=worktree_root / "unused.patch", kernel_version=kernel_version,
            sub_level=current_sublevel, worktree_root=worktree_root,
        )
    sdk_root = active_nyasu_root or worktree_root / "sdk-only"
    if provider is not None:
        if not any(pack.root == provider_pack for pack, _ in applied):
            raise BuildPreparationError(f"{root_solution} 未应用管理器兼容模块")
        if any(pack.root == CONTROL_PACK for pack in packs):
            metadata = read_manifest(provider_pack).props
            if not any(pack.root == CONTROL_PACK for pack, _ in applied):
                raise BuildPreparationError(f"{root_solution} 未应用 ABK Control")
            stage_provider_control(provider, worktree_root / "sdk-only", metadata["abkControlAdapter"])
            features = [(pack, children) for pack, children in applied
                        if pack.root not in (provider_pack, CONTROL_PACK)]
            prepare_control(provider, features, kernel_version, current_sublevel, worktree_root,
                            variant=root_solution, branch=metadata["rootCommit"])
        stage_plugin_settings(kernel_repo, provider if any(p.root == CONTROL_PACK for p in packs) else None,
                              applied, sdk_root)
        integrate_nyasu(kernel_repo, provider)
        print(f"{root_solution} 已接入 {kernel_repo}，未集成 NyaSU Root 实现")
    elif active_nyasu_root is not None:
        prepare_control(active_nyasu_root, applied, kernel_version, current_sublevel, worktree_root, branch=nyasu_commit)
        stage_plugin_settings(kernel_repo, active_nyasu_root, applied, sdk_root)
        integrate_nyasu(kernel_repo, active_nyasu_root)
        print(
            f"NyaSU 已接入 {kernel_repo}; modules={len(packs)}, "
            f"SDK modules={sum(pack.sdk_enabled for pack in packs)}, "
            f"kernel={kernel_version}.{current_sublevel}"
        )
    else:
        stage_plugin_settings(kernel_repo, None, applied, sdk_root)
        print(f"None Root 方案已应用 {len(packs)} 个模块的 Linux 补丁; kernel={kernel_version}.{current_sublevel}")


def overlay_index(version=3) -> str:
    """Publish only display metadata. Execution always reads the actual module.prop files."""
    directories = list(builtin_index().values())
    for group in ("root-providers", "build-catalog"):
        directories.extend(p.parent for p in sorted((CATALOG / group).glob("*/module.prop")))
    rows = []
    for path in directories:
        m = read_manifest(path)
        row = {"id": m.module_id, "name": m.props.get("name", m.module_id)}
        if version >= 4:
            row.update(kind=m.kind, version=m.props["version"])
            if m.kind == "kernel" and len(m.items("abkTargets")) == 1:
                row["name"] = "@kernel." + m.items("abkTargets")[0]
            elif m.kind == "root" and m.props["abkVariant"] == "NyaSU":
                row["name"] = "@root.nyasu"
            if m.items("abkKernels"):
                row["kernels"] = m.items("abkKernels")
        if m.kind == "root":
            row.update(input="root.variant", values=[m.props["abkVariant"]])
        elif m.kind in ("kernel", "packager"):
            row.update(input="build.target", values=m.items("abkTargets"))
        elif "abkInput" in m.props:
            row.update(input=m.props["abkInput"], values=m.items("abkValues") or ["true"])
        if m.items("abkTargets"):
            row["targets"] = m.items("abkTargets")
        if m.items("abkRoots"):
            row["roots"] = m.items("abkRoots")
        if m.items("depends"):
            row["depends"] = m.items("depends")
        rows.append("  - " + json.dumps(row, ensure_ascii=False))
    return "module_index:\n" + "\n".join(rows) + "\n"


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root-solution", choices=ROOT_SOLUTIONS, default="NyaSU")
    parser.add_argument("--kernel-root", type=Path, required=True, help="GKI tree or OnePlus kernel_platform")
    parser.add_argument("--nyasu-root", type=Path, required=True, help="NyaSU clone destination")
    parser.add_argument("--worktree-root", type=Path, required=True, help="temporary per-module worktree directory")
    parser.add_argument("--modules", default="", help="newline-delimited module repository URLs")
    parser.add_argument("--kernel-version", required=True, help="kernel line, for example 6.1")
    parser.add_argument("--sub-level", default="", help="exact kernel sublevel; inferred from Makefile if empty")
    return parser


def main(argv: list[str] | None = None) -> int:
    if (sys.argv[1:] if argv is None else argv) == ["--sync-overlay-index"]:
        for version in (3, 4):
            path = CATALOG / f"overlay-v{version}.yaml"
            body = path.read_text(encoding="utf-8")
            start, end = "# BEGIN module index\n", "# END module index\n"
            if body.count(start) != 1 or body.count(end) != 1 or body.index(start) >= body.index(end):
                raise BuildPreparationError(f"{path.name} 缺少唯一的模块索引区间")
            body = body.partition(start)[0] + start + overlay_index(version) + end + body.partition(end)[2]
            if len(body.encode()) > 65536:
                raise BuildPreparationError(f"{path.name} 超出 64 KiB")
            path.write_text(body, encoding="utf-8")
        return 0
    args = build_parser().parse_args(argv)
    try:
        prepare_build(
            root_solution=args.root_solution,
            kernel_root=args.kernel_root.resolve(),
            nyasu_root=args.nyasu_root.resolve(),
            modules_input=args.modules,
            kernel_version=args.kernel_version,
            sub_level=args.sub_level.strip() or None,
            worktree_root=args.worktree_root.resolve(),
        )
    except (BuildPreparationError, subprocess.CalledProcessError) as exc:
        print(str(exc), file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":  # pragma: no cover - exercised by CLI tests/integration
    raise SystemExit(main())

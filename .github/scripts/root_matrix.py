"""Plan matrices from the same manifests and dependency graph as the build."""
import json
import os
from pathlib import Path
import re
import runpy
import subprocess
from tempfile import TemporaryDirectory

api = runpy.run_path(str(Path(__file__).with_name("prepare-nyasu-build.py")))
catalog = api["CATALOG"]


def repositories(base):
    result = []
    for i, url in enumerate(api["parse_repository_urls"](os.getenv("MATRIX_MODULES", ""))):
        path = Path(base) / str(i)
        subprocess.run(["git", "clone", "--depth=1", "--branch", "main", "--single-branch",
                        "--", url, str(path)], check=True)
        result.append((path, url))
    return result


def plan(target, variant, repos):
    if variant not in api["ROOT_SOLUTIONS"] or not re.fullmatch(r"[A-Za-z0-9_.-]+", variant):
        raise ValueError(f"Unknown or invalid Root variant: {variant}")
    sources = list(repos)
    provider = None
    if variant in api["PROVIDERS"]:
        provider = catalog / "root-providers" / api["PROVIDERS"][variant]
        sources.append((provider, api["builtin_url"](provider)))
    packs = [p for path, url in sources
             for p in api["discover_packs"](path, url, root_solution=variant)]
    packs = api["resolve_dependencies"](packs, target, variant)
    manifests = list(api["stage_manifests"](target, variant))
    manifests.extend(api["read_manifest"](p.root) for p in packs)
    for m in manifests:
        if not m.accepts("abkTargets", target) or not m.accepts("abkRoots", variant):
            print(f"Skipping {target}/{variant}: {m.module_id}")
            return None
    if variant != "None" and not any(m.kind == "root" for m in manifests):
        return None
    limits = [set(m.items("abkKernels")) for m in manifests if m.items("abkKernels")]
    tables = []
    for pack in packs:
        if pack.declarative:
            spec = json.loads((pack.root / "patchpack.json").read_text())
            if "kernels" in spec:
                limits.append(set(spec["kernels"]))
            if "targets" in spec:
                tables.append(spec["targets"])

    kernels = set.intersection(*limits) if limits else None
    if kernels is not None and not kernels:
        return None
    api["resolve_catalog"](packs, target, variant, None, provider)

    def accepts(row):
        kernel = row["kernel_version"]
        if kernels is not None and kernel not in kernels:
            return False
        if any(row.get("cpu", "").startswith(p) for m in manifests for p in m.items("abkExcludeCpuPrefix")):
            return False
        line = f"{row['android_version']}-{kernel}"
        for table in tables:
            tags = table.get(line, {})
            if not tags:
                return False
            # OnePlus exposes SUBLEVEL only after source checkout. The SDK rechecks it.
            if "sub_level" in row:
                prefix = f"{line}-{row['os_patch_level']}_"
                if sum(tag.startswith(prefix) and int(row["sub_level"]) in levels
                       for tag, levels in tags.items()) != 1:
                    return False
        return True
    return accepts


def matrices(scope):
    variants = api["ROOT_SOLUTIONS"]
    raw = os.getenv("MATRIX_ROOT_VARIANTS", "").strip()
    if raw:
        requested = [v.strip() for v in raw.split(",")]
        if len(set(requested)) != len(requested) or set(requested) - set(variants):
            raise ValueError(f"Expected distinct Root variants from {variants}")
        variants = requested
    with TemporaryDirectory() as base:
        repos = repositories(base)
        result = {target: [{"ksu_variant": v} for v in variants
                           if scope in ("Both", label) and plan(target, v, repos)]
                  for target, label in (("gki", "GKI"), ("oneplus", "OnePlus"))}
    if not any(result.values()):
        raise ValueError("No compatible Root variants for the requested scope and modules")
    return result


def row_filter(target):
    with TemporaryDirectory() as base:
        accepts = plan(target, os.environ["MATRIX_KSU_VARIANT"], repositories(base))
    if accepts is None:
        raise ValueError(f"Incompatible Root or modules for {target}")
    return accepts

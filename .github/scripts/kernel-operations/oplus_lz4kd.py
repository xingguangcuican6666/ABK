"""Apply the two known Kbuild additions independently of vendor context."""
from pathlib import Path
import re
import subprocess


def prepare(patch, makefile):
    sections = re.split(r"(?=^diff )", patch, flags=re.M)
    header = "diff -u a/crypto/Makefile b/crypto/Makefile\n"
    matches = [s for s in sections if s.startswith(header)]
    if len(matches) != 1:
        raise ValueError("Expected one crypto/Makefile diff in lz4kd.patch")
    section = matches[0]
    lines = section.splitlines()
    additions = [line for line in lines[3:] if line.startswith(("+", "-"))]
    if lines[1:3] != ["--- a/crypto/Makefile", "+++ b/crypto/Makefile"] or additions != [
        "+obj-$(CONFIG_CRYPTO_LZ4K) += lz4k.o",
        "+obj-$(CONFIG_CRYPTO_LZ4KD) += lz4kd.o",
    ]:
        raise ValueError("Unexpected LZ4KD crypto/Makefile changes")

    output = makefile.splitlines(keepends=True)
    for addition in additions:
        rule = addition[1:]
        config, obj = rule.split(" += ")
        existing = [line.split("#", 1)[0].strip() for line in output]
        hits = [line for line in existing if config in line or obj in line.split()]
        if hits:
            if len(hits) != 1 or re.sub(r"\s*\+=\s*", " += ", hits[0]) != rule:
                raise ValueError(f"Conflicting crypto/Makefile rules for {obj}: {hits}")
            continue
        # Follow the upstream order (5.10 places both entries after LZ4HC).
        anchor = lines[lines.index(addition) - 1][1:].split()[0]
        positions = [i for i, line in enumerate(existing) if line.startswith(anchor)]
        if not positions:
            # Some vendor trees omit LZ4HC or group multiple codecs together.
            positions = [i for i, line in enumerate(existing)
                         if line.startswith("obj-$(CONFIG_CRYPTO_LZ4") and "+=" in line][-1:]
        if len(positions) != 1 or "+=" not in existing[positions[0]]:
            raise ValueError(f"Missing or ambiguous crypto/Makefile anchor: {anchor}")
        index = positions[0]
        output[index] = output[index].rstrip("\n") + "\n"
        output.insert(index + 1, rule + "\n")
    sections.remove(section)
    return "".join(sections), "".join(output)


if __name__ == "__main__":
    path = Path("crypto/Makefile")
    rest, updated = prepare(Path("lz4kd.patch").read_text(), path.read_text())
    subprocess.run(["patch", "--batch", "--forward", "-p1"], input=rest, text=True, check=True)
    path.write_text(updated)

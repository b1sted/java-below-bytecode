import re
from pathlib import Path

targets = [
    "OffHeapBenchmark::writePreallocatedFFMConfined",
    "OffHeapBenchmark::readRandomUnsafe",
    "OffHeapBenchmark::readRandomFFMConfined",
    "VectorBenchmark::vectorBasicCosine",
    "VectorBenchmark::vectorUnrolled2xCosine",
    "VectorBenchmark::vectorOffHeapUnrolled2xCosine",
]

out = []
for fname in ["results/jit/layer1.txt", "results/jit/layer2.txt"]:
    p = Path(fname)
    if not p.exists():
        continue
    text = p.read_text(errors="replace")
    # Split on HotSpot compilation headers
    blocks = re.split(r"(?=Compiled method \(c2\))", text)
    found = {}
    for b in blocks:
        first_line = b.splitlines()[0] if b else ""
        for t in targets:
            if t in first_line:
                found[t] = b  # keep the last (final) C2 version

    for t in targets:
        if t in found:
            lines = []
            for line in found[t].splitlines():
                if line.startswith(("[Stub Code]", "[Exception Handler]", "[Constants]", "==========")):
                    break
                lines.append(line)
                if len(lines) >= 220:
                    lines.append("... [truncated] ...")
                    break
            out.append(f"=== {t} ===\n" + "\n".join(lines) + "\n")

Path("results/jit/extracted.txt").write_text("\n".join(out))
print("Saved:", Path("results/jit/extracted.txt").stat().st_size, "bytes")

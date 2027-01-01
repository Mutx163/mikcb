#!/usr/bin/env python3
"""在临时目录验证 ARB 尾逗号修复，读取当前 i18n 文案副本，不修改真文件。"""
from __future__ import annotations

import json
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

try:
    sys.stdout.reconfigure(encoding="utf-8")
except (AttributeError, ValueError):
    pass

ROOT = Path(__file__).resolve().parent.parent
L10N = ROOT / "i18n"
RESULTS: list[tuple[str, bool, str]] = []


def record(name: str, ok: bool, detail: str) -> None:
    RESULTS.append((name, ok, detail))


def run(script: Path, cwd: Path, *args: str) -> subprocess.CompletedProcess:
    result = subprocess.run(
        [sys.executable, str(script), *args],
        cwd=cwd,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if result.returncode != 0:
        raise RuntimeError(f"{script.name} failed ({result.returncode}): {result.stdout}{result.stderr}")
    return result


# ---------------------------------------------------------------------------
# 1. fix_arb_placeholder_commas.py —— 只删「逗号后紧跟闭合括号」的多余逗号
# ---------------------------------------------------------------------------

def test_arb_commas() -> None:
    script = ROOT / "tool" / "fix_arb_placeholder_commas.py"

    # A. 真·多余尾逗号 → 应删掉且改完合法
    bad = '{\n  "a": "1",\n  "b": {\n    "x": { "type": "String" },\n  },\n  "c": [\n    "y",\n  ]\n}\n'
    # B. 必需的分隔逗号 → 一个都不许动（上一版会误删的就是这些）
    good = (
        '{\n  "k": "v",\n  "@k": {\n    "placeholders": {\n'
        '      "delta": { "type": "String" },\n      "busiest": { "type": "String" }\n'
        '    }\n  },\n  "next": "x"\n}\n'
    )

    for label, content, expect_changed, expect_valid in (
        ("多余尾逗号应被删掉", bad, True, True),
        ("必需分隔逗号不许动", good, False, True),
    ):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "i18n").mkdir(parents=True)
            (root / "tool").mkdir()
            shutil.copy(script, root / "tool" / script.name)
            target = root / "i18n/app_zh.arb"
            target.write_text(content, encoding="utf-8")
            before = target.read_text(encoding="utf-8")
            run(root / "tool" / script.name, root, "--write")
            after = target.read_text(encoding="utf-8")
            try:
                json.loads(after)
                valid = True
            except json.JSONDecodeError:
                valid = False
            ok = (after != before) == expect_changed and valid == expect_valid
            record(f"arb-commas: {label}", ok, f"变了={after != before} 合法={valid}")

    # C. 真实 ARB 副本跑一遍 → 逐字节不变
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        (root / "i18n").mkdir(parents=True)
        (root / "tool").mkdir()
        shutil.copy(script, root / "tool" / script.name)
        originals = {}
        for p in sorted(L10N.glob("app_*.arb")):
            dst = root / "i18n" / p.name
            shutil.copy(p, dst)
            originals[p.name] = dst.read_bytes()
        run(root / "tool" / script.name, root, "--write")
        changed = [n for n, b in originals.items() if (root / "i18n" / n).read_bytes() != b]
        record("arb-commas: 真实 ARB 逐字节不变", not changed, f"变了={changed}")


def main() -> int:
    if not list(L10N.glob("app_*.arb")):
        raise RuntimeError(f"找不到文案输入：{L10N}")
    # 先记真文件指纹，最后核对——任何一步碰了真文件都要报出来。
    real_before = {p.name: p.read_bytes() for p in sorted(L10N.glob("app_*.arb"))}

    test_arb_commas()

    real_after = {p.name: p.read_bytes() for p in sorted(L10N.glob("app_*.arb"))}
    touched = [k for k in real_before if real_before[k] != real_after.get(k)]
    record("真文件零改动（i18n/*.arb）", not touched, f"被改动={touched}")

    print()
    for name, ok, detail in RESULTS:
        print(f"{'PASS' if ok else 'FAIL'}  {name}  |  {detail}")
    failed = [n for n, ok, _ in RESULTS if not ok]
    print()
    if failed:
        print(f"有 {len(failed)} 项失败：{failed}")
        return 1
    print(f"全部通过（{len(RESULTS)} 项）")
    print()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

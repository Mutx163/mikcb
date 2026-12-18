#!/usr/bin/env python3
"""Validate the miuix exception registry in docs/reference/miuix-component-first-standard.md.

Checks:
- active IDs are unique and sequential (EX-01..EX-NN)
- header summary counts match table rows and category counts
- every active row has all required fields
- every repo path referenced in the "位置" column resolves to an existing file
- closed entries use EX-Cnn IDs, are not in the active table, and their deleted files no longer exist

Usage: python scripts/verify-miuix-exception-registry.py
"""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOC = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "docs/reference/miuix-component-first-standard.md"

ACTIVE_HEADERS = 10
CLOSED_HEADERS = 6


def split_row(line: str) -> list[str]:
    return [cell.strip() for cell in re.split(r"(?<!\\)\|", line.strip()[1:-1])]


def resolve_position_path(token: str) -> Path | None:
    clean = token.split(":", 1)[0].strip()
    if not clean.endswith(".kt"):
        return None
    if clean.startswith("android/"):
        return ROOT / clean
    if clean.startswith("pages/") or clean.startswith("components/"):
        return ROOT / "android/app/src/composeP1/kotlin/com/mutx163/qingyu" / clean
    if clean.startswith("main/"):
        return ROOT / "android/app/src/main/kotlin/com/mutx163/qingyu" / clean[5:]
    return None


def main() -> int:
    text = DOC.read_text(encoding="utf-8")
    lines = text.splitlines()
    errors: list[str] = []

    try:
        start = next(i for i, line in enumerate(lines) if line.startswith("## 例外审批登记"))
        end = next(i for i, line in enumerate(lines) if line.startswith("## 2026-11-01 例外复核记录"))
    except StopIteration:
        print("FAIL: cannot locate registry section", file=sys.stderr)
        return 1

    section = lines[start:end]

    active_rows = []
    closed_rows = []
    for lineno, line in enumerate(section, start + 1):
        if line.startswith("| EX-"):
            cells = split_row(line)
            if cells[0].startswith("EX-C"):
                closed_rows.append((lineno, cells))
            else:
                active_rows.append((lineno, cells))

    # summary counts
    summary = next((l for l in section if "当前生效" in l), "")
    m_total = re.search(r"当前生效 \*\*(\d+) 条\*\*", summary)
    if not m_total:
        errors.append("summary line missing '当前生效 **N 条**'")
    else:
        if int(m_total.group(1)) != len(active_rows):
            errors.append(
                f"summary says {m_total.group(1)} active entries, table has {len(active_rows)}"
            )

    cat_counts = {"A": 0, "B": 0, "C": 0}
    ids = []
    for lineno, cells in active_rows:
        if len(cells) != ACTIVE_HEADERS:
            errors.append(f"line {lineno}: expected {ACTIVE_HEADERS} columns, got {len(cells)}")
            continue
        id_, date, cat, pos, content, why, scope, reg, approval, plan = cells
        ids.append(id_)
        if not re.fullmatch(r"EX-\d{2}", id_):
            errors.append(f"line {lineno}: bad id {id_!r}")
        if not re.fullmatch(r"\d{4}-\d{2}-\d{2}", date):
            errors.append(f"line {lineno} {id_}: bad date {date!r}")
        if cat not in cat_counts:
            errors.append(f"line {lineno} {id_}: bad category {cat!r}")
        else:
            cat_counts[cat] += 1
        for name, value in [
            ("位置", pos),
            ("自研内容", content),
            ("为什么 miuix 不行", why),
            ("影响范围", scope),
            ("登记人", reg),
            ("审批人及依据", approval),
            ("替换计划", plan),
        ]:
            if not value:
                errors.append(f"line {lineno} {id_}: empty {name}")

        for token in re.findall(r"`([^`]+)`", pos):
            path = resolve_position_path(token)
            if path is None:
                continue
            if not path.is_file():
                errors.append(f"line {lineno} {id_}: missing path {token} -> {path.relative_to(ROOT)}")

    expected_ids = [f"EX-{i:02d}" for i in range(1, len(active_rows) + 1)]
    if ids != expected_ids:
        errors.append(f"active IDs are not sequential EX-01..EX-{len(active_rows):02d}: {ids}")

    for cat in ("A", "B", "C"):
        label = {"A": "A 类能力缺口", "B": "B 类官方扩展点/原语", "C": "C 类观感偏离"}[cat]
        m = re.search(rf"{label} (\d+) 条", summary)
        if not m:
            errors.append(f"summary missing category count for {label}")
        elif int(m.group(1)) != cat_counts[cat]:
            errors.append(
                f"summary says {label} {m.group(1)}, table has {cat_counts[cat]}"
            )

    closed_ids = set()
    for lineno, cells in closed_rows:
        if len(cells) != CLOSED_HEADERS:
            errors.append(f"line {lineno}: closed row expected {CLOSED_HEADERS} columns, got {len(cells)}")
            continue
        id_ = cells[0]
        closed_ids.add(id_)
        if not re.fullmatch(r"EX-C\d{2}", id_):
            errors.append(f"line {lineno}: bad closed id {id_!r}")
        if id_ in ids:
            errors.append(f"line {lineno}: closed id {id_} also used in active table")
        for token in re.findall(r"`([^`]+)`", cells[3]):
            if not token.endswith(".kt"):
                continue
            path = resolve_position_path(token)
            if path is not None and path.exists():
                errors.append(
                    f"line {lineno} {id_}: closed entry still references existing file {token}"
                )

    if errors:
        print("FAIL: miuix exception registry has problems:")
        for err in errors:
            print(f"  - {err}")
        return 1

    print(
        f"OK: {len(active_rows)} active exceptions "
        f"(A={cat_counts['A']}, B={cat_counts['B']}, C={cat_counts['C']}), "
        f"{len(closed_rows)} closed"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

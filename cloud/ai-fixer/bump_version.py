#!/usr/bin/env python3
"""
Атомарно увеличивает versionCode (+1) и patch-версию versionName (например 1.3.2 -> 1.3.3)
в app/build.gradle.kts и app/src/main/java/com/example/smarttvtuner/model/LauncherModels.kt.
Печатает new_version и new_version_code в GITHUB_OUTPUT.
"""

import os
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
GRADLE_FILE = ROOT / "app/build.gradle.kts"
MODELS_FILE = ROOT / "app/src/main/java/com/example/smarttvtuner/model/LauncherModels.kt"


def bump_patch(version: str) -> str:
    parts = [int(p) for p in version.strip().split(".") if p.isdigit()]
    while len(parts) < 3:
        parts.append(0)
    parts[2] += 1
    return f"{parts[0]}.{parts[1]}.{parts[2]}"


def main():
    gradle = GRADLE_FILE.read_text(encoding="utf-8")
    m_code = re.search(r"versionCode\s*=\s*(\d+)", gradle)
    m_name = re.search(r'versionName\s*=\s*"([^"]+)"', gradle)
    if not m_code or not m_name:
        raise RuntimeError("Не удалось найти versionCode / versionName в app/build.gradle.kts")

    old_code = int(m_code.group(1))
    old_name = m_name.group(1)
    new_code = old_code + 1
    new_name = bump_patch(old_name)

    gradle = re.sub(r"versionCode\s*=\s*\d+", f"versionCode = {new_code}", gradle, count=1)
    gradle = re.sub(r'versionName\s*=\s*"[^"]+"', f'versionName = "{new_name}"', gradle, count=1)
    GRADLE_FILE.write_text(gradle, encoding="utf-8")

    if MODELS_FILE.exists():
        models = MODELS_FILE.read_text(encoding="utf-8")
        models = re.sub(
            r'val appVersionName:\s*String\s*=\s*"[^"]+"',
            f'val appVersionName: String = "{new_name}"',
            models,
            count=1,
        )
        MODELS_FILE.write_text(models, encoding="utf-8")

    print(f"Bumped version: v{old_name} ({old_code}) -> v{new_name} ({new_code})")
    out_path = os.environ.get("GITHUB_OUTPUT")
    if out_path:
        with open(out_path, "a", encoding="utf-8") as fh:
            fh.write(f"new_version={new_name}\n")
            fh.write(f"new_tag=v{new_name}\n")
            fh.write(f"new_version_code={new_code}\n")


if __name__ == "__main__":
    main()

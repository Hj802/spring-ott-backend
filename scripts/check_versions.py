#!/usr/bin/env python3
"""Fail when the JDK version used by the IDE/CI differs from the Gradle toolchain."""

from pathlib import Path
import tomllib

root = Path(__file__).resolve().parent.parent
catalog = tomllib.loads((root / "gradle/libs.versions.toml").read_text(encoding="utf-8"))
java_version = (root / ".java-version").read_text(encoding="utf-8").strip()
if catalog["versions"]["java"] != java_version:
    raise SystemExit(".java-version and gradle/libs.versions.toml must use the same Java major")
print(f"Java {java_version}: Gradle and CI version files agree")

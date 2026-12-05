#!/usr/bin/env python3
"""Decide which CI areas a change touches, so unrelated jobs can be skipped.

  changed_areas.py                     reads EVENT_NAME, BASE_SHA, HEAD_SHA from the environment,
                                       diffs the two commits and appends backend=/frontend=/infra=
                                       lines (true|false) to $GITHUB_OUTPUT (stdout when unset)

A skipped job shows as "skipped", which ops/ship.py accepts; the workflow itself must still run for
every commit on main, otherwise ship.py refuses ("no CI run exists"). So the rule is conservative:
anything that is not clearly documentation or clearly inside one area turns every area on, and so
does a diff that cannot be computed.
"""

import os
import re
import subprocess
import sys

AREAS = ("backend", "frontend", "infra", "android_native")

# Documentation only: no code runs differently because of these.
DOCS = re.compile(r"^(docs/|LICENSE$|.*\.md$)")
# Files outside an area directory that still change what a job builds or runs.
INFRA_FILES = {
    "backend/requirements.lock",
    "frontend/package.json",
    "frontend/pnpm-lock.yaml",
    "frontend/pnpm-workspace.yaml",
}
# Legacy Capacitor files still referenced by active CI checks (version sync, ops tests, design tokens).
CAPACITOR_VERSION_FILES = {
    "capacitor/package.json",
    "capacitor/native/app/build.gradle",
}
CAPACITOR_INFRA_FILES = {
    "capacitor/.gitignore",
    *CAPACITOR_VERSION_FILES,
}
CAPACITOR_DESIGN_SOURCE_FILES = {
    "capacitor/native/app/src/main/res/values/colors.xml",
    "capacitor/native/app/src/main/res/drawable/ic_splash_logo.xml",
}
KNOWN_PREFIXES = (
    "backend/",
    "frontend/",
    "capacitor/",
    "android-native/",
    "design/",
    "infra/",
    "scripts/",
    "versions/",
    ".github/",
)


def classify(files: list[str]) -> dict[str, bool]:
    if not files:  # nothing to go on (re-run, empty diff): run everything
        return dict.fromkeys(AREAS, True)
    result = dict.fromkeys(AREAS, False)
    for path in files:
        if DOCS.match(path):
            continue
        if not path.startswith(KNOWN_PREFIXES):  # unknown territory: run everything
            return dict.fromkeys(AREAS, True)
        if path.startswith(".github/"):  # the CI definition itself
            return dict.fromkeys(AREAS, True)
        if path.startswith("versions/"):
            if path == "versions/web":
                result["backend"] = True
                result["infra"] = True
            elif path == "versions/app":
                result["android_native"] = True
                result["backend"] = True
                result["infra"] = True
            else:
                return dict.fromkeys(AREAS, True)
            continue
        if path.startswith(("backend/", "scripts/")) or path in CAPACITOR_VERSION_FILES:
            result["backend"] = True
        if path.startswith("frontend/"):
            result["frontend"] = True
        if path.startswith(("android-native/", "design/")) or path in CAPACITOR_DESIGN_SOURCE_FILES:
            result["android_native"] = True
        # The release rehearsal packages and migrates both sides, so it also follows migrations,
        # the offline scripts, the dependency manifests, and legacy Capacitor files checked by ops tests.
        if (
            path.startswith(("infra/", "backend/migrations/", "scripts/", "capacitor/scripts/"))
            or path in INFRA_FILES
            or path in CAPACITOR_INFRA_FILES
        ):
            result["infra"] = True
    return result


def changed_files(event: str, base: str, head: str) -> list[str]:
    if event not in ("push", "pull_request") or not head or set(base) <= {"0"}:
        return []
    done = subprocess.run(
        ["git", "diff", "--name-only", base, head], capture_output=True, text=True
    )
    if done.returncode != 0:  # e.g. a force-pushed base that is no longer reachable
        return []
    return [line for line in done.stdout.splitlines() if line]


def main() -> int:
    env = os.environ
    files = changed_files(
        env.get("EVENT_NAME", ""), env.get("BASE_SHA", ""), env.get("HEAD_SHA", "")
    )
    result = classify(files)
    lines = [f"{area}={'true' if on else 'false'}" for area, on in result.items()]
    print(f"{len(files)} changed file(s) -> " + " ".join(lines), file=sys.stderr)
    out = env.get("GITHUB_OUTPUT")
    if out:
        with open(out, "a") as handle:
            handle.write("\n".join(lines) + "\n")
    else:
        print("\n".join(lines))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

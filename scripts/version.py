#!/usr/bin/env python3
"""Independent SemVer version sources, manifest sync, drift detection, and release tag validator.

Version sources:
    versions/web  -> Web/API stream (backend/pyproject.toml, frontend/package.json, server RELEASE)
    versions/app  -> Android App stream (android-native, legacy capacitor/, APK metadata)

Supported SemVer syntax:
    MAJOR.MINOR.PATCH
    MAJOR.MINOR.PATCH-(alpha|beta|rc).N

Bounds (to guarantee a strictly monotonic Android versionCode <= 2,100,000,000):
    0 <= MAJOR <= 209, 0 <= MINOR <= 99, 0 <= PATCH <= 99, 1 <= N <= 99

Monotonic Android versionCode formula (App stream):
    MAJOR * 10_000_000 + MINOR * 100_000 + PATCH * 1_000 + STAGE_CODE
    where STAGE_CODE is:
      alpha.N -> 100 + N  (101..199)
      beta.N  -> 200 + N  (201..299)
      rc.N    -> 300 + N  (301..399)
      final   -> 999

Examples:
    2.7.0-alpha.1 -> 20700101
    2.7.0-beta.1  -> 20700201
    2.7.0-rc.1    -> 20700301
    2.7.0         -> 20700999

Subcommands:
    scripts/version.py show [--target web|app] [--json]
    scripts/version.py check [--target web|app]
    scripts/version.py sync --target web|app
    scripts/version.py set --target web|app <semver>
    scripts/version.py bump --target web|app <major|minor|patch|alpha|beta|rc|final> [--base X.Y.Z]
    scripts/version.py validate-tag <web-vX.Y.Z...|app-vX.Y.Z...> [--target web|app]
                                                                    [--changelog CHANGELOG.md]
                                                                    [--notes-out FILE]
                                                                    [--github-output FILE]
    scripts/version.py verify-cert-pin --expected <sha256> [--input-file FILE]
"""

from __future__ import annotations

import argparse
import json
import re
import sys
import tomllib
from dataclasses import dataclass
from datetime import datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

TARGETS = ("web", "app")
VERSION_FILES = {
    "web": Path("versions/web"),
    "app": Path("versions/app"),
}
TAG_PREFIXES = {
    "web": "web-v",
    "app": "app-v",
}
CHANGELOG_LABELS = {
    "web": "Web",
    "app": "App",
}
HISTORICAL_LEGACY_TAG = "v2.8.0"
HISTORICAL_LEGACY_VERSION = "2.8.0"

SEMVER_RE = re.compile(
    r"^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(?:-(alpha|beta|rc)\.([1-9][0-9]*))?$",
    re.ASCII,
)
MAX_MAJOR = 209
MAX_MINOR = 99
MAX_PATCH = 99
MAX_PRE_NUM = 99
MAX_ANDROID_VERSION_CODE = 2_100_000_000

STAGE_OFFSET = {"alpha": 100, "beta": 200, "rc": 300}
STAGE_ORDER = {"alpha": 1, "beta": 2, "rc": 3, None: 4}

CHANGELOG_HEADING_RE = re.compile(r"^## \[([^\]]+)\](?:\s*-\s*(.+))?\s*$")
STRICT_DATE_RE = re.compile(r"^[0-9]{4}-[0-9]{2}-[0-9]{2}$", re.ASCII)
CERT_SHA256_HEX_RE = re.compile(r"^[0-9a-f]{64}$", re.ASCII)
APKSIGNER_SHA256_RE = re.compile(
    r"^(?:Signer #[1-9][0-9]*|V3\.[0-9]+ Signer:)[ \t]+"
    r"certificate SHA-256 digest:[ \t]*([^\r\n]*)\r?$",
    re.MULTILINE | re.ASCII,
)
MIN_MOBILE_RE = re.compile(r'^MIN_MOBILE_APP_VERSION\s*=\s*"([^"]+)"\s*$', re.MULTILINE)
PYPROJECT_VERSION_RE = re.compile(r'^(\s*version\s*=\s*")([^"]+)("\s*)$', re.MULTILINE)
GRADLE_VERSION_NAME_RE = re.compile(r'^(\s*versionName\s+")([^"]+)("\s*)$', re.MULTILINE)
GRADLE_VERSION_CODE_RE = re.compile(r"^(\s*versionCode\s+)([0-9]+)(\s*)$", re.MULTILINE | re.ASCII)


@dataclass(frozen=True, order=False)
class SemVer:
    major: int
    minor: int
    patch: int
    prerelease_stage: str | None = None
    prerelease_num: int | None = None

    def __post_init__(self) -> None:
        if not (0 <= self.major <= MAX_MAJOR):
            raise ValueError(f"major version {self.major} out of supported range 0..{MAX_MAJOR}")
        if not (0 <= self.minor <= MAX_MINOR):
            raise ValueError(f"minor version {self.minor} out of supported range 0..{MAX_MINOR}")
        if not (0 <= self.patch <= MAX_PATCH):
            raise ValueError(f"patch version {self.patch} out of supported range 0..{MAX_PATCH}")
        if self.prerelease_stage is None:
            if self.prerelease_num is not None:
                raise ValueError("prerelease_num set without prerelease_stage")
        else:
            if self.prerelease_stage not in STAGE_OFFSET:
                raise ValueError(f"unsupported prerelease stage: {self.prerelease_stage!r}")
            if self.prerelease_num is None or not (1 <= self.prerelease_num <= MAX_PRE_NUM):
                raise ValueError(
                    f"prerelease number {self.prerelease_num!r} out of range 1..{MAX_PRE_NUM}"
                )

    @property
    def is_prerelease(self) -> bool:
        return self.prerelease_stage is not None

    @property
    def sort_key(self) -> tuple[int, int, int, int, int]:
        return (
            self.major,
            self.minor,
            self.patch,
            STAGE_ORDER[self.prerelease_stage],
            self.prerelease_num or 0,
        )

    @property
    def android_version_code(self) -> int:
        if self.prerelease_stage is not None and self.prerelease_num is not None:
            stage_code = STAGE_OFFSET[self.prerelease_stage] + self.prerelease_num
        else:
            stage_code = 999
        code = self.major * 10_000_000 + self.minor * 100_000 + self.patch * 1_000 + stage_code
        if code > MAX_ANDROID_VERSION_CODE:
            raise ValueError(f"versionCode {code} exceeds Android limit {MAX_ANDROID_VERSION_CODE}")
        return code

    def __str__(self) -> str:
        base = f"{self.major}.{self.minor}.{self.patch}"
        if self.prerelease_stage is not None:
            return f"{base}-{self.prerelease_stage}.{self.prerelease_num}"
        return base

    def __lt__(self, other: object) -> bool:
        if not isinstance(other, SemVer):
            return NotImplemented
        return self.sort_key < other.sort_key

    def __le__(self, other: object) -> bool:
        if not isinstance(other, SemVer):
            return NotImplemented
        return self.sort_key <= other.sort_key

    def __gt__(self, other: object) -> bool:
        if not isinstance(other, SemVer):
            return NotImplemented
        return self.sort_key > other.sort_key

    def __ge__(self, other: object) -> bool:
        if not isinstance(other, SemVer):
            return NotImplemented
        return self.sort_key >= other.sort_key


def _validate_target(target: str) -> str:
    if target not in TARGETS:
        raise ValueError(f"unknown version target {target!r}: expected one of {TARGETS}")
    return target


def parse_semver(raw: str) -> SemVer:
    text = raw.strip()
    match = SEMVER_RE.fullmatch(text)
    if not match:
        raise ValueError(
            f"invalid SemVer {raw!r}: expected MAJOR.MINOR.PATCH or "
            "MAJOR.MINOR.PATCH-(alpha|beta|rc).N (no leading zeros)"
        )
    major, minor, patch = int(match.group(1)), int(match.group(2)), int(match.group(3))
    stage = match.group(4)
    pre_num = int(match.group(5)) if match.group(5) is not None else None
    return SemVer(major, minor, patch, stage, pre_num)


def parse_tag(tag: str) -> tuple[str, SemVer]:
    """Parse a release tag into ``(target, SemVer)``.

    Accepted forms:
      - ``web-vX.Y.Z...`` -> ``("web", SemVer)``
      - ``app-vX.Y.Z...`` -> ``("app", SemVer)``
      - ``v2.8.0``        -> ``("legacy", SemVer(2, 8, 0))`` (historical combined release only)
    """
    cleaned = tag.strip()
    for target, prefix in TAG_PREFIXES.items():
        if cleaned.startswith(prefix):
            return target, parse_semver(cleaned[len(prefix) :])
    if cleaned == HISTORICAL_LEGACY_TAG:
        return "legacy", parse_semver(HISTORICAL_LEGACY_VERSION)
    if cleaned.startswith("v"):
        raise ValueError(
            f"unprefixed release tag {tag!r} is no longer allowed; "
            f"use 'web-vX.Y.Z' or 'app-vX.Y.Z' "
            f"(only historical {HISTORICAL_LEGACY_TAG} is legacy-valid)"
        )
    raise ValueError(
        f"release tag {tag!r} must start with 'web-v' or 'app-v' (e.g. web-v2.8.0 or app-v2.8.0)"
    )


def android_version_code(version: str | SemVer) -> int:
    sv = version if isinstance(version, SemVer) else parse_semver(version)
    return sv.android_version_code


def apk_artifact_names(version: str | SemVer) -> tuple[str, str]:
    sv = version if isinstance(version, SemVer) else parse_semver(version)
    apk = f"runnote-android-v{sv}-vc{sv.android_version_code}.apk"
    return apk, f"{apk}.sha256"


def read_version_file(path: Path, label: str) -> SemVer:
    if not path.is_file():
        raise RuntimeError(f"missing {label} version source: {path}")
    lines = [line.strip() for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]
    if len(lines) != 1:
        raise RuntimeError(f"{path} must contain exactly one SemVer line")
    return parse_semver(lines[0])


def read_web_version(repo: Path = ROOT) -> SemVer:
    return read_version_file(repo / VERSION_FILES["web"], "web")


def read_app_version(repo: Path = ROOT) -> SemVer:
    return read_version_file(repo / VERSION_FILES["app"], "app")


def read_target_version(target: str, repo: Path = ROOT) -> SemVer:
    _validate_target(target)
    return read_version_file(repo / VERSION_FILES[target], target)


def read_declared_web_versions(repo: Path = ROOT) -> dict[str, object]:
    web_sv = read_web_version(repo)

    pyproject_path = repo / "backend/pyproject.toml"
    backend_version = tomllib.loads(pyproject_path.read_text(encoding="utf-8"))["project"][
        "version"
    ]

    frontend_pkg = json.loads((repo / "frontend/package.json").read_text(encoding="utf-8"))
    frontend_version = frontend_pkg.get("version")

    return {
        "web": str(web_sv),
        "web_semver": web_sv,
        "backend_pyproject": backend_version,
        "frontend_package": frontend_version,
    }


def read_declared_app_versions(repo: Path = ROOT) -> dict[str, object]:
    app_sv = read_app_version(repo)

    android_pkg = json.loads((repo / "capacitor/package.json").read_text(encoding="utf-8"))
    android_pkg_version = android_pkg.get("version")

    gradle_text = (repo / "capacitor/native/app/build.gradle").read_text(encoding="utf-8")
    gradle_names = [m.group(2) for m in GRADLE_VERSION_NAME_RE.finditer(gradle_text)]
    gradle_codes = [m.group(2) for m in GRADLE_VERSION_CODE_RE.finditer(gradle_text)]

    mobile_service_path = repo / "backend/app/modules/mobile_auth/service.py"
    min_mobile = None
    if mobile_service_path.is_file():
        min_match = MIN_MOBILE_RE.search(mobile_service_path.read_text(encoding="utf-8"))
        if min_match:
            min_mobile = min_match.group(1)

    return {
        "app": str(app_sv),
        "app_semver": app_sv,
        "expected_android_code": app_sv.android_version_code,
        "android_package": android_pkg_version,
        "android_gradle_names": gradle_names,
        "android_gradle_codes": gradle_codes,
        "min_mobile_app_version": min_mobile,
    }


def read_declared_versions(repo: Path = ROOT, target: str | None = None) -> dict[str, object]:
    if target == "web":
        return read_declared_web_versions(repo)
    if target == "app":
        return read_declared_app_versions(repo)
    if target is None:
        return {
            "web": read_declared_web_versions(repo),
            "app": read_declared_app_versions(repo),
        }
    raise ValueError(f"unknown version target {target!r}")


def check_web_consistency(repo: Path = ROOT) -> list[str]:
    """Return drift/consistency errors for the Web stream only."""
    errors: list[str] = []
    try:
        info = read_declared_web_versions(repo)
    except Exception as exc:
        return [str(exc)]

    expected = str(info["web"])
    if info["backend_pyproject"] != expected:
        errors.append(
            f"backend/pyproject.toml version is {info['backend_pyproject']!r}, "
            f"expected {expected!r} (from versions/web)"
        )
    if info["frontend_package"] != expected:
        errors.append(
            f"frontend/package.json version is {info['frontend_package']!r}, "
            f"expected {expected!r} (from versions/web)"
        )
    return errors


def check_app_consistency(repo: Path = ROOT) -> list[str]:
    """Return drift/consistency errors for the App stream only."""
    errors: list[str] = []
    try:
        info = read_declared_app_versions(repo)
    except Exception as exc:
        return [str(exc)]

    expected = str(info["app"])
    app_sv: SemVer = info["app_semver"]  # type: ignore[assignment]
    expected_code = str(info["expected_android_code"])

    if info["android_package"] != expected:
        errors.append(
            f"capacitor/package.json version is {info['android_package']!r}, "
            f"expected {expected!r} (from versions/app)"
        )
    if info["android_gradle_names"] != [expected]:
        errors.append(
            f"capacitor/native/app/build.gradle versionName is {info['android_gradle_names']!r}, "
            f"expected [{expected!r}]"
        )
    if info["android_gradle_codes"] != [expected_code]:
        errors.append(
            f"capacitor/native/app/build.gradle versionCode is {info['android_gradle_codes']!r}, "
            f"expected [{expected_code!r}]"
        )

    min_mobile = info["min_mobile_app_version"]
    if min_mobile is not None:
        try:
            min_sv = parse_semver(str(min_mobile))
        except ValueError as exc:
            errors.append(f"MIN_MOBILE_APP_VERSION is invalid: {exc}")
        else:
            if app_sv < min_sv:
                errors.append(
                    f"versions/app ({expected}) is older than backend "
                    f"MIN_MOBILE_APP_VERSION ({min_mobile})"
                )
    return errors


def check_consistency(repo: Path = ROOT, target: str | None = None) -> list[str]:
    """Return drift/consistency errors for ``target`` ('web', 'app', or both when None)."""
    if target == "web":
        return check_web_consistency(repo)
    if target == "app":
        return check_app_consistency(repo)
    if target is not None:
        raise ValueError(f"unknown version target {target!r}")

    errors = [f"[web] {err}" for err in check_web_consistency(repo)]
    errors.extend(f"[app] {err}" for err in check_app_consistency(repo))
    return errors


def _replace_once(pattern: re.Pattern[str], text: str, replacement: str, label: str) -> str:
    matches = list(pattern.finditer(text))
    if len(matches) != 1:
        raise RuntimeError(f"expected exactly 1 match for {label}, found {len(matches)}")
    return pattern.sub(replacement, text, count=1)


def _update_json_version(path: Path, version: str) -> None:
    text = path.read_text(encoding="utf-8")
    updated = _replace_once(
        re.compile(r'((?:^|\{)\s*"version"\s*:\s*")([^"]+)(")', re.MULTILINE),
        text,
        rf"\g<1>{version}\g<3>",
        f"version in {path}",
    )
    path.write_text(updated, encoding="utf-8")


def _write_version_file(path: Path, version: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(f"{version}\n", encoding="utf-8")


def sync_web_versions(version: SemVer, repo: Path = ROOT) -> None:
    version_str = str(version)
    _write_version_file(repo / VERSION_FILES["web"], version_str)

    pyproject = repo / "backend/pyproject.toml"
    pyproject.write_text(
        _replace_once(
            PYPROJECT_VERSION_RE,
            pyproject.read_text(encoding="utf-8"),
            rf"\g<1>{version_str}\g<3>",
            "version in backend/pyproject.toml",
        ),
        encoding="utf-8",
    )

    _update_json_version(repo / "frontend/package.json", version_str)


def sync_app_versions(version: SemVer, repo: Path = ROOT) -> None:
    version_str = str(version)
    code_str = str(version.android_version_code)
    _write_version_file(repo / VERSION_FILES["app"], version_str)

    _update_json_version(repo / "capacitor/package.json", version_str)

    gradle = repo / "capacitor/native/app/build.gradle"
    gradle_text = gradle.read_text(encoding="utf-8")
    gradle_text = _replace_once(
        GRADLE_VERSION_CODE_RE,
        gradle_text,
        rf"\g<1>{code_str}\g<3>",
        "versionCode in capacitor/native/app/build.gradle",
    )
    gradle_text = _replace_once(
        GRADLE_VERSION_NAME_RE,
        gradle_text,
        rf"\g<1>{version_str}\g<3>",
        "versionName in capacitor/native/app/build.gradle",
    )
    gradle.write_text(gradle_text, encoding="utf-8")


def sync_versions(version: SemVer, repo: Path = ROOT, *, target: str) -> None:
    _validate_target(target)
    if target == "web":
        sync_web_versions(version, repo)
    else:
        sync_app_versions(version, repo)


def compute_bump(current: SemVer, part: str, base_override: str | None = None) -> SemVer:
    if part == "major":
        return SemVer(current.major + 1, 0, 0)
    if part == "minor":
        return SemVer(current.major, current.minor + 1, 0)
    if part == "patch":
        if current.is_prerelease:
            return SemVer(current.major, current.minor, current.patch)
        return SemVer(current.major, current.minor, current.patch + 1)
    if part == "final":
        if not current.is_prerelease:
            raise ValueError(f"{current} is already a final release (use major/minor/patch)")
        return SemVer(current.major, current.minor, current.patch)
    if part in STAGE_OFFSET:
        if base_override:
            base = parse_semver(base_override)
            if base.is_prerelease:
                raise ValueError("--base must be a final MAJOR.MINOR.PATCH version")
            candidate = SemVer(base.major, base.minor, base.patch, part, 1)
            if candidate <= current:
                raise ValueError(
                    f"bumped version {candidate} must be greater than current {current}"
                )
            return candidate
        if current.is_prerelease:
            if current.prerelease_stage == part and current.prerelease_num is not None:
                return SemVer(
                    current.major, current.minor, current.patch, part, current.prerelease_num + 1
                )
            if STAGE_ORDER[part] > STAGE_ORDER[current.prerelease_stage]:
                return SemVer(current.major, current.minor, current.patch, part, 1)
            raise ValueError(
                f"cannot move backwards from {current} to stage {part!r}; "
                "specify --base X.Y.Z for a newer base version"
            )
        return SemVer(current.major, current.minor, current.patch + 1, part, 1)
    raise ValueError(f"unknown bump part: {part!r}")


def _extract_heading_entry(
    lines: list[str],
    headings: list[tuple[int, str, str]],
    changelog_name: str,
    label: str,
    tag_hint: str,
) -> tuple[str, str]:
    matches = [(idx, rest) for idx, h_label, rest in headings if h_label == label]
    if not matches:
        raise ValueError(
            f"{changelog_name} has no entry for [{label}]; "
            f"add a `## [{label}] - YYYY-MM-DD` section before tagging {tag_hint}"
        )
    if len(matches) > 1:
        raise ValueError(f"{changelog_name} has duplicate entries for [{label}]")

    start_idx, date_str = matches[0]
    if not STRICT_DATE_RE.fullmatch(date_str):
        raise ValueError(
            f"{changelog_name} heading for [{label}] must use exact ISO date "
            f"`## [{label}] - YYYY-MM-DD` (got {date_str!r})"
        )
    try:
        datetime.strptime(date_str, "%Y-%m-%d")
    except ValueError as exc:
        raise ValueError(f"invalid release date {date_str!r} in {changelog_name}") from exc

    end_idx = len(lines)
    for h_idx, _, _ in headings:
        if h_idx > start_idx:
            end_idx = h_idx
            break

    body_lines = lines[start_idx + 1 : end_idx]
    body = "\n".join(body_lines).strip()
    meaningful = [
        ln.strip()
        for ln in body_lines
        if ln.strip() and not ln.strip().startswith("#") and not ln.strip().startswith("<!--")
    ]
    if not meaningful:
        raise ValueError(f"{changelog_name} entry for [{label}] has no release notes content")
    return date_str, body


def extract_changelog_entry(
    changelog_path: Path,
    version: str,
    *,
    target: str | None = None,
) -> tuple[str, str]:
    """Validate and extract the formal release entry from CHANGELOG.md.

    - ``target='web'`` requires ``## [Web <version>] - YYYY-MM-DD``.
    - ``target='app'`` requires ``## [App <version>] - YYYY-MM-DD``.
    - ``target='legacy'`` accepts ``## [<version>] - YYYY-MM-DD`` or combined
      ``## [Web <version>] - YYYY-MM-DD`` + ``## [App <version>] - YYYY-MM-DD``.
    - ``target=None`` requires ``## [<version>] - YYYY-MM-DD``.
    """
    if not changelog_path.is_file():
        raise ValueError(f"changelog file not found: {changelog_path}")

    lines = changelog_path.read_text(encoding="utf-8").splitlines()
    headings: list[tuple[int, str, str]] = []
    for idx, line in enumerate(lines):
        m = CHANGELOG_HEADING_RE.match(line)
        if m:
            headings.append((idx, m.group(1).strip(), (m.group(2) or "").strip()))

    if target in CHANGELOG_LABELS:
        label = f"{CHANGELOG_LABELS[target]} {version}"
        tag_hint = f"{TAG_PREFIXES[target]}{version}"
        return _extract_heading_entry(lines, headings, changelog_path.name, label, tag_hint)

    if target == "legacy":
        labels_present = {h_label for _, h_label, _ in headings}
        if version in labels_present:
            return _extract_heading_entry(
                lines, headings, changelog_path.name, version, f"v{version}"
            )
        web_date, web_body = _extract_heading_entry(
            lines, headings, changelog_path.name, f"Web {version}", f"v{version}"
        )
        app_date, app_body = _extract_heading_entry(
            lines, headings, changelog_path.name, f"App {version}", f"v{version}"
        )
        if web_date != app_date:
            raise ValueError(
                f"{changelog_path.name} legacy {version} entries have mismatched dates "
                f"({web_date!r} vs {app_date!r})"
            )
        return web_date, f"## Web {version}\n\n{web_body}\n\n## App {version}\n\n{app_body}"

    if target is not None:
        raise ValueError(f"unknown changelog target {target!r}")

    return _extract_heading_entry(lines, headings, changelog_path.name, version, f"v{version}")


def validate_release_tag(
    tag: str,
    *,
    repo: Path = ROOT,
    changelog: Path | None = None,
    target: str | None = None,
) -> dict[str, object]:
    tag_target, tag_sv = parse_tag(tag)
    if target is not None:
        _validate_target(target)
        if tag_target != target:
            raise ValueError(
                f"tag {tag!r} targets {tag_target!r}, but --target {target!r} was requested"
            )

    changelog_path = changelog if changelog is not None else (repo / "CHANGELOG.md")

    if tag_target == "legacy":
        errors = check_consistency(repo)
        if errors:
            raise ValueError("version drift detected:\n  - " + "\n  - ".join(errors))
        web_sv = read_web_version(repo)
        app_sv = read_app_version(repo)
        if web_sv != tag_sv or app_sv != tag_sv:
            raise ValueError(
                f"historical legacy tag {tag!r} ({tag_sv}) requires versions/web ({web_sv}) "
                f"and versions/app ({app_sv}) to both be {tag_sv}"
            )
        release_date, notes = extract_changelog_entry(changelog_path, str(tag_sv), target="legacy")
        apk_name, sha256_name = apk_artifact_names(tag_sv)
        return {
            "target": "legacy",
            "historical": True,
            "tag": tag.strip(),
            "version": str(tag_sv),
            "version_code": tag_sv.android_version_code,
            "prerelease": tag_sv.is_prerelease,
            "release_date": release_date,
            "apk_name": apk_name,
            "sha256_name": sha256_name,
            "notes": notes,
        }

    errors = check_consistency(repo, target=tag_target)
    if errors:
        raise ValueError(f"{tag_target} version drift detected:\n  - " + "\n  - ".join(errors))

    declared_sv = read_target_version(tag_target, repo)
    if tag_sv != declared_sv:
        source_path = VERSION_FILES[tag_target]
        raise ValueError(
            f"tag {tag!r} ({tag_sv}) does not match {source_path} ({declared_sv}); "
            f"update {source_path} and synced manifests before tagging"
        )

    release_date, notes = extract_changelog_entry(changelog_path, str(tag_sv), target=tag_target)
    result: dict[str, object] = {
        "target": tag_target,
        "historical": False,
        "tag": tag.strip(),
        "version": str(tag_sv),
        "prerelease": tag_sv.is_prerelease,
        "release_date": release_date,
        "notes": notes,
    }
    if tag_target == "app":
        apk_name, sha256_name = apk_artifact_names(tag_sv)
        result["version_code"] = tag_sv.android_version_code
        result["apk_name"] = apk_name
        result["sha256_name"] = sha256_name
    return result


def _show_payload(target: str, repo: Path) -> dict[str, object]:
    sv = read_target_version(target, repo)
    payload: dict[str, object] = {
        "target": target,
        "source": str(VERSION_FILES[target]),
        "version": str(sv),
        "tag": f"{TAG_PREFIXES[target]}{sv}",
        "prerelease": sv.is_prerelease,
    }
    if target == "app":
        apk_name, sha256_name = apk_artifact_names(sv)
        payload["android_version_code"] = sv.android_version_code
        payload["apk_name"] = apk_name
        payload["sha256_name"] = sha256_name
    return payload


def _print_show_block(payload: dict[str, object]) -> None:
    print(f"[{payload['target']}]")
    print(f"  source:               {payload['source']}")
    print(f"  version:              {payload['version']}")
    print(f"  tag:                  {payload['tag']}")
    print(f"  prerelease:           {payload['prerelease']}")
    if payload["target"] == "app":
        print(f"  android_version_code: {payload['android_version_code']}")
        print(f"  apk_name:             {payload['apk_name']}")


def _cmd_show(args: argparse.Namespace) -> int:
    if args.target:
        payload = _show_payload(args.target, args.repo)
        if args.json:
            print(json.dumps(payload, indent=2))
        else:
            _print_show_block(payload)
        return 0

    both = {t: _show_payload(t, args.repo) for t in TARGETS}
    if args.json:
        print(json.dumps(both, indent=2))
    else:
        _print_show_block(both["web"])
        _print_show_block(both["app"])
    return 0


def _cmd_check(args: argparse.Namespace) -> int:
    errors = check_consistency(args.repo, target=args.target)
    if errors:
        print("FAIL: version consistency check failed:", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1
    if args.target == "web":
        sv = read_web_version(args.repo)
        print(f"OK: [web] all web version sources match {sv}")
    elif args.target == "app":
        sv = read_app_version(args.repo)
        print(
            f"OK: [app] all app version sources match {sv} "
            f"(Android versionCode {sv.android_version_code})"
        )
    else:
        web_sv = read_web_version(args.repo)
        app_sv = read_app_version(args.repo)
        print(f"OK: [web] all web version sources match {web_sv}")
        print(
            f"OK: [app] all app version sources match {app_sv} "
            f"(Android versionCode {app_sv.android_version_code})"
        )
    return 0


def _cmd_sync(args: argparse.Namespace) -> int:
    sv = read_target_version(args.target, args.repo)
    sync_versions(sv, args.repo, target=args.target)
    errors = check_consistency(args.repo, target=args.target)
    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        return 1
    if args.target == "app":
        print(f"Synced [app] manifests to {sv} (Android versionCode {sv.android_version_code})")
    else:
        print(f"Synced [web] manifests to {sv}")
    return 0


def _cmd_set(args: argparse.Namespace) -> int:
    sv = parse_semver(args.version)
    sync_versions(sv, args.repo, target=args.target)
    errors = check_consistency(args.repo, target=args.target)
    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        return 1
    if args.target == "app":
        print(f"Set [app] version to {sv} (Android versionCode {sv.android_version_code})")
    else:
        print(f"Set [web] version to {sv}")
    return 0


def _cmd_bump(args: argparse.Namespace) -> int:
    current = read_target_version(args.target, args.repo)
    nxt = compute_bump(current, args.part, args.base)
    sync_versions(nxt, args.repo, target=args.target)
    errors = check_consistency(args.repo, target=args.target)
    if errors:
        for err in errors:
            print(f"ERROR: {err}", file=sys.stderr)
        return 1
    if args.target == "app":
        print(
            f"Bumped [app] version {current} ({current.android_version_code}) -> "
            f"{nxt} ({nxt.android_version_code})"
        )
    else:
        print(f"Bumped [web] version {current} -> {nxt}")
    return 0


def _cmd_validate_tag(args: argparse.Namespace) -> int:
    try:
        info = validate_release_tag(
            args.tag,
            repo=args.repo,
            changelog=args.changelog,
            target=args.target,
        )
    except ValueError as exc:
        print(f"FAIL: {exc}", file=sys.stderr)
        return 1

    if args.notes_out:
        args.notes_out.parent.mkdir(parents=True, exist_ok=True)
        args.notes_out.write_text(f"{info['notes']}\n", encoding="utf-8")

    if args.github_output:
        lines = [
            f"target={info['target']}",
            f"historical={'true' if info['historical'] else 'false'}",
            f"tag={info['tag']}",
            f"version={info['version']}",
            f"prerelease={'true' if info['prerelease'] else 'false'}",
            f"release_date={info['release_date']}",
            f"version_code={info.get('version_code', '')}",
            f"apk_name={info.get('apk_name', '')}",
            f"sha256_name={info.get('sha256_name', '')}",
        ]
        with args.github_output.open("a", encoding="utf-8") as handle:
            handle.write("\n".join(lines) + "\n")

    extra = f", versionCode={info['version_code']}" if "version_code" in info else ""
    print(
        f"OK: tag {info['tag']} validated "
        f"(target={info['target']}, version={info['version']}{extra}, "
        f"prerelease={info['prerelease']}, date={info['release_date']})"
    )
    return 0


def normalize_cert_sha256(raw: str) -> str:
    """Normalize a certificate SHA-256 fingerprint (colon/space/hex) to 64 lowercase ASCII hex."""
    cleaned = re.sub(r"[:\-\s]+", "", raw.strip()).lower()
    if not CERT_SHA256_HEX_RE.fullmatch(cleaned):
        raise ValueError(
            "signing certificate SHA-256 must be 64 ASCII hex characters "
            "(optional colons/spaces, e.g. from keytool -list -v or apksigner --print-certs)"
        )
    return cleaned


def extract_apksigner_sha256(apksigner_output: str) -> str:
    """Extract and normalize the signing certificate SHA-256 digest from apksigner output."""
    raw_matches = APKSIGNER_SHA256_RE.findall(apksigner_output)
    if not raw_matches:
        raise ValueError(
            "expected at least 1 signing certificate SHA-256 digest line "
            "('Signer #N certificate SHA-256 digest: ...' or "
            "'V3.x Signer: certificate SHA-256 digest: ...') in apksigner output, "
            "found 0"
        )
    digests = list(dict.fromkeys(normalize_cert_sha256(raw) for raw in raw_matches))
    if len(digests) != 1:
        raise ValueError(
            "expected exactly 1 unique signing certificate SHA-256 digest in apksigner output, "
            f"found {len(digests)} distinct digests ({', '.join(digests)})"
        )
    return digests[0]


def verify_cert_pin(apksigner_output: str, expected_pin: str) -> str:
    """Verify the APK's signing certificate SHA-256 matches the pinned fingerprint."""
    expected = normalize_cert_sha256(expected_pin)
    actual = extract_apksigner_sha256(apksigner_output)
    if actual != expected:
        raise ValueError(
            f"signing certificate SHA-256 mismatch: built APK signed with {actual}, "
            f"expected pinned {expected}"
        )
    return actual


def _cmd_verify_cert_pin(args: argparse.Namespace) -> int:
    if args.input_file is not None:
        raw_output = args.input_file.read_text(encoding="utf-8")
    else:
        raw_output = sys.stdin.read()
    digest = verify_cert_pin(raw_output, args.expected)
    print(f"OK: signing certificate SHA-256 matches pin ({digest})")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        description="RunNote independent Web/App version and release validator"
    )
    parser.add_argument("--repo", type=Path, default=ROOT, help="Repository root (default: repo)")
    sub = parser.add_subparsers(dest="command", required=True)

    p_show = sub.add_parser("show", help="Show current Web and/or App version info")
    p_show.add_argument(
        "--target", choices=TARGETS, default=None, help="Stream to show (default: both)"
    )
    p_show.add_argument("--json", action="store_true", help="Emit JSON")
    p_show.set_defaults(func=_cmd_show)

    p_check = sub.add_parser(
        "check", help="Fail if version manifests drifted from their stream source"
    )
    p_check.add_argument(
        "--target", choices=TARGETS, default=None, help="Stream to check (default: both)"
    )
    p_check.set_defaults(func=_cmd_check)

    p_sync = sub.add_parser("sync", help="Sync manifests to match the selected stream source")
    p_sync.add_argument(
        "--target", choices=TARGETS, required=True, help="Target stream (web or app)"
    )
    p_sync.set_defaults(func=_cmd_sync)

    p_set = sub.add_parser("set", help="Set a stream version source and sync its manifests")
    p_set.add_argument(
        "--target", choices=TARGETS, required=True, help="Target stream (web or app)"
    )
    p_set.add_argument("version", help="Target SemVer (e.g. 2.8.0 or 2.9.0-rc.1)")
    p_set.set_defaults(func=_cmd_set)

    p_bump = sub.add_parser("bump", help="Bump a stream version and sync its manifests")
    p_bump.add_argument(
        "--target", choices=TARGETS, required=True, help="Target stream (web or app)"
    )
    p_bump.add_argument("part", choices=("major", "minor", "patch", "alpha", "beta", "rc", "final"))
    p_bump.add_argument("--base", help="Base MAJOR.MINOR.PATCH when starting a new prerelease line")
    p_bump.set_defaults(func=_cmd_bump)

    p_tag = sub.add_parser(
        "validate-tag", help="Validate release tag against its stream source and CHANGELOG"
    )
    p_tag.add_argument("tag", help="Git tag name (web-vX.Y.Z or app-vX.Y.Z)")
    p_tag.add_argument(
        "--target",
        choices=TARGETS,
        default=None,
        help="Optional expected stream (must match tag prefix)",
    )
    p_tag.add_argument("--changelog", type=Path, default=None, help="Path to CHANGELOG.md")
    p_tag.add_argument("--notes-out", type=Path, default=None, help="Write extracted notes here")
    p_tag.add_argument(
        "--github-output", type=Path, default=None, help="Append GitHub outputs here"
    )
    p_tag.set_defaults(func=_cmd_validate_tag)

    p_cert = sub.add_parser(
        "verify-cert-pin",
        help="Verify apksigner --print-certs output matches a pinned SHA-256 fingerprint",
    )
    p_cert.add_argument("--expected", required=True, help="Expected SHA-256 certificate digest")
    p_cert.add_argument(
        "--input-file",
        type=Path,
        default=None,
        help="File containing apksigner verify --print-certs output (default: stdin)",
    )
    p_cert.set_defaults(func=_cmd_verify_cert_pin)

    args = parser.parse_args(argv)
    try:
        return args.func(args)
    except (ValueError, RuntimeError) as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())

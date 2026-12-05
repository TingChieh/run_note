"""Offline tests for .github/scripts/changed_areas.py: which CI jobs a change may skip.

backend/.venv/bin/python -m unittest discover -s infra/native/tests -v
"""

import importlib.util
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
spec = importlib.util.spec_from_file_location(
    "changed_areas", REPO / ".github" / "scripts" / "changed_areas.py"
)
changed_areas = importlib.util.module_from_spec(spec)
spec.loader.exec_module(changed_areas)

ALL = {"backend": True, "frontend": True, "infra": True, "android_native": True}
NONE = {
    "backend": False,
    "frontend": False,
    "infra": False,
    "android_native": False,
}


class Classify(unittest.TestCase):
    def test_documentation_only_runs_no_area(self):
        for files in (
            ["docs/66-production-deployment.md"],
            ["README.md", "README.en.md", "AGENTS.md", "CHANGELOG.md", "LICENSE"],
            ["docs/assets/screenshot.png"],
            ["design/specs/cross-platform.md"],
        ):
            self.assertEqual(changed_areas.classify(files), NONE, files)

    def test_frontend_only_skips_backend_and_infra(self):
        self.assertEqual(
            changed_areas.classify(["frontend/src/routes/+layout.svelte", "docs/x.md"]),
            {
                "backend": False,
                "frontend": True,
                "infra": False,
                "android_native": False,
            },
        )

    def test_legacy_capacitor_only_source_runs_no_ci_area(self):
        self.assertEqual(
            changed_areas.classify(
                ["capacitor/native/app/src/main/java/com/tingchieh/runnote/MainActivity.kt"]
            ),
            NONE,
        )

    def test_legacy_capacitor_files_checked_by_active_ci_trigger_relevant_areas(self):
        for path in ("capacitor/package.json", "capacitor/native/app/build.gradle"):
            self.assertEqual(
                changed_areas.classify([path]),
                {
                    "backend": True,
                    "frontend": False,
                    "infra": True,
                    "android_native": False,
                },
                path,
            )
        for path in ("capacitor/.gitignore", "capacitor/scripts/audit-apk-permissions.py"):
            self.assertEqual(
                changed_areas.classify([path]),
                {
                    "backend": False,
                    "frontend": False,
                    "infra": True,
                    "android_native": False,
                },
                path,
            )
        for path in (
            "capacitor/native/app/src/main/res/values/colors.xml",
            "capacitor/native/app/src/main/res/drawable/ic_splash_logo.xml",
        ):
            self.assertEqual(
                changed_areas.classify([path]),
                {
                    "backend": False,
                    "frontend": False,
                    "infra": False,
                    "android_native": True,
                },
                path,
            )

    def test_android_native_and_design_tokens_run_android_native_area(self):
        for path in (
            "android-native/app/src/main/java/com/tingchieh/runnote/MainActivity.kt",
            "design/tokens/tokens.json",
            "design/tokens/tools/build_android_tokens.py",
        ):
            self.assertEqual(
                changed_areas.classify([path]),
                {
                    "backend": False,
                    "frontend": False,
                    "infra": False,
                    "android_native": True,
                },
                path,
            )

    def test_backend_only_skips_frontend_and_infra(self):
        self.assertEqual(
            changed_areas.classify(["backend/app/modules/ai_assistant/provider.py"]),
            {
                "backend": True,
                "frontend": False,
                "infra": False,
                "android_native": False,
            },
        )

    def test_infra_only_skips_both_application_areas(self):
        self.assertEqual(
            changed_areas.classify(["infra/native/ops/backup.sh"]),
            {
                "backend": False,
                "frontend": False,
                "infra": True,
                "android_native": False,
            },
        )

    def test_migrations_scripts_and_manifests_also_run_the_release_rehearsal(self):
        for path in (
            "backend/migrations/versions/0017_x.py",
            "scripts/site-owner.py",
            "backend/requirements.lock",
            "frontend/package.json",
            "frontend/pnpm-lock.yaml",
        ):
            self.assertTrue(changed_areas.classify([path])["infra"], path)

    def test_mixed_changes_union_their_areas(self):
        self.assertEqual(
            changed_areas.classify(["frontend/src/app.css", "backend/app/core/config.py"]),
            {
                "backend": True,
                "frontend": True,
                "infra": False,
                "android_native": False,
            },
        )

    def test_the_ci_definition_itself_runs_everything(self):
        for path in (".github/workflows/ci.yml", ".github/scripts/changed_areas.py"):
            self.assertEqual(changed_areas.classify([path]), ALL, path)

        for path in ("versions/web",):
            self.assertEqual(
                changed_areas.classify([path]),
                {
                    "backend": True,
                    "frontend": False,
                    "infra": True,
                    "android_native": False,
                },
                path,
            )
        self.assertEqual(
            changed_areas.classify(["versions/app"]),
            {
                "backend": True,
                "frontend": False,
                "infra": True,
                "android_native": True,
            },
        )
        self.assertEqual(changed_areas.classify(["versions/other"]), ALL)

    def test_unknown_paths_run_everything(self):
        for path in (".gitignore", "VERSION", "pyproject.toml", "backend.command", "Makefile"):
            self.assertEqual(changed_areas.classify([path, "docs/a.md"]), ALL, path)

    def test_no_file_list_runs_everything(self):
        self.assertEqual(changed_areas.classify([]), ALL)

    def test_a_readme_inside_a_code_directory_is_still_documentation(self):
        # README.md files anywhere are documentation, even under a code directory.
        self.assertEqual(changed_areas.classify(["backend/tests/fixtures/gpx/README.md"]), NONE)


class ChangedFiles(unittest.TestCase):
    def test_events_without_a_usable_diff_yield_nothing(self):
        self.assertEqual(changed_areas.changed_files("workflow_dispatch", "a", "b"), [])
        self.assertEqual(changed_areas.changed_files("push", "0" * 40, "b" * 40), [])
        self.assertEqual(changed_areas.changed_files("push", "a" * 40, ""), [])

    def test_unreachable_base_yields_nothing_so_everything_runs(self):
        self.assertEqual(changed_areas.changed_files("push", "1" * 40, "2" * 40), [])


class CiWorkflowJobs(unittest.TestCase):
    def test_legacy_capacitor_job_removed_and_android_native_preserved(self):
        import re

        ci_text = (REPO / ".github" / "workflows" / "ci.yml").read_text(encoding="utf-8")
        job_names = re.findall(r"^  ([\w-]+):\s*$", ci_text, re.MULTILINE)
        self.assertIn("android-native", job_names)
        self.assertNotIn("android", job_names)
        try:
            import yaml  # type: ignore[import-untyped]
        except ImportError:
            yaml = None
        if yaml is not None:
            parsed = yaml.safe_load(ci_text)
            jobs = parsed["jobs"]
            self.assertNotIn("android", jobs)
            self.assertIn("android-native", jobs)
            self.assertEqual(set(jobs["changes"]["outputs"].keys()), set(changed_areas.AREAS))


if __name__ == "__main__":
    unittest.main()

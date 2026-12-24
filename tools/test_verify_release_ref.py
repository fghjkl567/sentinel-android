"""Regression tests for the release gate; no GitHub API or production secrets."""
import os
import subprocess
import tempfile
import unittest
from pathlib import Path

from verify_release_ref import REQUIRED_JOBS, check_default_branch_ci, check_master_ci, check_tag

HEAD = "a" * 40


class ReleaseRefTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.cwd = Path(self.temp.name)
        self.git("init", "-q")
        self.git("config", "user.email", "ci@example.invalid")
        self.git("config", "user.name", "CI fixture")
        (self.cwd / "app").mkdir()
        (self.cwd / "app/build.gradle.kts").write_text('versionName = "0.1.0"\n')
        self.git("add", "app")
        self.git("commit", "-qm", "fixture")
        self.head = self.git("rev-parse", "HEAD")
        self.git("tag", "-a", "v0.1.0", "-m", "fixture")
        self.env = {"GITHUB_EVENT_NAME": "push", "GITHUB_REF_TYPE": "tag",
                    "GITHUB_REF": "refs/tags/v0.1.0", "GITHUB_SHA": self.head}

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.cwd, text=True).strip()

    def test_correct_annotated_tag_and_commit(self):
        self.assertEqual(self.head, check_tag(self.env, self.cwd))
        self.env["GITHUB_SHA"] = self.git("rev-parse", "refs/tags/v0.1.0")
        self.assertEqual(self.head, check_tag(self.env, self.cwd))

    def test_reject_wrong_event_ref_or_version(self):
        for change in ({"GITHUB_EVENT_NAME": "workflow_dispatch"},
                       {"GITHUB_REF_TYPE": "branch"},
                       {"GITHUB_REF": "refs/tags/v0.2.0"},
                       {"GITHUB_REF": "refs/tags/v0.1.0-rc.1"},
                       {"GITHUB_SHA": "invalid"}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                check_tag(dict(self.env, **change), self.cwd)

    def test_reject_checkout_at_different_commit(self):
        self.git("commit", "--allow-empty", "-qm", "new commit")
        with self.assertRaises(ValueError):
            check_tag(self.env, self.cwd)


class MasterCiTest(unittest.TestCase):
    def setUp(self):
        self.default_branch = "main"
        self.tip = {"ref": "refs/heads/main", "object": {"type": "commit", "sha": HEAD}}
        self.run = {"head_sha": HEAD, "head_branch": "main", "event": "push",
                    "path": ".github/workflows/android-ci.yml", "run_number": 12,
                    "run_attempt": 1, "id": 123, "status": "completed", "conclusion": "success"}
        self.runs = [self.run]
        self.jobs = [{"name": n, "status": "completed", "conclusion": "success"}
                     for n in sorted(REQUIRED_JOBS)]

    def api(self, path):
        if path == "":
            return {"default_branch": self.default_branch}
        if path == f"git/ref/heads/{self.default_branch}":
            return self.tip
        if path.startswith("actions/workflows/android-ci.yml/runs?"):
            return {"total_count": len(self.runs), "workflow_runs": self.runs}
        if path == "actions/runs/123/jobs?filter=latest&per_page=100":
            return {"total_count": len(self.jobs), "jobs": self.jobs}
        raise AssertionError("Unexpected API path: " + path)

    def test_success_main_default_branch(self):
        self.assertEqual(123, check_default_branch_ci(HEAD, self.api))

    def test_success_legacy_master_alias(self):
        self.default_branch = "master"
        self.tip["ref"] = "refs/heads/master"
        self.run["head_branch"] = "master"
        self.assertEqual(123, check_master_ci(HEAD, self.api))

    def test_reject_unsupported_default_branch(self):
        self.default_branch = "dev"
        with self.assertRaises(ValueError):
            check_default_branch_ci(HEAD, self.api)

    def test_wrong_tip(self):
        self.tip["object"]["sha"] = "b" * 40
        with self.assertRaises(ValueError):
            check_default_branch_ci(HEAD, self.api)

    def test_latest_run_must_be_successful(self):
        self.runs.append(dict(self.run, run_number=13, status="in_progress", conclusion=None))
        with self.assertRaises(ValueError):
            check_default_branch_ci(HEAD, self.api)

    def test_reject_unrelated_run(self):
        self.run["event"] = "pull_request"
        with self.assertRaises(ValueError):
            check_default_branch_ci(HEAD, self.api)

    def test_reject_skipped_missing_and_duplicate_jobs(self):
        original = [dict(j) for j in self.jobs]
        for mode in ("skipped", "missing", "duplicate"):
            self.jobs = [dict(j) for j in original]
            if mode == "skipped":
                self.jobs[0]["conclusion"] = "skipped"
            elif mode == "missing":
                self.jobs.pop()
            else:
                self.jobs.append(dict(self.jobs[0]))
            with self.subTest(mode=mode), self.assertRaises(ValueError):
                check_default_branch_ci(HEAD, self.api)


if __name__ == "__main__":
    unittest.main()

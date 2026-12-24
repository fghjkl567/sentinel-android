#!/usr/bin/env python3
"""Fail closed before production signing. This does not replace protected refs."""
import json
import os
import re
import subprocess
import sys
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import Request, urlopen

REQUIRED_JOBS = {"build", "vault-instrumented", "audio-api23", "release-validation"}
ALLOWED_DEFAULT_BRANCHES = {"main", "master"}
SHA = re.compile(r"[0-9a-f]{40}")
VERSION = re.compile(r"(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def git_commit(ref, cwd):
    return subprocess.check_output(
        ["git", "rev-parse", "--verify", ref + "^{commit}"],
        cwd=cwd, text=True, stderr=subprocess.DEVNULL,
    ).strip()


def check_tag(env, cwd):
    require(env.get("GITHUB_EVENT_NAME") == "push" and env.get("GITHUB_REF_TYPE") == "tag",
            "Production signing requires a tag push")
    ref = env.get("GITHUB_REF", "")
    require(ref.startswith("refs/tags/v") and VERSION.fullmatch(ref[11:]),
            "Expected a stable version tag vMAJOR.MINOR.PATCH")
    versions = re.findall(r'^\s*versionName\s*=\s*"([^"]+)"\s*$',
                          (cwd / "app/build.gradle.kts").read_text(), re.M)
    require(len(versions) == 1 and ref == "refs/tags/v" + versions[0],
            "Tag does not match the unique app versionName")
    event_sha = env.get("GITHUB_SHA", "")
    require(SHA.fullmatch(event_sha), "Invalid event SHA")
    head = git_commit("HEAD", cwd)
    require(SHA.fullmatch(head) and head == git_commit(ref, cwd) == git_commit(event_sha, cwd),
            "Checkout, tag and event do not identify the same commit")
    return head


def check_default_branch_ci(head, get_json, branch=None):
    if branch is None:
        repo_meta = get_json("")
        branch = repo_meta.get("default_branch", "")
    require(branch in ALLOWED_DEFAULT_BRANCHES,
            "Unsupported default branch for signed release: " + repr(branch))
    tip = get_json(f"git/ref/heads/{branch}")
    require(tip.get("ref") == f"refs/heads/{branch}" and
            tip.get("object", {}).get("type") == "commit" and
            tip.get("object", {}).get("sha") == head,
            f"Release tag must point to the current {branch} RC tip")
    query = urlencode({"branch": branch, "event": "push", "head_sha": head, "per_page": 100})
    data = get_json("actions/workflows/android-ci.yml/runs?" + query)
    runs = [r for r in data["workflow_runs"]
            if r.get("head_sha") == head and r.get("head_branch") == branch
            and r.get("event") == "push" and r.get("path") == ".github/workflows/android-ci.yml"]
    require(runs, f"No matching {branch} Android CI push run")
    require(data["total_count"] <= 100, "Too many runs to establish latest result")
    latest = max(runs, key=lambda r: (r["run_number"], r["run_attempt"]))
    require(latest.get("status") == "completed" and latest.get("conclusion") == "success",
            f"Latest matching {branch} Android CI has not succeeded")
    run_id = latest["id"]
    require(type(run_id) is int and run_id > 0, "Invalid CI run ID")
    jobs = get_json(f"actions/runs/{run_id}/jobs?filter=latest&per_page=100")
    require(jobs["total_count"] == len(jobs["jobs"]), "Incomplete CI job list")
    for name in REQUIRED_JOBS:
        found = [j for j in jobs["jobs"] if j.get("name") == name]
        require(len(found) == 1 and found[0].get("status") == "completed"
                and found[0].get("conclusion") == "success",
                f"Required {branch} CI job missing or unsuccessful: " + name)
    return run_id


def check_master_ci(head, get_json):
    return check_default_branch_ci(head, get_json, branch="master")


def main():
    env = os.environ
    head = check_tag(env, Path.cwd())
    repo = env.get("GITHUB_REPOSITORY", "")
    require(re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", repo), "Invalid repository")
    token = env.get("GH_TOKEN", "")
    require(token, "Missing read-only GitHub token")
    api = "https://api.github.com/repos/" + repo

    def get_json(path):
        url = api + ("/" + path if path else "")
        req = Request(url, headers={"Authorization": "Bearer " + token,
                      "Accept": "application/vnd.github+json",
                      "X-GitHub-Api-Version": "2022-11-28"})
        with urlopen(req, timeout=30) as response:
            return json.load(response)

    run_id = check_default_branch_ci(head, get_json)
    print(f"Release ref verified: {head}; successful default-branch CI #{run_id}")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        # Never dump environment, HTTP headers, or response bodies.
        print("Release ref validation failed: " + str(error), file=sys.stderr)
        sys.exit(1)

#!/usr/bin/env python3
"""Stage a release as a Git tree without running any code supplied by that release."""
from datetime import datetime
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
from urllib.request import urlopen

UPSTREAM = "zoga2o3-ops/Nuvio-One"
PIN = "household/sync-release.json"
PROTECTED = (
    ".github", "household", "keystore", ".gitmodules", ".gitattributes", "libmpv-android",
    "app/src/main/java/com/nuvio/tv/household", "app/src/test/java/com/nuvio/tv/household",
    "app/src/main/res/values/household_strings.xml",
)


def git(*args, index=None, data=None):
    env = dict(os.environ, GIT_TERMINAL_PROMPT="0", GIT_NO_REPLACE_OBJECTS="1")
    if index:
        env["GIT_INDEX_FILE"] = str(index)
    return subprocess.run(
        ["git", "-c", "core.hooksPath=/dev/null", *args],
        input=data, stdout=subprocess.PIPE, env=env, check=True
    ).stdout


def latest():
    # Use published releases only. Never accept a repository, version, or SHA from an event.
    with urlopen(f"https://api.github.com/repos/{UPSTREAM}/releases/latest", timeout=30) as r:
        release = json.load(r)
    if release["draft"] or release["prerelease"]:
        raise ValueError("This release is not on the published release track")
    return release["tag_name"], release["published_at"]


def timestamp(value):
    return datetime.strptime(value, "%Y-%m-%dT%H:%M:%SZ")


def promotion_stamp(run_id, attempt):
    return f"Household-Sync: {run_id}.{attempt}"


def release_ready(event, repo, sha):
    """Allow a reviewed exact SHA, or the single promotion created by this run."""
    run = event.get("workflow_run")
    if run is None:
        return event.get("inputs", {}).get("release_sha") == sha
    if (run["conclusion"] != "success" or run["head_repository"]["full_name"] != repo
            or run["path"] != ".github/workflows/household-sync.yml"
            or run["event"] not in ("schedule", "workflow_dispatch")
            or run["head_branch"] != event["repository"]["default_branch"]
            or sha == run["head_sha"]):
        return False
    parents = git("show", "-s", "--format=%P", sha).decode().strip()
    message = git("show", "-s", "--format=%B", sha).decode().strip()
    stamp = promotion_stamp(run["id"], run["run_attempt"])
    pin = json.loads(git("show", f"{sha}:{PIN}"))
    return (parents == run["head_sha"]
            and message == f"Update Nuvio Household from {UPSTREAM} {pin['tag']}\n\n{stamp}"
            and git("show", f"{sha}^:{PIN}") != git("show", f"{sha}:{PIN}"))


def release_settings(server, run_number):
    # The origin is embedded in the Android application. Never allow userinfo or parameters.
    label = r"[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"
    url = re.fullmatch(rf"https://((?:{label}\.)+[a-z]{{2,63}})(?::([0-9]{{1,5}}))?/?",
                       server, re.IGNORECASE | re.ASCII)
    if (not url or url[1].lower().endswith((".invalid", ".example", ".test", ".localhost"))
            or not 1 <= int(url[2] or 443) <= 65535):
        raise ValueError("Configure HOUSEHOLD_SERVER as a public HTTPS origin")
    number = int(run_number)
    if not 1 <= number <= 2_099_000_000:
        raise ValueError("Invalid Android version number")
    return f"1.0.{number}", 1_000_000 + number


def stage(tag, published, remote):
    old = json.loads(git("show", f"HEAD:{PIN}"))
    for name in (old["tag"], tag):
        if not re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9._+-]{0,100}", name):
            raise ValueError("Unexpected tag format. Manual review required.")
        git("check-ref-format", f"refs/tags/{name}")
    if tag == old["tag"]:
        return None
    if timestamp(published) <= timestamp(old["published_at"]):
        raise ValueError("Latest release is older than or tied with the pin. Manual review required.")
    # Fetch the two snapshots independently of the downstream project's history.
    git("fetch", "--quiet", "--no-tags", "--no-recurse-submodules", "--depth=1", remote,
        f"+refs/tags/{old['tag']}:refs/household/base",
        f"+refs/tags/{tag}:refs/household/next")
    base, head = [git("rev-parse", f"refs/household/{name}^{{commit}}").decode().strip()
                  for name in ("base", "next")]
    if base != old["commit"]:
        raise ValueError("Upstream base tag moved. Manual review required.")
    pin = dict(tag=tag, commit=head, published_at=published)
    patch = git("diff", "--binary", "--full-index", "--no-renames", "--no-ext-diff",
                "--no-textconv", base, head, "--", ".",
                *(f":(exclude,top){p}" for p in PROTECTED))
    with tempfile.TemporaryDirectory() as tmp:
        index = Path(tmp) / "index"
        git("read-tree", "HEAD", index=index)
        if patch:
            git("apply", "--cached", "--3way", "--whitespace=nowarn", index=index, data=patch)
        # Recheck the staged tree itself, not just the input pathspecs.
        for path in git("diff", "--cached", "--name-only", "--no-renames", "-z", "HEAD",
                        index=index).split(b"\0"):
            name = path.decode("utf-8").lower()
            if any(name == p or name.startswith(p + "/") for p in PROTECTED):
                raise ValueError("Protected path modification. Manual review required.")
        blob = git("hash-object", "-w", "--stdin",
                   data=(json.dumps(pin, indent=2) + "\n").encode()).decode().strip()
        git("update-index", "--add", "--cacheinfo", f"100644,{blob},{PIN}", index=index)
        return git("write-tree", index=index).decode().strip()


def main():
    if sys.argv[1:] == ["release-ready"]:
        event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
        sha = os.environ["GITHUB_SHA"]
        if git("rev-parse", "HEAD").decode().strip() != sha:
            raise ValueError("Release checkout changed")
        if not release_ready(event, os.environ["GITHUB_REPOSITORY"], sha):
            if os.environ["GITHUB_EVENT_NAME"] == "workflow_dispatch":
                raise ValueError("Manual release requires the exact reviewed default-branch SHA")
            print("No matching promotion from this sync run.")
            return
        version, code = release_settings(os.environ["HOUSEHOLD_SERVER"], os.environ["GITHUB_RUN_NUMBER"])
        with open(os.environ["GITHUB_OUTPUT"], "a") as out:
            print(f"version={version}\ncode={code}", file=out)
        return
    if sys.argv[1:] not in (["check"], ["promote"]):
        raise SystemExit("Use check in a disposable CI checkout or promote on a clean runner.")
    if git("status", "--porcelain"):
        raise ValueError("Requires a clean checkout")
    tag, published = latest()
    tree = stage(tag, published, f"https://github.com/{UPSTREAM}.git")
    if sys.argv[1] == "promote":
        if not tree or tree != os.environ["TESTED_TREE"]:
            raise ValueError("Release changed after verification. Re-run the workflow.")
        # No checkout or execution of the new code on this runner.
        result = git("commit-tree", tree, "-p", "HEAD", "-m",
                     f"Update Nuvio Household from {UPSTREAM} {tag}", "-m",
                     promotion_stamp(os.environ["GITHUB_RUN_ID"],
                                     os.environ["GITHUB_RUN_ATTEMPT"])).decode().strip()
        output = "commit=" + result
    elif tree:
        git("read-tree", "--reset", "-u", tree)
        output = "tree=" + tree
    else:
        print("Already on the latest published release.")
        output = "tree="
    with open(os.environ["GITHUB_OUTPUT"], "a") as out:
        print(output, file=out)


if __name__ == "__main__":
    main()

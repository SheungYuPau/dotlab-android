#!/usr/bin/env python3
"""Package, deliver or recheck only the reviewed DotLab Pilot prerelease. No signing or stable release."""
import argparse
import hashlib
import io
import json
import re
import zipfile
import os
from pathlib import Path
import subprocess
import sys
import tempfile

sys.path.insert(0, str(Path(__file__).resolve().parent))
from verify_apk import META, ROOT, digest, require, verify

OWNER = "SheungYuPau"
REPO = OWNER + "/dotlab-android"
TAG = "v0.2.0-alpha.1"
APK = f"DotLab-{TAG}.apk"
SOURCE = f"DotLab-{TAG}-source.zip"
TITLE = f"DotLab Pilot {TAG}"
API = "repos/" + REPO
PUBLIC = f"https://github.com/{REPO}/releases"
UNSIGNED = ROOT / "out/DotLab-unsigned.apk"


def git(*args):
    return subprocess.check_output(["git", "--no-replace-objects", *args], text=True).strip()


def source():
    require(META["tag"] == TAG, "Unexpected version")
    require(not git("status", "--porcelain"), "Start from a clean tagged checkout")
    commit = git("rev-parse", "HEAD")
    ref = "refs/tags/" + TAG
    require(git("cat-file", "-t", ref) == "tag" and git("rev-parse", ref + "^{}") == commit,
            "An annotated alpha tag must point to HEAD")
    subprocess.run([sys.executable, "-I", "tools/attribution.py"], check=True)
    return commit, git("rev-parse", ref)


def archive():
    """Only regular UTF-8 blobs in the tagged Git tree. Stable timestamps, no compression."""
    tree = subprocess.check_output(["git", "--no-replace-objects", "ls-tree", "-rz", "HEAD"], cwd=ROOT)
    result = io.BytesIO()
    with zipfile.ZipFile(result, "w") as package:
        for item in sorted(tree.rstrip(b"\0").split(b"\0"), key=lambda r: r.split(b"\t", 1)[1]):
            meta, name = item.decode("utf-8").split("\t", 1)
            mode, kind, sha = meta.split()
            require(kind == "blob" and mode in ("100644", "100755"), "Only regular source files")
            require(re.fullmatch(r"[A-Za-z0-9_.\-/]+", name)
                    and not any(part in ("", ".", "..", ".git") for part in name.split("/"))
                    and (name.endswith((".md", ".txt", ".sh", ".java", ".py", ".xml", ".sha256",
                                        ".json", ".yml", ".lock")) or
                         name in ("LICENSE", ".gitignore", ".gitattributes")), "Unreviewed source file type")
            data = subprocess.check_output(["git", "--no-replace-objects", "cat-file", "blob", sha], cwd=ROOT)
            require("\0" not in data.decode("utf-8"), "No binary files")
            zi = zipfile.ZipInfo(f"DotLab-{TAG}/{name}", (1980, 1, 1, 0, 0, 0))
            zi.create_system = 3
            zi.external_attr = int(mode, 8) << 16
            package.writestr(zi, data)
    return result.getvalue()


def files(commit, tag_id):
    info = dict(META, repository=REPO, commit=commit, tagObject=tag_id)
    parts = {
        SOURCE: archive(),
        "BUILD.json": (json.dumps(info, indent=2, sort_keys=True) + "\n").encode(),
        "ACCEPTANCE.txt": (ROOT / "docs/ACCEPTANCE.txt").read_bytes(),
        "LICENSE.txt": (ROOT / "LICENSE").read_bytes(),
    }
    checks = {k: hashlib.sha256(v).hexdigest() for k, v in parts.items()}
    checks[APK] = META["apkSha256"]
    parts["SHA256SUMS.txt"] = "".join(
        f"{value}  {name}\n" for name, value in sorted(checks.items())
    ).encode()
    return parts


def prepare(directory, signed, commit, tag_id):
    verify(UNSIGNED, signed)
    payload = files(commit, tag_id)
    payload[APK] = signed.read_bytes()
    require(hashlib.sha256(payload[APK]).hexdigest() == META["apkSha256"], "APK changed")
    directory.mkdir(parents=True, exist_ok=True)
    require(not any(directory.iterdir()), "Use a new empty output directory")
    for name, data in payload.items():
        with (directory / name).open("xb") as stream:
            stream.write(data)
    return sorted(directory.iterdir())


def api(path, *opts):
    return json.loads(subprocess.check_output(
        ["gh", "api", "--hostname", "github.com", path, *opts]))


def remote(commit, tag_id, publishing):
    repo = api(API)
    require(repo["full_name"] == REPO and repo["owner"]["type"] == "User" and repo["owner"]["login"] == OWNER
            and repo["visibility"] == "public" and not repo["fork"], "Unexpected repository")
    if publishing:
        require(api("user")["login"] == OWNER and repo["permissions"]["push"],
                "Use the authorized personal owner account")
        require(repo["default_branch"] == "main" and api(API + "/commits/main")["sha"] == commit,
                "The prerelease must match main")
    ref = api(API + "/git/ref/tags/" + TAG)["object"]
    require(ref["type"] == "tag" and ref["sha"] == tag_id, "Remote tag differs")
    target = api(API + "/git/tags/" + tag_id)["object"]
    require(target["type"] == "commit" and target["sha"] == commit, "Remote commit differs")
    runs = api(API + "/actions/workflows/ci.yml/runs?head_sha=" + commit + "&per_page=100")
    required = {"Commit attribution", "Build and test", "Android framework", "Private bridge and MCP"}
    for run in runs["workflow_runs"]:
        if (run["head_sha"] == commit and run["event"] in ("push", "workflow_dispatch")
                and run["head_branch"] == TAG):
            require(run["conclusion"] == "success", "Latest alpha CI run has not passed")
            jobs = api(API + f"/actions/runs/{int(run['id'])}/jobs")["jobs"]
            if required <= {j["name"] for j in jobs if j["conclusion"] == "success"}:
                print("CI", run["html_url"])
                return
            break
    raise SystemExit("No successful CI run with all four jobs on this tag")


def check_release(release, draft, expected):
    require(set(expected) == {APK, SOURCE, "ACCEPTANCE.txt", "BUILD.json", "LICENSE.txt", "SHA256SUMS.txt"},
            "Six approved files are required")
    require(release.get("author",{}).get("login") == OWNER and release["tag_name"] == TAG and release["name"] == TITLE
            and release["prerelease"] is True and release["draft"] is draft,
            "Unexpected release state")
    require(release["body"].replace("\r\n", "\n").strip() ==
            (ROOT / "release/notes.md").read_text(encoding="utf-8").strip(),
            "Unexpected release notes")
    assets = release["assets"]
    require(len(assets) == len(expected) and {a["name"] for a in assets} == set(expected),
            "Unexpected asset list")
    for asset in assets:
        name = asset["name"]
        require(asset["state"] == "uploaded" and asset["digest"] == "sha256:" + expected[name],
                "Asset digest or state mismatch")
        if not draft:
            require(asset["browser_download_url"] == f"{PUBLIC}/download/{TAG}/{name}",
                    "Unexpected public download URL")
    if not draft:
        require(release["html_url"] == PUBLIC + "/tag/" + TAG, "Wrong release URL")


def publish(paths, commit):
    expected = {p.name: digest(p) for p in paths}
    # Never overwrite a release or an asset. A matching interrupted draft can be resumed.
    def matching():
        return [r for r in api(API + "/releases?per_page=100") if r["tag_name"] == TAG]

    found = matching()
    if not found:
        subprocess.run(["gh", "release", "create", TAG, "--repo", "github.com/" + REPO,
                        "--verify-tag", "--target", commit, "--title", TITLE,
                        "--notes-file", "release/notes.md", "--draft", "--prerelease",
                        "--latest=false", *paths], check=True)
        found = matching()
    require(len(found) == 1, "Check existing drafts before continuing")
    require(found[0].get("target_commitish") == commit, "Draft target differs from the audited commit")
    check_release(found[0], True, expected)
    path = API + f"/releases/{int(found[0]['id'])}"
    # Publishing a draft is the only state transition this utility will perform.
    check_release(api(path, "-X", "PATCH", "-F", "prerelease=true", "-F", "draft=false",
                      "-f", "make_latest=false"), False, expected)


def public_check(commit, tag_id):
    expected = {k: hashlib.sha256(v).hexdigest() for k, v in files(commit, tag_id).items()}
    expected[APK] = META["apkSha256"]
    release = api(API + "/releases/tags/" + TAG)
    check_release(release, False, expected)
    with tempfile.TemporaryDirectory() as temp:
        for asset in release["assets"]:
            path = Path(temp) / asset["name"]
            # Public browser URLs only, without gh authentication headers or curl config.
            subprocess.run(["curl", "-q", "-fsSL", "--proto", "=https", "--proto-redir", "=https",
                            "--max-filesize", "1048576", "--max-time", "90", "--retry", "2",
                            "-o", path, asset["browser_download_url"]], check=True)
            require(path.stat().st_size == asset["size"] and digest(path) == expected[path.name],
                    "Downloaded file differs")
            print("Verified", asset["browser_download_url"])
        verify(UNSIGNED, Path(temp) / APK)
    print(release["html_url"], commit, "prerelease=true draft=false")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    actions = parser.add_subparsers(dest="command", required=True)
    local = actions.add_parser("prepare", help="offline only")
    local.add_argument("apk", type=Path)
    local.add_argument("empty_directory", type=Path)
    send = actions.add_parser("publish", help="create and publish the reviewed prerelease")
    send.add_argument("apk", type=Path)
    actions.add_parser("verify", help="read back the public release and download the assets")
    args = parser.parse_args()
    os.chdir(ROOT)
    commit, tag_id = source()
    if args.command == "prepare":
        for path in prepare(args.empty_directory, args.apk, commit, tag_id):
            print(digest(path), path.name)
        return
    if args.command == "publish":
        with tempfile.TemporaryDirectory() as temp:
            paths = prepare(Path(temp), args.apk, commit, tag_id)
            remote(commit, tag_id, True)
            publish(paths, commit)
    remote(commit, tag_id, False)
    public_check(commit, tag_id)


if __name__ == "__main__":
    main()

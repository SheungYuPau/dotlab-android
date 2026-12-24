"""Offline release gates. All GitHub, subprocess and download boundaries are fakes."""
import copy
import hashlib
import io
from pathlib import Path
import sys
import tempfile
import unittest
import zipfile
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import alpha

COMMIT, TAG_ID = "1" * 40, "2" * 40


def remote_fixture():
    return {
        "user": {"login": alpha.OWNER},
        alpha.API: {"full_name": alpha.REPO, "owner": {"type": "User", "login": alpha.OWNER}, "fork": False,
                    "visibility": "public", "default_branch": "main", "permissions": {"push": True}},
        alpha.API + "/commits/main": {"sha": COMMIT},
        alpha.API + "/git/ref/tags/" + alpha.TAG: {"object": {"type": "tag", "sha": TAG_ID}},
        alpha.API + "/git/tags/" + TAG_ID: {"object": {"type": "commit", "sha": COMMIT}},
        alpha.API + "/actions/workflows/ci.yml/runs?head_sha=" + COMMIT + "&per_page=100": {
            "workflow_runs": [{"head_sha": COMMIT, "head_branch": alpha.TAG, "event": "push",
                               "conclusion": "success", "id": 7, "html_url": "synthetic"}]},
        alpha.API + "/actions/runs/7/jobs": {"jobs": [
            {"name": name, "conclusion": "success"}
            for name in ("Commit attribution", "Build and test", "Android framework", "Private bridge and MCP")]},
    }


class ReleaseTest(unittest.TestCase):
    def setUp(self):
        # The distributed source ZIP must be testable outside a Git checkout.
        with patch.object(alpha, "archive", return_value=b"synthetic archive"):
            parts = alpha.files(COMMIT, TAG_ID)
        self.checks = {k: hashlib.sha256(v).hexdigest() for k, v in parts.items()}
        self.checks[alpha.APK] = alpha.META["apkSha256"]
        self.public = {
            "id": 87, "author": {"login": alpha.OWNER}, "tag_name": alpha.TAG, "target_commitish": COMMIT,
            "name": alpha.TITLE, "draft": False, "prerelease": True,
            "html_url": f"{alpha.PUBLIC}/tag/{alpha.TAG}",
            "body": (alpha.ROOT / "release/notes.md").read_text(encoding="utf-8"),
            "assets": [{"name": name, "state": "uploaded", "digest": "sha256:" + digest,
                        "browser_download_url": f"{alpha.PUBLIC}/download/{alpha.TAG}/{name}"}
                       for name, digest in self.checks.items()],
        }
        self.draft = dict(self.public, draft=True)

    def test_source_zip_reproduces_order_and_rejects_binary_paths_and_links(self):
        first = b"100644 blob " + COMMIT.encode() + b"\tdocs/a.md\0"
        second = b"100755 blob " + TAG_ID.encode() + b"\ttools/b.sh\0"
        def generate(tree, *files):
            with patch.object(alpha.subprocess, "check_output", side_effect=[tree, *files]):
                return alpha.archive()
        payload = generate(first + second, b"doc", b"check")
        self.assertEqual(payload, generate(second + first, b"doc", b"check"))
        with zipfile.ZipFile(io.BytesIO(payload)) as package:
            self.assertEqual(package.namelist(), [f"DotLab-{alpha.TAG}/docs/a.md", f"DotLab-{alpha.TAG}/tools/b.sh"])
            self.assertEqual(package.read(package.namelist()[1]), b"check")
        for invalid in (first.replace(b"100644", b"120000"),
                        first.replace(b"docs/a.md", b"../a.md"),
                        first.replace(b"docs/a.md", b"private.pem"),
                        first.replace(b"docs/a.md", b"build.apk")):
            with self.assertRaises(SystemExit):
                generate(invalid, b"synthetic")
        with self.assertRaises(SystemExit):
            generate(first, b"x\0x")

    def test_metadata_and_files(self):
        self.assertEqual(len(self.checks), 6)
        alpha.check_release(self.draft, True, self.checks)
        alpha.check_release(self.public, False, self.checks)
        for changes in ({"author": {"login": "unexpected"}}, {"draft": True}, {"prerelease": False}, {"tag_name": "v0.2.0"},
                        {"body": "unexpected"}, {"html_url": "https://example.invalid"},
                        {"assets": self.public["assets"][1:]},
                        {"assets": self.public["assets"] * 2}):
            with self.assertRaises(SystemExit):
                alpha.check_release(dict(self.public, **changes), False, self.checks)

    def test_altered_asset(self):
        for field in ("digest", "browser_download_url", "state", "name"):
            bad = copy.deepcopy(self.public)
            bad["assets"][0][field] = "changed"
            with self.assertRaises(SystemExit):
                alpha.check_release(bad, False, self.checks)

    def test_remote_requires_owner_public_tag_and_green_jobs(self):
        data = remote_fixture()
        with patch.object(alpha, "api", side_effect=data.__getitem__):
            alpha.remote(COMMIT, TAG_ID, True)
        for route, field, wrong in (
            ("user", "login", "other"), (alpha.API, "visibility", "private"),
            (alpha.API, "owner", {"type": "Organization"}),
            (alpha.API, "owner", {"type": "User", "login": "unexpected"}), (alpha.API, "fork", True),
            (alpha.API, "permissions", {"push": False}), (alpha.API + "/commits/main", "sha", "wrong"),
            (alpha.API + "/git/tags/" + TAG_ID, "object", {"type": "commit", "sha": TAG_ID}),
            (alpha.API + "/actions/runs/7/jobs", "jobs", []),
        ):
            data = remote_fixture()
            data[route][field] = wrong
            with patch.object(alpha, "api", side_effect=data.__getitem__), self.assertRaises(SystemExit):
                alpha.remote(COMMIT, TAG_ID, True)

    def test_publication_only_transitions_a_verified_draft(self):
        with tempfile.TemporaryDirectory() as folder:
            paths = [Path(folder) / name for name in self.checks]
            with patch.object(alpha, "digest", side_effect=lambda p: self.checks[p.name]), \
                    patch.object(alpha, "api", side_effect=[[], [self.draft], self.public]) as api, \
                    patch.object(alpha.subprocess, "run") as command:
                alpha.publish(paths, COMMIT)
                invocation = command.call_args.args[0]
                for flag in ("--draft", "--prerelease", "--latest=false", "--verify-tag"):
                    self.assertIn(flag, invocation)
                self.assertNotIn("--clobber", invocation)
                self.assertEqual(api.call_args.args, (alpha.API + "/releases/87", "-X", "PATCH",
                                 "-F", "prerelease=true", "-F", "draft=false", "-f", "make_latest=false"))

    def test_prior_success_does_not_override_pending_or_failed_run(self):
        for conclusion in (None, "cancelled", "failure"):
            data = remote_fixture()
            path = alpha.API + "/actions/workflows/ci.yml/runs?head_sha=" + COMMIT + "&per_page=100"
            runs = data[path]["workflow_runs"]
            runs.insert(0, dict(runs[0], id=8, conclusion=conclusion))
            with patch.object(alpha, "api", side_effect=data.__getitem__), self.assertRaises(SystemExit):
                alpha.remote(COMMIT, TAG_ID, True)

    def test_existing_release_or_incomplete_draft_stops(self):
        paths = [Path(name) for name in self.checks]
        for item in (self.public, dict(self.draft, assets=[]), dict(self.draft, target_commitish=TAG_ID)):
            with patch.object(alpha, "api", return_value=[item]) as api, \
                    patch.object(alpha, "digest", side_effect=lambda p: self.checks[p.name]), \
                    patch.object(alpha.subprocess, "run") as run, self.assertRaises(SystemExit):
                alpha.publish(paths, COMMIT)
            self.assertEqual(api.call_count, 1)
            run.assert_not_called()


if __name__ == "__main__":
    unittest.main()

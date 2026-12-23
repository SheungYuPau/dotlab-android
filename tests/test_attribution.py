"""Synthetic attribution checks, including real Git objects in a temporary repo."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

TOOLS = Path(__file__).resolve().parents[1] / "tools"
sys.path.insert(0, str(TOOLS))
from attribution import blocked


def record(author="Alex <alex@example.invalid>", committer="Pat <pat@example.invalid>",
           message="Synthetic change"):
    return (f"author {author} 1 +0000\ncommitter {committer} 2 +0000\n\n{message}\n").encode()


class AttributionTest(unittest.TestCase):
    def test_regular_names_and_prose(self):
        self.assertFalse(blocked(record(message="Document Claude compatibility\n\n"
                                        "Co-authored-by: Sam <sam@example.invalid>")))
        self.assertFalse(blocked(record(author="Claudette <c@example.invalid>")))

    def test_automated_credit(self):
        for identity in ("Claude <c@example.invalid>", "Claude Code <c@example.invalid>",
                         "claude[bot] <c@example.invalid>", "CI <123+claude-code[bot]@users.noreply.github.com>",
                         "CI <noreply@anthropic.com>", "ＣＬＡＵＤＥ <c@example.invalid>",
                         "Clau\u200bdeCode <c@example.invalid>"):
            with self.subTest(identity=identity):
                self.assertEqual(["author"], blocked(record(author=identity)))
                self.assertEqual(["committer"], blocked(record(committer=identity)))
                self.assertEqual(["credit"], blocked(record(message="Co-authored-by: " + identity)))

    def test_squash_and_folded_credits(self):
        for trailer in ("Co-AuThOrEd-By:   CLAUDE", "  Co‑authored‑by： Claude",
                        "Coauthored-by: ClaudeCode", "Co-authored-by:\n\tClaude [bot]",
                        "Co-committed-by = Claude"):
            with self.subTest(trailer=trailer):
                self.assertEqual(["credit"], blocked(record(message="Title\n\n" + trailer + "\nOther")))

    def test_missing_or_ambiguous_identity_fails(self):
        with self.assertRaises(ValueError):
            blocked(b"author a\n\nbody")
        with self.assertRaises(ValueError):
            blocked(b"author a\n" + record())

    def test_initial_commit_and_hidden_ancestor(self):
        with tempfile.TemporaryDirectory() as root:
            env = {k: v for k, v in os.environ.items() if not k.startswith("GIT_")}
            env.update(HOME=root, GIT_CONFIG_NOSYSTEM="1", GIT_AUTHOR_NAME="Test",
                       GIT_COMMITTER_NAME="Test", GIT_AUTHOR_EMAIL="t@example.invalid",
                       GIT_COMMITTER_EMAIL="t@example.invalid")

            def invoke(*cmd):
                return subprocess.run(cmd, cwd=root, env=env, capture_output=True, text=True)

            def commit(message):
                invoke("git", "commit", "--quiet", "--allow-empty", "-m", message).check_returncode()

            def check():
                return invoke(sys.executable, "-I", TOOLS / "attribution.py")

            invoke("git", "init", "--quiet", "-b", "main").check_returncode()
            commit("First")
            self.assertEqual(check().returncode, 0)
            commit("Second\n\nCo-authored-by: Claude <bot@example.invalid>")
            commit("Third")
            result = check()
            self.assertEqual(result.returncode, 1)
            self.assertIn("Inspected 3 commits, blocked 1", result.stdout)
            self.assertNotIn("bot@example.invalid", result.stderr)


if __name__ == "__main__":
    unittest.main()

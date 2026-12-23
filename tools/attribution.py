#!/usr/bin/env python3
"""Inspect raw identities and credit lines in every commit reachable from HEAD."""
import re
import subprocess
import sys
import unicodedata

# Inspect credit lines anywhere in a message, including squash-commit text.
CREDIT = re.compile(r"^\s*co[\s-]*(?:authored|committed)[\s-]*by\s*[:=]\s*(.*)$")
CLAUDE = re.compile(
    r"(?<![a-z0-9])claude(?:[\s._-]*(?:code|ai|bot|agent|app))*(?![a-z0-9])"
    r"|(?:no-?reply|bot)@anthropic\.com\b"
)


def normalize(text):
    text = unicodedata.normalize("NFKC", text).casefold()
    return "".join("-" if unicodedata.category(c) == "Pd" else c
                   for c in text if unicodedata.category(c) != "Cf")


def blocked(raw):
    header, sep, message = raw.partition(b"\n\n")
    if not sep:
        raise ValueError("missing commit body separator")
    lines = header.split(b"\n")
    result = []
    for key in ("author", "committer"):
        values = [line.split(b" ", 1)[1] for line in lines if line.startswith(key.encode() + b" ")]
        if len(values) != 1:
            raise ValueError("ambiguous identity")
        if CLAUDE.search(normalize(values[0].decode("utf-8", errors="replace"))):
            result.append(key)
    credit = False
    for line in normalize(message.decode("utf-8", errors="replace")).splitlines():
        match = CREDIT.match(line)
        credit = bool(match) or (credit and line.startswith((" ", "\t")))
        if credit and CLAUDE.search(line):
            result.append("credit")
            break
    return result


def git(*args):
    return subprocess.check_output(["git", "--no-replace-objects", *args])


def main():
    if git("rev-parse", "--is-shallow-repository").strip() != b"false":
        raise SystemExit("Full Git history is required")
    ids = git("rev-list", "HEAD").decode("ascii").splitlines()
    if not ids:
        raise SystemExit("No history to inspect")
    rejected = 0
    for sha in ids:
        fields = blocked(git("cat-file", "commit", sha))
        if fields:
            # Never log contributor addresses or untrusted message content.
            print(sha, "blocked attribution in", ", ".join(fields), file=sys.stderr)
            rejected += 1
    print(f"Inspected {len(ids)} commits, blocked {rejected}")
    return int(rejected != 0)


if __name__ == "__main__":
    sys.exit(main())

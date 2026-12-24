# Pilot prerelease controls · 预发行核查

This workflow is scoped to the personal public repository `SheungYuPau/dotlab-android` and the reviewed `v0.2.0-alpha.1`. No stable release, signing service, store submission, auto-update or device installation is part of it.

1. Confirm the authorized account and repository, expected parent of `main`, old tag, old release and absence of a conflicting version. Inspect every changed file and the complete reachable Git history. Exclude keys, credentials, captures, private paths, real content, usernames of unrelated people and third-party applications. Use truthful automated Git attribution for an authorized first-party release. Follow the [contribution policy](../CONTRIBUTING.md) for third-party work.
2. Run [the build and verification steps](BUILD.md), the optional Android framework suite and [TLS and MCP tests](BRIDGE.md). Inspect the signed payload, certificate validity, permissions and behavior using only synthetic fixtures. Remove test signing material after the final build. Keep the approved APK separate from Git. No private key goes to GitHub.
3. Commit only audited source. Fast-forward the expected branch without replacing anyone's work. Use an annotated tag on that commit. Never force-push, retag an existing version or replace an existing asset. The automation identity does not attest to a personal review or cryptographic Git signature.
4. [CI](../.github/workflows/ci.yml) checks attribution, unsigned builds and the private companion on pushes, pull requests, merge groups and manual runs. The alpha tag also requires the pinned digest and Android framework suite. Manual runs also exercise the framework. Check all four job conclusions on the exact tag before publication.
5. From a clean full checkout with that tag, place the reviewed signed APK under `out/input/`. Run the preparation command with a new output directory. Inspect all six results, then reproduce the unsigned payload from the source ZIP independently.
6. The owner-only command accepts one exact, fully staged prerelease draft or creates one with the six files. It checks the owner, main commit, tag object, peeled commit, CI, name, notes, file list and asset digests. It publishes a prerelease only, with `make_latest=false`. Stop on an inconsistent or partly uploaded draft and inspect it before resuming.
7. Recheck GitHub's public URLs from a separate client and confirm the [read-only verification workflow](../.github/workflows/release.yml) ran against the release tag. The script validates tag and commit, publication flags, public digests, anonymous downloads, signer and payload. Report any discrepancy and stop distribution.

```bash
# Local preparation after the tag and unsigned rebuild
python3 -I -B tools/alpha.py prepare out/input/DotLab-v0.2.0-alpha.1.apk out/review

# Authorized owner only. This changes a public repository.
python3 -I -B tools/alpha.py publish out/input/DotLab-v0.2.0-alpha.1.apk

# Read-only. Requires GitHub CLI access and curl.
python3 -I -B tools/alpha.py verify
```

The attachments are the signed APK, deterministic source ZIP, `ACCEPTANCE.txt`, `BUILD.json`, `LICENSE.txt` and `SHA256SUMS.txt`. GitHub also creates its own source archives. `BUILD.json` binds the package metadata to the commit and annotated tag object. The integrity manifest covers the other five files. The permanent workflows have read-only repository access.

If the authorized client cannot directly upload assets, an owner-approved one-time staging job may transfer pre-reviewed public files into an empty matching draft. Bind it to the exact repository, owner, draft, tag, commit and all six file digests. Grant contents-write only to that staging job. Never use it to sign, publish, overwrite assets or run code supplied by contributors. Remove the temporary staging branch after verifying the transfer. The independent publishing and download checks still apply.

## Branch policy

For a repository with authorized administration, require the verified **Commit attribution**, **Build and test** and **Private bridge and MCP** checks on `main`. Keep **Android framework** conditional. Pull request and merge group runs use the base commit's attribution checker and fetch full history. Protect workflow and checker edits through human review. A passing workflow alone does not prove server-side enforcement.

## 中文摘要

先核对个人仓库、旧标签、旧版本、历史署名和待提交文件。只提交清洁源码，安装包单独审核。新标签对应的四项 CI 全部成功后，核对六个附件、草稿、标签和提交，再按授权发布预发行。永久工作流只读。必要的单次附件传输只允许填入指定草稿，不能发布。发布后独立下载、核对摘要和证书并检查线上回读任务。

默认分支保护需要仓库管理能力，不能凭 CI 成功认定已经强制。真机目录授权、读写、防重复、应用跳转及实际连接仍需本人验收。正式发行需另行确认。

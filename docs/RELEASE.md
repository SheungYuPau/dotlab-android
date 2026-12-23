# Delivering the first alpha · 首次预发行

This procedure is scoped to the personal public repository `SheungYuPau/dotlab-android`, one annotated tag and one already audited APK. The delivery command runs locally under the authorized maintainer account. GitHub Actions has read-only repository access. The workflow never receives a signing key, a personal access token or an unreviewed binary for redistribution.

1. Check the clean first commit and every tracked file. Exclude build outputs, unrelated history, credentials, screenshots, personal notes, paths and device logs. Verify the owner, visibility, current branches and absence of conflicting tags or releases before pushing. Do not force-push or overwrite a release. The automatic first commit and annotated tag identify release automation. Neither asserts a human review or a cryptographic Git signature.
2. Run `bash tools/ci.sh --alpha`, `python3 -I tools/attribution.py` and the [framework suite](BUILD.md). Verify the original signed APK against the build. Create an annotated `v0.1.0-alpha.1` tag on that commit. Push only `main` and that tag to the approved empty repository.
3. [CI](../.github/workflows/ci.yml) checks push, pull request, merge group and manual runs. The attribution job checks all reachable commits without a shallow clone. PR and merge-group checks load the checker from the base commit. Builds use the hosted JDK 21 and Android tools, without signing. The alpha tag also checks the pinned unsigned digest and runs the 56 framework tests. Manual CI runs include framework tests.
4. Check the tag run for **Commit attribution**, **Build and test** and **Android framework**. Use a clean full checkout at the annotated tag and the separately verified original signed package. The example assumes the APK was placed in `out/input/` and the output directory is new.
5. Review the five prepared files. Publishing is an explicit maintainer operation. The script checks the account, public repository, default branch commit, tag object, peeled commit, successful CI and exact release inputs before creating a draft. It checks server-side asset digests, then publishes only a prerelease with `make_latest=false`. An existing public release or mismatched draft stops publication. Inspect any interrupted draft before retrying.
6. After publication, the script and a separate [read-only workflow](../.github/workflows/release.yml) recheck the tag and commit, release flags, notes, asset names and hashes. The verifier fetches the five public asset URLs without authentication, compares bytes and verifies the signed APK again. Confirm that the post-publication workflow itself is green. On a failed verification, stop distribution and investigate. Never silently replace an asset.

```bash
# Offline preparation
python3 -I -B tools/alpha.py prepare out/input/DotLab-v0.1.0-alpha.1.apk out/review

# Authorized owner only, creates a public prerelease
python3 -I -B tools/alpha.py publish out/input/DotLab-v0.1.0-alpha.1.apk

# Independent read-only recheck, requires GitHub CLI access and curl
python3 -I -B tools/alpha.py verify
```

The assets are the APK, `ACCEPTANCE.txt`, `BUILD.json`, `LICENSE.txt` and `SHA256SUMS.txt`. GitHub generates the source archives separately. No application signing key is part of this process.

## Branch policy

For repositories with the required administration permissions, protect `main` using the verified **Commit attribution** and **Build and test** checks. The framework job is conditional. Do not make that job a universal required status. Protect changes to the workflow and checker through responsible human review. A workflow committed to Git is not proof that repository protection has been enabled. Check actual settings before making that claim.

## 中文说明

本流程仅支持个人仓库的首次预发行。先审查干净历史和文件，完成本地重建、签名校验与框架测试，再推送主分支和带注释的标签。等标签对应的三项 CI 全部成功后，由获准的维护者在本机核对五个附件，再执行发布命令。脚本先检查草稿和资产摘要，只会发布预发行。发布后要再次下载，核对标签、提交、状态、附件、签名和线上工作流。

默认分支保护需要仓库管理权限。署名工作流存在与服务器强制拦截是两项独立条件。真机受限目录、读写复核和 Obsidian 同一笔记显示完成验收后，仍须由维护者另行决定是否发行正式版。本工具没有正式版发布入口。

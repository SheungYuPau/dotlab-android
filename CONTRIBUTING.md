# Contributing · 贡献规则

只接受由人审核、提交并负责的第三方贡献。不合并 Claude 自动提交或把 Claude 列为共同作者的提交。请保留真实署名，不冒用别人身份，不声称未经实际执行的审核。没有例行披露 AI 使用情况的要求。

A person must review, submit and take responsibility for each third-party contribution. Claude-generated automatic commits and commits crediting Claude as co-author are not accepted. Preserve truthful attribution and make only verifiable review claims. We do not require a routine declaration of AI use.

The maintainer may explicitly authorize automation to publish a first-party prerelease. Its Git identity describes automation and makes no claim of personal review. This workflow rule is separate from [MITNC-1.0 with project rider R1](LICENSE).

## Before proposing a change

1. Keep file writing independent of optional apps. Use only synthetic fixtures and disposable folders. Never add a general command or app-launch endpoint.
2. Run `bash tools/ci.sh` and `python3 -I tools/attribution.py` in a full clone. Describe what changed, what you tested and what remains untested. Changes to Android behavior also need the [framework checks](tests/framework/README.md). For transport changes run [the loopback suite](docs/BRIDGE.md) with the pinned dependencies.
3. Have a responsible person verify all commits, authors, co-authors, the final squash or merge message and any changes to CI itself. Keep private data, release binaries and signing material out of the repository.

The guard scans raw Git author, committer and co-author or co-committer lines across reachable history, including merge ancestors. A conservative name match may require manual review. Do not hide real authors to obtain a pass. The check cannot identify undisclosed tooling, attest to a human review or prevent a direct push by itself. Server-side enforcement requires repository protection configured separately.

提交前运行测试，说明变更和未测项。合并人还应核对署名、最终合并消息和工作流变更。规则检查只能识别可见元数据，可能误判同名者，不证明真人审核。默认分支是否强制执行取决于 GitHub 仓库设置。

维护者可单独授权本项目预发行的自动化提交与发布。自动化署名仅表明提交方式。第三方贡献仍由人审核、提交并负责。不得将测试签名当作正式发布身份。

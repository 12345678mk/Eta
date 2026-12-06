# Eta MK 构建流水线（门禁版）

上游：`Mangi-11/Eta`。本仓库 `12345678mk/Eta` 是改版载体，自动构建、签名、发布全在这里完成。
网关联（`allin-modules`）只作参考，零改动。

## 一、两个工作流

| 工作流 | 触发 | 干什么 |
|---|---|---|
| `upstream-gate.yml` | 每天 06:00（北京）/ 手动 | 拉上游最新 release → 分类 release notes → 纯修复自动派构建；含功能开裁决 issue + Server酱 |
| `mk-build.yml` | `upstream-gate` 派发 / issue 评论 `/approve` `/skip` / 手动 | 合入上游 tag → 可选排除功能组 → 自动递增版本 → 签名构建 → 发 Release → Server酱 |

上游原 `android-release.yml` 已改成只手动触发，避免和 mk-build 抢标签、重复建 Release。

## 二、裁决命令（在 `upstream-pending` issue 下评论，仅仓库所有者生效）

```
/approve                         # 全量合入并构建发布
/approve exclude=skill-engine,ui-settings   # 合入但排除这些功能组
/skip                            # 跳过该上游版本，记入 skipped_releases.txt
```

## 三、功能组（排除粒度）

| 组名 | 覆盖文件 |
|---|---|
| `skill-engine` | `agent/skill/**`、`AgentPromptBuilder`、`AgentSkillTools`、`AgentRuntimeRunExecutor` |
| `media` | `agent/media/**`、`agent/tool/chat/**`、`imagegen` |
| `citation` | `ui/markdown/**` |
| `ui-settings` | `ui/screens/**`、`ui/components/**`、`ui/layout/**`、`ui/navigation/**` |
| `memory` | `agent/memory/**` |
| `subagent` | `agent/subagent/**` |
| `terminal` | `agent/terminal/**`、`scripts/native`、`app/src/main/cpp/**` |
| `browser` | `agent/browser/**` |
| `mcp` | `agent/mcp/**` |
| `model-provider` | `data/provider/**`、`data/model/**`、`agent/model/**` |
| `update` | `data/update/**` |
| `service` | `service/**`、`agent/runtime/**`、`agent/scheduler/**` |
| `roleplay` | `agent/roleplay/**` |
| `security` | xposed/隐藏/隐私相关 |

排除实现：按 `last_built_release` 与当前 `HEAD` 的 diff 归类文件，被排除组整体 `git checkout <上次构建 tag> -- <文件>` 回滚，再构建。构建失败不发布，只开 `ci-failure` issue + 通知。

## 四、版本规则

- 合并上游后读 `app/build.gradle.kts` 的 `versionCode`/`versionName`
- `versionCode = 上游 versionCode + run_number`（保证高于上游，单调递增）
- `versionName = 上游 versionName-mk<run_number>`，例如 `4.0.0-mk12`
- Release tag = `v<versionName>`，发布到本仓库 releases（`--latest`）
- `AppUpdateChecker.LATEST_RELEASE_URL` 已指向 `12345678mk/Eta`，App 内检查更新读这里

## 五、仓库 Secrets（Settings → Secrets and variables → Actions）

| Secret | 用途 |
|---|---|
| `ETA_RELEASE_KEYSTORE_BASE64` | 签名的 keystore（`base64 -w0 your.jks`） |
| `ETA_RELEASE_STORE_PASSWORD` | keystore 口令 |
| `ETA_RELEASE_KEY_ALIAS` | 密钥别名 |
| `ETA_RELEASE_KEY_PASSWORD` | 密钥口令 |
| `SERVERCHAN` | Server酱 SendKey（`sctapi.ftqq.com/<key>.send`） |
| `AGENT_API_BASE` | LLM 端点（OpenAI 兼容，如 `https://api.openai.com/v1`），可选 |
| `AGENT_API_KEY` | LLM Key，可选 |
| `AGENT_MODEL` | 模型名，可选 |

缺 `AGENT_*` 只是失败时没有智能体分析，不影响构建。

## 六、状态文件

| 文件 | 含义 |
|---|---|
| `last_seen_release.txt` | 巡逻已见过的上游 tag（防重复提醒） |
| `last_built_release.txt` | 上次成功构建的上游 tag（排除时作回滚基线） |
| `last_built_version.txt` | 上次发布的版本名 |
| `skipped_releases.txt` | 被 `/skip` 的上游 tag，构建时跳过 |

## 七、本地自测

```bash
# 分类器
python3 scripts/classify_upstream.py notes notes.md --json /tmp/v.json --bug-md /tmp/b.md --feat-md /tmp/f.md
# 文件组映射
git diff --name-only v4.0.0 HEAD > /tmp/paths.txt
python3 scripts/classify_upstream.py map-paths /tmp/paths.txt
# YAML 语法
python3 -c "import yaml,sys;yaml.safe_load(open(sys.argv[1]))" .github/workflows/mk-build.yml
```

## 八、注意

- 与上游冲突时流水线直接失败（不自动选边），会开 issue 附日志分析；修好后再点重跑或重新 `/approve`。
- 第一次构建 `last_built_release.txt` 是 `none`，此时不执行排除，用于建立基线。
- 上游改 `android-release.yml` 或 `AppUpdateChecker` 那行时，合并可能冲突，按提示改即可。

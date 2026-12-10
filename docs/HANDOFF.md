# 交接文档（HANDOFF）

最后更新：2026-12-08，对应版本 `v4.0.0-mk42`。

## 一、这是什么

`12345678mk/Eta` 是 `Mangi-11/Eta` 的个人改版（fork，公开仓，单提交历史起步，后续正常增量）。
构建走 GitHub Actions：`upstream-gate`（上游巡逻）+ `mk-build`（门禁构建/发布）。

## 二、当前版本与产物

- 最新 Release：`v4.0.0-mk42`（versionName `4.0.0-mk42`，versionCode `2026112542`）
- 版本规则：`versionName = 上游版本-mk<序号>`；`versionCode = max(上游 VC + run_number, 上次已构建 VC + 1)`
- 状态文件（流水线自动维护，勿手改）：
  `last_built_release.txt`（**记的是上次构建的基线 commit sha**，供排除功能组做差异对比）、
  `last_built_version.txt`、`last_built_version_code.txt`、`mk_build_seq.txt`、`skipped_releases.txt`
  （`last_seen_release.txt` 已随自动巡逻改造删除）
- 签名 Secrets（仓库 Settings → Actions）：`ETA_RELEASE_KEYSTORE_BASE64`、
  `ETA_RELEASE_STORE_PASSWORD`、`ETA_RELEASE_KEY_ALIAS`、`ETA_RELEASE_KEY_PASSWORD`、`SERVERCHAN`

## 三、这个 fork 相比上游多了什么

### 技能与提示词
- 内置技能 35 个（`app/src/main/assets/builtin_skills/`），含 6 个从调教包移植：`eta-coding`、`eta-debug`、`eta-search`、`eta-download`、`eta-context`、`eta-android`
- 技能触发引擎 `agent/skill/SkillTriggerEngine.kt`：按 `triggers / anti-triggers / mode / priority` 打分，最多直灌 2 个技能、预算约 12k 字符
- 注入审计 `agent/skill/SkillAuditLog.kt`（`files/skill_audit.jsonl`，只记 id/命中词/长度，输入只留 120 字前缀）
- 提示词分片段覆盖 `agent/model/PromptOverrides.kt`（`files/prompts.custom/*.md`，按 mtime 缓存）

### 专家与团队
- 内置专家 19 个（`assets/builtin_experts/`），含 `analyst` / `builder` / `reviewer` 与团队 `dev-team`
- 专家模型：`ExpertModelResolver` —— 用户覆盖 > 档位（fast/standard/strong）> 继承团长；不可用直接报 `SUBAGENT_MODEL_UNAVAILABLE`
- 团队协议：团长必须先出分工表再派发；派发前调用 `write_file/edit_file/terminal` 会被拦（`TEAM_PLAN_REQUIRED`）
- 团队预算：`budgetTokens` / `maxMemberCalls`（写在 `dev-team.md`），超限拒绝后续派发
- `propose_expert`：团长提议新专家 → 设置页「待确认」→ 同意后写 `workspace/experts/`
- 会话级专家绑定：`SettingsDataStore.expertForConversation`，由 `CurrentConversation.id` 提供当前会话

### 任务与交互
- 任务时间线 `agent/overlay/panel/AgentTimelineStore.kt`：面板页 + 应用内悬浮（`FloatingTaskPanel`）+ 系统级悬浮（`AgentTimelineWindow`，TYPE_APPLICATION_OVERLAY）
- 首页迷你时间线 `HomeTimelineBar`、团队成员条 `TeamRosterStrip`
- `update_task_list` 工具 + `AgentTaskListStore`（内存），底部显示 `3/7 项 · 当前任务`
- 选项交互 `UserChoiceBridge` + `AgentInteractionToolCatalog`：ask_user、记忆上次选择、超时策略（模型自决/默认选项/继续等）
- 记忆：相关度注入（`AgentMemoryContextBuilder.selectRelevant`）+ 草稿（信号词/卡住 95s 自愈）+ 草稿确认页

### 网络与搜索
- 搜索后端：`BING`（默认，免 key，`BingWebSearch`）/ SearXNG / Brave / Serper / Tavily / DeepSeek / DDG，回退链按已配置自动降级
- 全局代理 `DynamicProxySelector`（HTTP/SOCKS5，运行时读取设置）

### 构建与发布
- `.github/workflows/upstream-gate.yml`（工作流显示名 `upstream-notify`）：每日 06:00（北京）只查上游
  Mangi-11/Eta 的 release，**只开 issue 通报差异，绝不自动合并、不自动触发构建、不写本仓库任何文件**；
  同一 tag 只通报一次
- `.github/workflows/mk-build.yml`：手动 `workflow_dispatch`。默认 `upstream_ref=main` = **只按本仓库 main 构建**；
  显式填上游 tag（如 `v4.0.0`）才先合入该 tag 再构建（合并冲突则停，不发坏包）。
  build job 顺序：合并（可选）→ 排除功能组 → 版本号递增 → **单元测试门（红灯不发版）** → 签名构建 →
  apksigner 校验 → 产物 stage；publish job：下载产物 → 发布 → 退避重试 → 状态回写 → Server酱
- Gradle 缓存 + `--build-cache --parallel`；Release 说明由 `git log prev..HEAD` 自动生成

## 四、已知未完成项

| 项 | 状态 |
|---|---|
| 团队弹性预算池 / 超限软停询问 | 未做（当前硬停） |
| 预算档位 UI（轻/标/重） | 未做（改 `dev-team.md` 字段） |
| 费用闸（单价、费用上限、面板金额） | 未做 |
| 消息引用（长按）、消息时间戳 | 未做 |
| 团队双栏布局 / 自动新建团队会话 | 未做（仅有成员状态条） |
| 专家团成员多级派发 / 放开并发 | 明确不做 |
| 本地构建链（JDK25+SDK37.2+NDK） | 未做（带宽不足，继续用 CI） |

## 五、另一个仓库（不在 GitHub）

`fjproxy`（破甲/输出策略网关，本地 `~/workspace/fjproxy`，v2.1.0）：
- 只在本机构建：`sh build.sh` → `pm install -r fjproxy.apk`
- 功能：system 注入/覆盖、assistant 预填充、拒绝检测自动重试
- 已从 GitHub 删除，不要再上传

## 六、接手时先做这几件事

1. 读 `CLAUDE.md`（项目规则）与本文件
2. 拉最新：`git -C ~/workspace/eta pull`
3. 确认线上版本：`gh api repos/12345678mk/Eta/releases/latest`（或 curl）
4. 确认手机装的是哪一版：`dumpsys package io.github.mangi.eta | grep versionName`（需 root）
5. 改完代码：push → `mk-build` dispatch → 等 5–7 分钟 → 下载 APK 校验 → 安装验证

## 七、坑（踩过的）

- 新工具三件套缺一不可：schema（catalog）、`AgentToolRequirements` 登记、`LocalTools` 执行分支；缺登记会在运行期抛 `Missing tool requirements`
- Kotlin 块注释支持嵌套，注释里写 `a/*.md` 会吞掉后续代码
- miuix `Text` 不接受 `TextStyle`，要用 `fontSize` / `color`
- 图标库里没有的 `Icons.Rounded.X` 会编译失败，先查现有用法
- GitHub 直连不稳时：`git push https://<用户>:<PAT>@github.com/...` 比 `x-access-token` 形式更容易成功；可加 `-c http.version=HTTP/1.1`
- 发布状态文件写错会导致版本号回退，改动 `mk-build.yml` 后务必核对 `mk_build_seq.txt` 与 `last_built_version_code.txt`
- 流水线会往 main 推状态回写 commit，本地 push 撞车时先 `git fetch && git rebase origin/main` 再推
- 团队模式：成员模型覆盖若不继承团长的工具开关，成员会拿到「只有搜索和记忆」的空工具箱
  （`ExpertModelResolver.configFor` → `AgentRuntimeCatalog.build` 把所有文件/终端工具挂在 `terminalTools` 总闸下）
- 团队模式：团长派发时自填 `tools` 会把成员收窄成小工具集，现已由专家定义强制覆盖
- 未修：DeepSeek 系某些端点把工具调用吐成 `<｜｜DSML｜｜invoke name="...">` 纯文本，解析层没有兜底，
  成员会「看似在调工具」但 `tool_calls=0`

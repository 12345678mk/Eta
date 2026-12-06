# 与上游的差异清单

基线：`Mangi-11/Eta`（本仓库为 fork，不含上游的 release 历史）。

## 新增文件

| 路径 | 作用 |
|---|---|
| `agent/skill/SkillTriggerEngine.kt` | 技能触发引擎：triggers / anti-triggers / mode / priority，按输入挑选技能直灌正文 |
| `agent/skill/SkillAuditLog.kt` | 技能注入审计（`files/skill_audit.jsonl`，脱敏，只留 120 字输入前缀） |
| `agent/model/PromptOverrides.kt` | 提示词分片段覆盖（`files/prompts.custom/*.md`，按 mtime 缓存） |
| `agent/model/DynamicProxySelector.kt` | 运行时读取代理设置的选择器 |
| `agent/overlay/panel/AgentTimelineStore.kt` | 任务时间线状态（供任务面板） |
| `agent/tool/UserChoiceBridge.kt` | `ask_user` 待决桥 |
| `ui/screens/settings/{SkillAudit,PromptOverrides,NetworkProxy,TaskTimeline,UserChoice}Screen.kt` | 对应设置页 |
| `assets/builtin_skills/*` | 26 个内置技能（24 个新增，统一压缩到 300–800 token） |
| `.github/workflows/{upstream-gate,mk-build}.yml` | 上游巡逻与门禁构建 |

## 修改的上游文件（均为小改动）

| 文件 | 改动 |
|---|---|
| `agent/skill/SkillModels.kt` | `SkillContext` 增加注入/提及字段 |
| `agent/runtime/AgentRuntimeRunExecutor.kt` | 运行开始时计算触发结果、写入审计、预热设置缓存 |
| `agent/model/AgentPromptBuilder.kt` | 技能系统消息改为三段式（强制 / 参考 / 索引） |
| `agent/web/AgentWebTools.kt` | 搜索回退链 + SearXNG |
| `agent/web/ConfigurableWebBackends.kt` | SearXNG 适配器 |
| `agent/tool/AgentLocalTools.kt` + `AgentToolRequirements.kt` | 新增 `ask_user` 工具与能力登记 |
| `agent/model/provider/AgentHttpClient.kt` | 挂载动态代理选择器 |
| `data/datastore/SettingsDataStore.kt` | 新增代理 / 选项交互 / 提示词相关设置项 |
| `data/update/AppUpdateChecker.kt` | 更新检查指向本仓库 |
| `ui/app/*`、`ui/navigation/AppRoute.kt`、`ui/screens/settings/SettingsScreen.kt` | 新页面路由与入口 |

## 不做的事

- 不修改上游的签名与发布流程
- 不在仓库内保存任何密钥（签名只走 Actions Secrets）

## 构建与状态文件

- `last_built_release.txt` / `last_built_version.txt` / `last_built_version_code.txt` / `mk_build_seq.txt`：流水线状态，自动维护
- 手动构建：Actions → `mk-build` → Run workflow，`upstream_ref` 填 `main` 或某个 tag

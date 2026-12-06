# Eta（个人改版）

基于 [Mangi-11/Eta](https://github.com/Mangi-11/Eta) 的个人自用改版，只服务于机主本人设备。
上游版权与项目说明见上方链接与原 `LICENSE`。

> 这是一个私有用途的 fork，不是发行版，不对外提供支持。

## 这个版本和上游有什么不同

| 模块 | 改动 |
|---|---|
| 技能体系 | 内置技能精简为 26 个（含 24 个自制技能），新增触发引擎：按对话内容自动把相关技能正文注入提示词 |
| 技能审计 | 每次运行记录注入了哪些技能、命中的触发词、正文长度与被跳过原因，可在设置里查看 |
| 提示词覆盖 | `files/prompts.custom/*.md` 按文件名排序拼接进系统提示，改完下一轮生效 |
| 任务面板 | 实时步骤时间线（轮次 / 工具 / 子代理 / 重试 / 上下文压缩），带停滞提示、字号缩放、筛选与停止任务 |
| 选项交互 | 模型可通过 `ask_user` 工具向用户弹选项；独立选择页，支持全局开关与"仅本次任务"开关 |
| 网页工具 | 新增 SearXNG 搜索后端与回退链（当前后端 → SearXNG → DeepSeek → 内置） |
| 网络 | 全局 HTTP / SOCKS5 代理，作用于模型、搜索与下载，修改即时生效 |
| 更新通道 | 更新检查指向本仓库 Release |

其余（Agent 运行时、工具集、无障碍、终端、角色扮演等）保持上游实现。

更细的改动与运维说明见 [`docs/FORK.md`](docs/FORK.md) 与 [`docs/MK-PIPELINE.md`](docs/MK-PIPELINE.md)。

## 构建与发版

- 自动构建：GitHub Actions（`mk-build`）在 push 或手动触发时编译签名 Release APK
- 上游同步：`upstream-gate` 每天检查上游 release，纯修复自动构建，含功能时开 issue 等待裁决
- 产物：GitHub Release（本仓库），`versionName` 形如 `4.0.0-mkN`

本地开发与上游一致：`./gradlew :app:assembleRelease`，签名通过环境变量
`ETA_RELEASE_STORE_FILE / ETA_RELEASE_STORE_PASSWORD / ETA_RELEASE_KEY_ALIAS / ETA_RELEASE_KEY_PASSWORD` 注入。

## 安装

Release 页下载 APK 直接安装；与官方版签名不同，切换时需要卸载官方版。

## 免责声明

本项目为机主本人设备上的个人实验性修改，仅供学习与研究使用。所有附加功能默认关闭，
由使用者自行开启并对使用行为与后果负责；本项目与上游项目及其作者无关，不提供任何担保。
详细条款见 [DISCLAIMER.md](DISCLAIMER.md)。

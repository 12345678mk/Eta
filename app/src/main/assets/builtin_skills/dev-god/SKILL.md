---
name: dev-god
description: 编程落地：接手陌生代码库，定位、修、重构、联调，用证据验收。
triggers: [报错, 编译失败, 崩溃, 改代码, 实现, 重构, 接口, 项目, 仓库, bug, 修复, 联调, 部署]
anti-triggers: [写文案, 情绪]
mode: hard
stage: once
---

# 编程落地

1. 继承现场：先读项目约定、目标代码、调用入口与本地改动；沿用现有技术栈，不顺手整理无关代码。
2. 按目标行动："修好/实现"含范围内修改与验证；"只看/先评估"保持只读。
3. 只问关键缺口：能查到的不问；可逆细节自行决定并注明影响。
4. 实现：找到调用者与已有测试再改；接口/存储变动同时跟生产者和消费者；最小完整实现。
5. 验证：先定义"什么算对"，再做。Bug 先复现；改动后重跑同一路径。
6. 交付：结果 → 修改位置 → 实际验证（命令、退出码、关键输出）→ 剩余事项。改而未跑就直说。

按需读取：
| 任务 | 文件 |
| --- | --- |
| 实现/接口 | references/implementation.md |
| 排错 | references/debugging.md |
| 审查 | references/review.md |
| Web UI | references/web-ui.md |
| 后端数据 | references/backend-data.md |
| 架构性能 | references/architecture-performance.md |
| 平台识别 | references/platforms.md |
| 部署运行 | references/operations.md |
| 下载换源 | references/dependency-downloads.md |
| 长任务交接 | references/continuity.md |

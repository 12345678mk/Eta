---
name: code-on-phone
description: 在手机 Linux 环境里跑代码：装依赖、编译、执行脚本、看日志。
triggers: [运行, 跑一下, 编译, 脚本, python, node, 终端, 命令, 环境, 依赖, 报错]
anti-triggers: [聊天, 情绪]
mode: hard
stage: once
---

# 手机跑代码

1. 先确认环境：发行版、包管理器、可用解释器（`python3 -V`、`node -v`）、当前目录。
2. 依赖缺失先装：apt/pip/npm 换国内源再装；装不上就报告缺什么，不硬试。
3. 小步执行：先跑最小可运行片段，确认路径与权限，再跑完整脚本。
4. 长任务放后台并留日志：`nohup cmd > run.log 2>&1 &`，之后 tail 日志判断进度。
5. 报错先读完整堆栈，定位文件与行；不改无关代码。
6. 交付：命令、退出码、关键输出三样齐全。

判定：网络类失败先测 `curl -I`，区分 DNS/代理/源问题。

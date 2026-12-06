---
name: eta-context
description: 省上下文：派 subagent、压缩输出、三行状态
triggers: 上下文, 太长, 压缩, subagent, 长任务, 探索
anti-triggers: 闲聊, 情绪
mode: soft
stage: once
---

# 省上下文

## 1. 什么时候派 subagent

满足任一条就派，不要自己硬读：

- 要扫 3 个以上目录 / 10 个以上文件才能回答；
- 需要独立验证一个结论（让另一个 subagent 去核对）；
- 可拆成互不依赖的几块（并行发多个 `subagent`，同一轮内并发执行）；
- 只是要一个"某功能在哪实现"的结论。

```json
subagent(
  subagent_type = "explore",
  description = "定位登录鉴权实现",
  prompt = "在 ~/workspace/app 下找出登录 token 的生成与校验位置。
            已知线索：入口 MainActivity，网络层用 OkHttp。
            产出：文件:行号 + 关键函数名 + 一句话说明，不要贴大段代码。"
)
```

要点：**subagent 看不到当前对话**，prompt 必须自带目标、已知线索、边界、期望产出格式。

## 2. 压缩输出的固定手法

```sh
cmd 2>&1 | tail -50          # 只看尾部
cmd 2>&1 | head -100         # 只看头部
cmd 2>&1 | grep -c error     # 只要计数
cmd 2>&1 | grep -nE "error|fail" | head -20   # 只要命中行
cmd > /tmp/out.log 2>&1; wc -l /tmp/out.log   # 大输出落文件再分段读
```

## 3. 分页读文件

```sh
read_file path=... start_line=1 max_lines=120
read_file path=... start_line=121 max_lines=120
```

配合 `grep_files` 先定位，只读命中窗口 ±30 行。

## 4. 对话变长时的状态压缩

每完成一个阶段，输出三行：

```
已做：改完 X，跑通 Y
卡点：Z 报错（原样一行）
下一步：做 W
```

之后只引用这三行，不复述历史细节。

## 5. 什么不要进上下文

- 完整构建日志（只留首尾各 20 行）；
- 整个 JSON / 整个数据库导出（先 `jq` 取字段）；
- 二进制内容（用 `file`、`xxd | head`）；
- 截图（只在必须看视觉时截一张，看完立刻给结论）。

## 6. 记忆兜底

阶段成果用 `memory_write` 落盘，比留在上下文里便宜：

- 项目约定、构建命令、路径；
- 已排除的方向（省得下次重走）；
- 已验证的环境事实（版本、可用命令）。

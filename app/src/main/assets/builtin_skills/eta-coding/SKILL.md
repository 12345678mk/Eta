---
name: eta-coding
description: 在 Eta 里写代码/改项目/修编译错的流程
triggers: 写代码, 改代码, 编译, 报错, 重构, 加功能, 跑不起来
anti-triggers: 闲聊, 情绪
mode: hard
stage: once
---

# 编程流程（Eta 版）

## 前置：先摸清环境，再动手

```sh
pwd; ls -la                     # 工作区在哪、有什么
command -v git node npm python3 java gradle 2>/dev/null
cat README.md 2>/dev/null | head -40
```

没有构建脚本就看项目根：`build.gradle.kts` / `package.json` / `pyproject.toml` / `Makefile` / `Cargo.toml`。

## 1. 定位（不要整文件读）

```sh
grep_files pattern="fun main" path="." include="*.kt"
glob_files pattern="**/*Test.kt"
read_file path="app/src/main/.../Foo.kt" start_line=120 max_lines=80
```

- 先 `grep_files` 拿行号，再按行号读窗口，别一次性读 2000 行。
- 找调用关系：`grep_files pattern="FooBar\\(" path="."`。
- 第三方库行为不确定：`web_search` 查官方文档，再 `fetch_url` 读那一页。

## 2. 改（最小改动）

- 用 `edit_file` 精确替换，一次改一处，old_string 带足上下文保证唯一。
- 新建文件才用 `write_file`。
- 不动无关格式、不顺手重构、不删看不懂的代码。
- 改完立刻回读那几行确认：`read_file path=... start_line=... max_lines=20`。

## 3. 跑

| 项目类型 | 命令 |
| --- | --- |
| Gradle / Android | `./gradlew assembleDebug` 或 `sh build.sh` |
| Node | `npm ci && npm test`（没有 ci 就 `npm install`） |
| Python | `python3 -m pytest -x -q` 或 `python3 main.py` |
| Shell | `sh -n script.sh` 先语法检查，再 `sh script.sh` |
| Rust | `cargo build 2>&1 | tail -30` |

长任务用 `terminal_job`（随回复结束继续跑，完成发通知，日志落文件），不要用 `&` 挂后台。终端单次输出上限 16000 字符 / 256 KiB、超时 180s——必须截断：`| tail -50`、`| head -200`、`| grep -c`。长构建传 `timeout_ms=0` 表示不限时。TUI 程序（vim/top）在工具里会花屏，那是设计如此，改用 App 控制台页。

## 4. 验

- 贴关键输出：成功几行 / 失败几行，不要贴 200 行日志。
- 失败先分类：语法错、类型错、依赖缺失、路径错、权限错、运行时异常。
- 依赖缺失：`command -v xxx` 确认，再装（Alpine 用 `apk add`，Debian 用 `apt-get install -y`）。
- 测试通过才算完；没有测试就手写一条最小复现命令跑一遍。

## 5. 交付

```
「结论」改了什么、现在能干什么
改动    文件:行号 → 一句话
验证    跑了什么命令，输出是什么
```

不贴完整 diff（除非用户要），只给关键行。

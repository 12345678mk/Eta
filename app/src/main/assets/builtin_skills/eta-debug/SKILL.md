---
name: eta-debug
description: 排错流程：闪退、编译报错、logcat、权限与 SELinux
triggers: 闪退, 崩溃, 报错, logcat, 排错, 跑不通, 异常
anti-triggers: 闲聊, 情绪
mode: hard
stage: once
---

# 排错流程

## 0. 先拿到「可复现的最小事实」

三样东西缺一不可：

1. **现象**：报什么错，原样贴（不要转述）。
2. **复现**：哪条命令 / 哪一步操作必现。
3. **环境**：`getprop ro.build.version.release`、机型、root 与否、Eta 版本。

## 1. 分类，别乱猜

| 现象 | 先查 |
| --- | --- |
| App 闪退 | `logcat -d -b crash | tail -80`，找 `FATAL EXCEPTION` 后的第一行 `Caused by` |
| 编译失败 | 完整报错的第一段 `error:`，不是最后的 `BUILD FAILED` |
| 脚本失败 | `sh -x script.sh` 看执行到哪一行 |
| 权限问题 | `ls -lZ`、`id`、`dumpsys package <pkg> | grep -A3 permission` |
| 网络问题 | `curl -v -m 10 <url> 2>&1 | tail -20` |
| 文件找不到 | `ls -la`、`stat`、`readlink -f`（注意 PRoot 路径与真实路径不同） |

## 2. logcat 的正确用法

```sh
logcat -d -b crash | tail -100                    # 崩溃缓冲
logcat -d -t 500 | grep -iE "fatal|exception|anr" # 最近 500 行里的异常
logcat -d -s ActivityManager:E AndroidRuntime:E   # 只看关键 tag
logcat -c                                          # 清空后复现一次，最干净
```

## 3. 崩溃栈怎么读

- 从下往上找第一个**自己代码**的帧（包名匹配），那才是嫌疑人。
- `Caused by` 链最内层是根因，外层只是包装。
- `NullPointerException` 看那一行哪个变量可能为 null；`ClassNotFoundException` 看混淆/依赖。

## 4. 二分定位

- 注释一半代码 / 回退一半改动，跑一次，缩小范围。
- git 可用时：`git log --oneline -10`、`git bisect`。
- 配置类问题：把配置恢复默认跑一次，逐项加回来。

## 5. 修完必须验证

```sh
# 原来失败的命令再跑一遍
<原命令>
# 顺手确认没引入新问题
<构建/测试命令>
```

## 6. 写进记忆

踩坑用 `memory_write` 记：**现象 → 根因 → 修法 → 验证命令**。下次同类问题直接命中。

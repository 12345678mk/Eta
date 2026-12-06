---
name: eta-android
description: 真机操作：包名、启停、设置、dumpsys、logcat、root
triggers: root, 包名, dumpsys, logcat, 系统设置, 启停, 分区
anti-triggers: 闲聊, 情绪
mode: hard
stage: once
---

# 真机操作

## 0. 先确认权限层级

```sh
id                                  # uid=0 才是 root
su -c id                            # 有 root 时确认 su 可用
getprop ro.build.version.release    # Android 版本
getprop ro.product.model            # 机型
```

- 普通命令走 `terminal`，不要提权。
- 需要读写 `/data/data`、`/system`、别的应用私有目录，才走 root shell。

## 1. 包与应用

```sh
pm list packages | grep -i 关键字
pm path <包名>                       # APK 路径
dumpsys package <包名> | grep -E "versionName|firstInstallTime|userId"
am force-stop <包名>
am start -n <包名>/<Activity>
cmd package resolve-activity --brief <包名>
```

## 2. 系统状态

```sh
dumpsys battery | head -20
dumpsys meminfo <包名> | head -30
dumpsys window | grep -E "mCurrentFocus|mFocusedApp"
dumpsys activity activities | grep -E "mResumedActivity" | head -5
settings get system screen_brightness
settings list global | grep -i 关键字
```

## 3. 改设置（写操作，先说明影响）

```sh
settings put system screen_off_timeout 600000
settings put global airplane_mode_on 0
```

改完立刻回读确认：`settings get ...`。

## 4. 日志

```sh
logcat -c && logcat -d -t 300 | tail -60      # 清空后复现，抓最近 300 行
logcat -d -b crash | tail -80                  # 崩溃
logcat -d -s <TAG>:V | tail -50                # 单 tag
```

## 5. 文件与权限

```sh
ls -lZ /data/data/<包名>/files        # 带 SELinux 上下文
stat -c '%U:%G %a %n' 路径
chown -R <uid>:<gid> 路径
restorecon -R 路径                     # 修 SELinux 上下文（很多"文件在但读不到"是这个问题）
```

## 6. 风险动作清单（执行前一句话说明影响面）

- `pm uninstall` / `pm disable`：应用消失或停用；
- `settings put`：系统行为改变；
- `chmod -R` / `chown -R`：可能让应用读写不了自己的数据；
- 动 `/system`、`/vendor`：可能开不了机（先 `mount -o rw,remount` 并备份原文件）。

## 7. 输出

```
「结论」做了什么，现在的状态
命令    实际执行的命令
验证    回读命令与输出（settings get / dumpsys / ls -lZ）
```

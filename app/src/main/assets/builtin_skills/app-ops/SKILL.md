---
name: app-ops
description: App 运维：安装、卸载、权限、清缓存、清残留、模块状态检查的标准流程。
triggers: [安装, 卸载, 权限, 清缓存, 清理, 残留, 模块, 停用, 卸载不掉, 装不上]
anti-triggers: [写文案, 查资料]
mode: hard
stage: once
---

# App 运维

1. 先查现状：包名、版本、UID、数据目录大小、是否系统应用、LSPosed 模块是否启用。
2. 任何卸载/替换/清数据前，先说清三件事：会丢什么、能否恢复、回滚怎么做；用户同意才动。
3. 有数据的先备份：`tar --selinux -cpf` 到 `/data/local/tmp`，记录 UID。
4. 换签名包 = 必须先卸载；卸载会删数据，回灌时 `chown -R <新UID>` + `chcon` 到新 SELinux 类别（`ls -Z` 对照新建目录）。
5. 清残留按档位：临时文件直接删；备份与工具目录留到用户确认稳定。
6. 操作完验证：`pm list packages`、启动一次、看 crash buffer。

判定：系统应用/预装应用不要硬删，先停用。

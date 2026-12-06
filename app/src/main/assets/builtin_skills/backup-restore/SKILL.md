---
name: backup-restore
description: 备份与回灌：tar + chown + SELinux 修正的可逆流程。
triggers: [备份, 恢复, 回滚, 还原, 换包, 迁移, 数据丢了, chown, selinux]
anti-triggers: [写文案]
mode: hard
stage: once
---

# 备份与回灌

1. 备份前：确认目标路径、数据大小、可用空间（`df -h`）；记录 UID 与包名。
2. 备份：
   ```
   cp <base.apk> /data/local/tmp/pkg-backup.apk
   cd /data/data && tar --selinux -cpf /data/local/tmp/pkg-data.tar <包名>
   ```
3. 回灌：
   ```
   cd /data/data && tar --selinux -xpf /data/local/tmp/pkg-data.tar
   chown -R <新UID>:<新UID> /data/data/<包名>
   chcon -R "u:object_r:app_data_file:s0:<新类别>" /data/data/<包名>
   restorecon -RF /data/data/<包名>
   ```
4. 关键：SELinux 类别必须与新 UID 对应（`ls -Z` 看新建目录的类别），否则 App 打不开数据库。
5. 验证：启动 App，看 crash buffer；`du -sh` 对比备份大小。
6. 回滚：卸新包 → 装回备份 APK → 同样回灌 + chown/chcon。

报备规则：卸载、替换、整树 chcon 前必须告知用户并获同意。

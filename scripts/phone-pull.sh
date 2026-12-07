#!/bin/sh
# 富江构建机 · 手机端远程触发构建 + 拉取 APK
# 前置：旧电脑跑完 builder-deploy.ps1（SSH 已开）。
# 用法：sh phone-pull.sh <电脑局域网IP>   例：sh phone-pull.sh 192.168.1.23
# 之后每次想远程出包：sh phone-pull.sh（IP 会记住）
set -e

IP_FILE="$HOME/.fj_builder_ip"
if [ -n "$1" ]; then
  echo "$1" > "$IP_FILE"
fi
[ -f "$IP_FILE" ] || { echo "第一次用，请带 IP：sh phone-pull.sh 192.168.x.x"; exit 1; }
IP=$(cat "$IP_FILE")
USER="${BUILDER_USER:-$(whoami)}"
# Windows 用户名一般是你电脑的登录名，不对就改这里：
USER="${USER:-builder}"

echo "[0/3] 手机改过的代码先 push（几 MB，秒传；GitHub 只是中转）..."
git -C "$HOME/workspace/eta" push origin main 2>/dev/null || echo "（无新提交，跳过 push）"

echo "[1/3] 远程触发构建（增量 3-6 分钟，首次 15-30 分钟）..."
ssh "$USER@$IP" "powershell -ExecutionPolicy Bypass -File C:\\Users\\Public\\build-eta-remote.bat"

echo "[2/3] 拉取 APK..."
mkdir -p /tmp/eta-apk
scp "$USER@$IP:C:/Users/Public/eta-apk/*.apk" /tmp/eta-apk/

echo "[3/3] 安装到本机..."
LATEST=$(ls -t /tmp/eta-apk/*.apk | head -1)
su -c "pm install -r $LATEST" || echo "自动安装失败，APK 在 /tmp/eta-apk/ 手动装"
echo "完成 → $LATEST"

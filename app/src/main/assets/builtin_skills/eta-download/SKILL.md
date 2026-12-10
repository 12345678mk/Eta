---
name: eta-download
description: 下载：多镜像竞速、aria2、断点续传、校验
triggers: 下载, 安装包, 模型, 镜像, 断点续传, aria2, 慢
anti-triggers: 闲聊, 情绪
mode: hard
stage: once
---

# 下载（抗波动版）

## 0.1 优先用 `download` 工具（系统内置源库）

系统现在内置了**下载源库**（GitHub 加速镜像 + 国内外包管理镜像 + 常用工具直链），
并提供 `download` 工具：自动做域名白名单校验、镜像竞速、sha256 校验与体积上限。

**能用 `download` 就用 `download`**，不要自己拼镜像列表：

```json
{ "url": "https://github.com/owner/repo/releases/download/v1.0/file.zip", "dest": "file.zip" }
```

- 只允许下载源库白名单内的域名；其他站点请让用户在「设置 → 下载源」加成自定义源；
- 镜像竞速与冷却由系统处理，失败会自动换源；
- 需要落盘路径、后台断点续传、超大文件多连接时，再用下面的 shell 方案。

## 0. 优先级：能不下就不下

1. 本机已有？`command -v xxx`、`ls ~/workspace/downloads`、`find / -name "xxx*" 2>/dev/null | head`。
2. 缓存里有？包管理器缓存、`~/.gradle/caches`、`~/.npm/_cacache`。
3. 都没有，才走网络；走网络先选**国内镜像**，再选**加速代理**，最后才直连。

境外源（GitHub / raw.githubusercontent / release）默认不可直连，直接按下面第 2 节走镜像。

## 1. 落点

Linux 侧（PRoot）统一落 `/workspace`（宿主对应 `filesDir/terminal-user/workspace`）：

```sh
mkdir -p /workspace/downloads && cd /workspace/downloads
```

开了「所有文件访问」权限时可以直接写 `/storage/emulated/0/Download/`（PRoot 已 bind `/sdcard`）。给用户用就从这里出；没有权限就走 `/workspace` 再用工作区页导出。

大文件/慢源一律用 `terminal_job`（后台跑、完成发通知、断点续传可重跑），别在对话里阻塞等。

## 2. GitHub 多镜像（按顺序试，谁快用谁）

```sh
FILE="https://github.com/<owner>/<repo>/releases/download/<tag>/<file>"
NAME="<file>"

for M in \
  "https://ghproxy.net/$FILE" \
  "https://gh-proxy.com/$FILE" \
  "https://ghfast.top/$FILE" \
  "https://hub.gitmirror.com/$FILE" \
  "$FILE"
do
  echo "== $M"
  curl -L -sS --connect-timeout 6 --max-time 20 -r 0-1048575 -o /tmp/probe "$M" \
    && { echo "OK $M"; BEST="$M"; break; } || echo "FAIL $M"
done

[ -n "${BEST:-}" ] || { echo "全部镜像失败，见第 5 节兜底"; exit 1; }
curl -L --retry 5 --retry-all-errors --retry-delay 1 -C - -o "$NAME" "$BEST"
```

**测速选最快**（有多个都通时）：

```sh
for M in "$M1" "$M2" "$M3"; do
  t=$( { /usr/bin/time -f %e curl -L -s -o /dev/null --max-time 10 -r 0-2097152 "$M"; } 2>&1 | tail -1 )
  echo "$t $M"
done | sort -n | head -1 | cut -d' ' -f2-
```

**单文件（raw / jsDelivr 路线，适合小文件）**：

```sh
# 仓库文件走 jsDelivr（国内相对稳）
curl -L -o out.txt "https://cdn.jsdelivr.net/gh/<owner>/<repo>@<branch>/<path>"
# 备用 CDN
curl -L -o out.txt "https://fastly.jsdelivr.net/gh/<owner>/<repo>@<branch>/<path>"
curl -L -o out.txt "https://gcore.jsdelivr.net/gh/<owner>/<repo>@<branch>/<path>"
```

**git clone 走镜像**：

```sh
git clone --depth 1 https://gitclone.com/github.com/<owner>/<repo>.git
# 或
git clone --depth 1 https://ghproxy.net/https://github.com/<owner>/<repo>.git
```

## 3. 多连接提速（大文件必用）

```sh
# aria2：16 连接、16 分片、1M 分片大小（环境没预装，先 apk add）
apk add aria2
aria2c -x16 -s16 -k1M --file-allocation=none --retry-wait=2 -m 10 -o "$NAME" "$BEST"
```

镜像源：apk 已配阿里云（不用动）；pip/npm 镜像自己加（见第 5 节）。

纯 curl 分段并发（无 aria2 时）：

```sh
SIZE=$(curl -sIL "$BEST" | awk 'tolower($0)~/content-length/{v=$2}END{print v+0}')
[ "$SIZE" -gt 0 ] || { curl -L -C - -o "$NAME" "$BEST"; exit; }
N=8; CH=$(( (SIZE + N - 1) / N ))
for i in $(seq 0 $((N-1))); do
  S=$(( i * CH )); E=$(( S + CH - 1 )); [ "$E" -ge "$SIZE" ] && E=$((SIZE-1))
  curl -L -sS --retry 5 -r "$S-$E" -o "$NAME.part$i" "$BEST" &
done
wait && cat "$NAME".part* > "$NAME" && rm -f "$NAME".part*
```

## 4. 参数基线（防波动）

```sh
curl -L --retry 5 --retry-all-errors --retry-delay 1 \
     --connect-timeout 6 --max-time 1800 \
     --speed-limit 10240 --speed-time 30 \
     -C - -o "$NAME" "$URL"
```

- `--speed-limit 10240 --speed-time 30`：30 秒低于 10KB/s 就断开重试，专治"卡住不动"。
- `--retry-all-errors`：连接被重置也重试（默认只重试部分错误）。
- `-C -`：断点续传，中断后原命令再跑一次就接上。

## 5. 全挂时的兜底顺序

1. 换协议：`http://` ↔ `https://`，`codeload.github.com` 直连 zip。
2. 换来源：`web_search` 搜 `<文件名> 镜像` / `<包名> 国内源`，用搜索结果里的备用地址。
3. 换包管理器镜像：

```sh
# npm
npm config set registry https://registry.npmmirror.com
# pip
pip config set global.index-url https://pypi.tuna.tsinghua.edu.cn/simple
# Alpine
sed -i 's#dl-cdn.alpinelinux.org#mirrors.tuna.tsinghua.edu.cn#g' /etc/apk/repositories
# Gradle 发行包
# https://mirrors.cloud.tencent.com/gradle/gradle-8.x-bin.zip
```

4. 还不行就**别硬下**：告诉用户哪个源挂了、已试过哪些、需要什么条件（代理/换网），把命令留在那里等他换网重跑。

## 6. 校验（必做）

```sh
ls -lh "$NAME"
file "$NAME"                 # 别把 HTML 错误页当 zip
sha256sum "$NAME"            # 有官方值时比对
unzip -l "$NAME" | head      # 压缩包先看条目，防路径穿越
```

## 7. 输出

```
「结论」下了什么、多大、用的哪个源、耗时
命令    实际执行的命令
验证    ls -lh / file / sha256sum 输出
兜底    试过哪些源失败
```

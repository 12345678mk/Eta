#!/bin/sh
# 后台看门狗：轮询一次 GitHub Actions run，到点自动收手，绝不无限挂死。
#
# 用法：
#   scripts/eta_watch.sh <run_id> [max_minutes] [workflow_file]
#
# 退出码：
#   0  run 正常结束（success/failure/cancelled 都算"结束"）
#   2  超过 max_minutes 仍未结束 —— 看门狗主动收手
#   3  参数或鉴权问题
set -u

RUN_ID="${1:-}"
MAX_MINUTES="${2:-40}"
WORKFLOW="${3:-android-release.yml}"

if [ -z "$RUN_ID" ]; then
  echo "用法: eta_watch.sh <run_id> [max_minutes] [workflow_file]" >&2
  exit 3
fi

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TOKEN="$(git -C "$ROOT" remote get-url origin 2>/dev/null | sed -E 's|https://[^:]+:([^@]+)@.*|\1|')"
if [ -z "$TOKEN" ]; then
  echo "拿不到仓库凭据" >&2
  exit 3
fi

MAX_SECONDS=$((MAX_MINUTES * 60))
STARTED=$(date +%s)
INTERVAL=30

while true; do
  NOW=$(date +%s)
  ELAPSED=$((NOW - STARTED))
  STATUS=$(curl -s -m 25 -H "Authorization: Bearer $TOKEN" \
    "https://api.github.com/repos/12345678mk/Eta/actions/runs/$RUN_ID" |
    python3 -c "import json,sys;d=json.load(sys.stdin);print(d.get('status'),d.get('conclusion'))" 2>/dev/null)
  echo "[$(date +%H:%M:%S)] +${ELAPSED}s run=$RUN_ID ${STATUS:-未知}"
  case "$STATUS" in
    completed*) break ;;
  esac
  if [ "$ELAPSED" -ge "$MAX_SECONDS" ]; then
    echo "看门狗超时：已等 ${ELAPSED}s（上限 ${MAX_SECONDS}s），run 仍未结束，停止等待。"
    echo "run 链接: https://github.com/12345678mk/Eta/actions/runs/$RUN_ID"
    exit 2
  fi
  sleep "$INTERVAL"
done

echo "=== jobs ==="
curl -s -m 25 -H "Authorization: Bearer $TOKEN" \
  "https://api.github.com/repos/12345678mk/Eta/actions/runs/$RUN_ID/jobs" |
  python3 -c "
import json,sys
for j in json.load(sys.stdin).get('jobs',[]):
    print(j['name'],'|',j['conclusion'])
    for st in j.get('steps',[]):
        if st.get('conclusion') not in (None,'success','skipped'):
            print('   FAILED:', st['name'])
" 2>/dev/null

echo "=== 失败行（若有）==="
JID=$(curl -s -m 20 -H "Authorization: Bearer $TOKEN" \
  "https://api.github.com/repos/12345678mk/Eta/actions/runs/$RUN_ID/jobs" |
  python3 -c "
import json,sys
for j in json.load(sys.stdin)['jobs']:
    if 'Lint' in j['name'] or 'build' in j['name'].lower():
        print(j['id']); break
" 2>/dev/null)
if [ -n "$JID" ]; then
  curl -sL -m 90 -H "Authorization: Bearer $TOKEN" \
    "https://api.github.com/repos/12345678mk/Eta/actions/jobs/$JID/logs" 2>/dev/null |
    grep -oE "e: file:[^ ]+ .*|tests completed.*|BUILD (SUCCESSFUL|FAILED).*|静态自查.*" | head -12
fi
exit 0

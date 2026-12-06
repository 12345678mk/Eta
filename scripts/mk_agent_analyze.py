#!/usr/bin/env python3
"""构建/合并失败时的 LLM 日志分析（只分析，不自动改代码）。

用法: python3 scripts/mk_agent_analyze.py <日志文件> [阶段描述]
环境变量:
  AGENT_API_BASE  例如 https://api.openai.com/v1 （OpenAI 兼容端点）
  AGENT_API_KEY
  AGENT_MODEL     例如 gpt-4o-mini / glm-4.6 / deepseek-chat
缺任一变量时输出"未配置"，不影响流水线。
"""
import json
import os
import sys
import urllib.request

MAX_CHARS = 12000
PROMPT = """你是 Android/Kotlin 构建专家。下面是 Eta 改版流水线在「{stage}」阶段的失败日志。
请输出简体中文的：
1. 根因（一句话）
2. 建议修改点（文件:行 + 具体改法）
3. 是否属于与上游合并冲突（是/否）
不要输出完整补丁，只给定位与改法。
日志：
"""


def main() -> int:
    if len(sys.argv) < 2:
        print("用法: mk_agent_analyze.py <日志文件> [阶段]")
        return 2
    path = sys.argv[1]
    stage = sys.argv[2] if len(sys.argv) > 2 else "构建"
    base = os.environ.get("AGENT_API_BASE", "").strip()
    key = os.environ.get("AGENT_API_KEY", "").strip()
    model = os.environ.get("AGENT_MODEL", "").strip()
    if not (base and key and model):
        print("智能体未配置（缺 AGENT_API_BASE / AGENT_API_KEY / AGENT_MODEL），跳过分析。")
        return 0
    try:
        log = open(path, encoding="utf-8", errors="replace").read()[-MAX_CHARS:]
    except OSError as e:
        print(f"读取日志失败: {e}")
        return 1
    body = json.dumps({
        "model": model,
        "messages": [{"role": "user", "content": PROMPT.format(stage=stage) + log}],
        "temperature": 0.2,
    }).encode()
    req = urllib.request.Request(
        base.rstrip("/") + "/chat/completions", data=body,
        headers={"Authorization": f"Bearer {key}", "Content-Type": "application/json"},
    )
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            data = json.load(r)
        print(data["choices"][0]["message"]["content"].strip())
    except Exception as e:  # noqa: BLE001
        print(f"智能体调用失败: {e}")
    return 0


if __name__ == "__main__":
    sys.exit(main())

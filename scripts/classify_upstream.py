#!/usr/bin/env python3
"""Eta 上游 release notes 分类器 + 功能组→文件组映射器。

用法：
  1) 分类（upstream-gate 用）：
     python3 scripts/classify_upstream.py notes body.md \
       --json /tmp/verdict.json --bug-md /tmp/bugs.md --feat-md /tmp/feats.md
     输出 verdict: all_bug / has_feature

  2) 功能组→文件映射（mk-build 排除用）：
     git diff --name-only PREV_TAG TARGET > paths.txt
     python3 scripts/classify_upstream.py map-paths paths.txt > groups.json

功能组按 Eta 的包结构划分（app/src/main/kotlin/io/github/mangi/eta/...），
排除时整组回滚文件，改版补丁若落在被排除组内也会一起回滚（先按上游版本回滚、
再按需重新叠 mk 补丁——由 build 工作流决定顺序）。
"""
import argparse
import json
import re
import sys

# 组名 -> (文件路径正则[小写匹配], release notes 文案关键词正则)
MODULES = [
    ("skill-engine", r"agent/skill/|agentpromptbuilder|agentskilltools|agentruntimerunexecutor",
     r"技能|skill"),
    ("media", r"agent/media/|agent/tool/chat/|imagegen",
     r"富媒体|图片|视频|语音|媒体|附件|多模态"),
    ("citation", r"ui/markdown/", r"引用|来源|citation|标注"),
    ("ui-settings", r"ui/screens/|ui/components/|ui/layout/|ui/navigation/",
     r"面板|首页|界面|设置|抽屉|顶栏|配色|图标|主题|预览|文案|布局"),
    ("memory", r"agent/memory/", r"记忆|memory"),
    ("subagent", r"agent/subagent/", r"子代理|subagent|子任务"),
    ("terminal", r"agent/terminal/|scripts/native|app/src/main/cpp/",
     r"终端|termux|pty|shell|命令"),
    ("browser", r"agent/browser/", r"浏览器|browser|webview|网页"),
    ("mcp", r"agent/mcp/", r"mcp"),
    ("model-provider", r"data/provider/|data/model/|agent/model/",
     r"模型|供应商|provider|api|接口|token|思考|推理|流式"),
    ("update", r"data/update/", r"更新|升级|检查版本"),
    ("service", r"service/|agent/runtime/|agent/scheduler/", r"保活|后台|前台|服务|定时|任务调度|唤醒"),
    ("roleplay", r"agent/roleplay/", r"角色|roleplay|扮演"),
    ("security", r"hidden|bypass|xposed|隐私|脱敏", r"xposed|隐藏|绕过|隐私|脱敏|权限"),
]

BUG = re.compile(
    r"修复|解决|修正|避免|防止|不再|误报|崩溃|闪退|异常|错误|兼容|fix|bug", re.I)
FEAT = re.compile(
    r"新增|支持|增加|添加|改进|优化|重构|引入|升级|改为|更新为|更新到|重排|整合|重建|接入|提供|恢复|移除|删除", re.I)


def group_of_text(text: str) -> str:
    for name, _p, text_pat in MODULES:
        if re.search(text_pat, text, re.I):
            return name
    return "misc"


def group_of_path(path: str) -> str:
    low = path.lower()
    for name, path_pat, _t in MODULES:
        if re.search(path_pat, low):
            return name
    return "misc"


def classify_bullet(text: str) -> str:
    if FEAT.search(text):
        return "feature"
    if BUG.search(text):
        return "bug"
    return "feature"


def extract_bullets(body: str):
    out = []
    for raw in body.splitlines():
        line = raw.strip()
        if line.startswith("- ") or line.startswith("* "):
            t = line[2:].strip()
            if t:
                out.append(t)
        elif re.match(r"^\d+[.)]\s+", line):
            t = re.sub(r"^\d+[.)]\s+", "", line).strip()
            if t:
                out.append(t)
    return out


def run_notes(body_path, json_path, bug_md, feat_md):
    body = open(body_path, encoding="utf-8", errors="replace").read()
    bugs, feats = [], []
    for t in extract_bullets(body):
        rec = {"text": t, "group": group_of_text(t)}
        (bugs if classify_bullet(t) == "bug" else feats).append(rec)
    verdict = "all_bug" if not feats and bugs else "has_feature"
    json.dump({"verdict": verdict, "bugs": bugs, "features": feats,
               "bug_groups": sorted({b["group"] for b in bugs}),
               "feature_groups": sorted({f["group"] for f in feats})},
              open(json_path, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
    open(bug_md, "w", encoding="utf-8").write(
        "\n".join(f"- {b['text']}" for b in bugs) or "- （无）")
    open(feat_md, "w", encoding="utf-8").write(
        "\n".join(f"- [{r['group']}] {r['text']}" for r in feats) or "- （无）")
    print(verdict)


def run_map_paths(paths_path):
    paths = [l.strip() for l in open(paths_path, encoding="utf-8", errors="replace")
             if l.strip()]
    groups = {}
    for p in paths:
        groups.setdefault(group_of_path(p), []).append(p)
    print(json.dumps({"groups": groups, "all": paths}, ensure_ascii=False))


def main():
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="mode", required=True)
    p1 = sub.add_parser("notes")
    p1.add_argument("body")
    p1.add_argument("--json", required=True)
    p1.add_argument("--bug-md", required=True)
    p1.add_argument("--feat-md", required=True)
    p2 = sub.add_parser("map-paths")
    p2.add_argument("paths")
    a = ap.parse_args()
    if a.mode == "notes":
        run_notes(a.body, a.json, a.bug_md, a.feat_md)
    else:
        run_map_paths(a.paths)


if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""Eta 本地静态自查：推送前把低级错误拦在本地。

检查两类（都是线上编译翻车最多的类型）：

1. **漏 import**：项目内定义的扩展函数（如 `fun Modifier.padding(...)`）被用到，
   但当前文件没有对应 import。Kotlin 编译器才会报错，本地秒级就能抓到。
2. **when 不穷尽**：`when (route)` 之类的分支覆盖不全 sealed 子类，
   新增 `AppRoute.X` 后忘了补 `when` 分支就会编译失败。

用法：
    python3 scripts/eta_static_check.py            # 扫全项目
    python3 scripts/eta_static_check.py --changed  # 只扫 git 改动的文件
"""

from __future__ import annotations

import argparse
import pathlib
import re
import subprocess
import sys
from collections import defaultdict

ROOT = pathlib.Path(__file__).resolve().parents[1]
SRC = ROOT / "app/src/main/kotlin"

DECL_FILE = re.compile(r"^\s*(?:internal |private |public |protected |abstract |open |sealed |data |value |enum |annotation |suspend |inline |operator |infix |tailrec |external |const |lateinit |override |expect |actual )*"
                       r"(?:class|interface|object|typealias)\s+([A-Za-z_][A-Za-z0-9_]*)")
DECL_FUN = re.compile(r"^\s*(?:internal |private |public |protected |suspend |inline |operator |infix |tailrec |external |override |expect |actual )*"
                      r"fun\s+(?:<[^>]+>\s*)?(?:[A-Za-z_][A-Za-z0-9_<>?,.\s]*\.)?([A-Za-z_][A-Za-z0-9_]*)\s*\(")
DECL_TOP = re.compile(r"^\s*(?:internal |private |public |protected |const |lateinit |override )*"
                      r"(?:val|var)\s+([A-Za-z_][A-Za-z0-9_]*)")
EXT_FUN = re.compile(r"^\s*(?:internal |private |public |protected |suspend |inline |operator |infix |tailrec )*"
                     r"fun\s+(?:<[^>]+>\s*)?([A-Za-z_][A-Za-z0-9_]*(?:<[^>]*>)?)\.([A-Za-z_][A-Za-z0-9_]*)\s*\(")
EXT_PROP = re.compile(r"^\s*(?:internal |private |public |protected )*"
                      r"(?:val|var)\s+([A-Z][A-Za-z0-9_]*)\.([A-Za-z_][A-Za-z0-9_]*)")
IMPORT = re.compile(r"^\s*import\s+([A-Za-z0-9_.]+)")
PACKAGE = re.compile(r"^\s*package\s+([A-Za-z0-9_.]+)")
USE_MEMBER = re.compile(r"\b([A-Z][A-Za-z0-9_]*)\.([a-z][A-Za-z0-9_]*)")
# 标准库类型的扩展多数来自 kotlin.*，不当作“项目内定义”处理，否则误报满屏。
STDLIB_OWNERS = {
    "String", "Int", "Long", "Double", "Float", "Boolean", "Char", "Byte", "Short",
    "List", "MutableList", "Map", "MutableMap", "Set", "MutableSet", "Array",
    "Throwable", "Exception", "Enum", "Collection", "Iterable", "Sequence", "Pair", "Triple",
    "Number", "Comparable", "Result", "Unit", "Regex", "CharSequence", "IntRange", "IntArray",
}
SEALED_IFACE = re.compile(r"^\s*(?:internal |private |public )*sealed\s+interface\s+([A-Za-z_][A-Za-z0-9_]*)")
# RowScope / ColumnScope / BoxScope 的成员扩展：在作用域内直接可用，不需要 import。
SCOPE_MEMBERS = {
    "weight", "align", "alignBy", "matchParentSize", "absoluteOffset", "absoluteAlign",
    "fillMaxWidth", "fillMaxHeight", "padding", "size", "background", "zIndex",
    "isStatic", "isVolatile", "animateItem", "alignByBaseline",
    "fillParentMaxSize", "fillParentMaxWidth", "fillParentMaxHeight",
}
WHEN_SUBJ = re.compile(r"when\s*\(\s*([a-zA-Z_][A-Za-z0-9_]*)\s*\)")
# MiuixIcons.Glass.X 是「扩展属性」，必须单独 import top.yukonga.miuix.kmp.icon.glass.X，
# 光 import MiuixIcons 不够——漏了会在 CI 上编译失败（mk49 就这么翻的）。
MIUIX_GLASS_USE = re.compile(r"\bMiuixIcons\.Glass\.([A-Za-z0-9_]+)")
MIUIX_GLASS_IMPORT = re.compile(r"^\s*import\s+top\.yukonga\.miuix\.kmp\.icon\.glass\.([A-Za-z0-9_]+)")


def _match_braces(text: str, start: int, max_len: int = 20000) -> str:
    """从 text[start]（应为 `{`）开始做括号配平，返回整个块（含首尾）。"""
    depth = 0
    end = min(len(text), start + max_len)
    i = start
    while i < end:
        ch = text[i]
        if ch == "{":
            depth += 1
        elif ch == "}":
            depth -= 1
            if depth == 0:
                return text[start : i + 1]
        i += 1
    return ""


def _lambda_block(text: str, open_paren: int, max_len: int = 20000) -> str:
    """`item(args) { ... }` 或 `item { ... }`：返回**尾随 lambda** 的块内容。"""
    depth = 0
    end = min(len(text), open_paren + max_len)
    i = open_paren
    # 先配平参数括号（可能没有）
    if i < len(text) and text[i] == "(":
        while i < end:
            ch = text[i]
            if ch == "(":
                depth += 1
            elif ch == ")":
                depth -= 1
                if depth == 0:
                    i += 1
                    break
            i += 1
    # 跳过空白与逗号，找尾随 lambda 的 `{`
    while i < end and text[i] in " \t\r\n,":
        i += 1
    if i < len(text) and text[i] == "{":
        return _match_braces(text, i, max_len)
    return ""


def kotlin_files() -> list[pathlib.Path]:
    return sorted(SRC.rglob("*.kt"))


def scan() -> tuple[dict, dict, dict, dict, dict, dict, dict]:
    """返回：包内顶层声明、扩展函数定义、扩展属性定义、sealed 子类、文件内容、已知库成员。"""
    top_level: dict[str, set[str]] = defaultdict(set)   # package -> names
    ext_fun: dict[str, dict[str, set[str]]] = defaultdict(lambda: defaultdict(set))   # owner -> name -> packages
    ext_prop: dict[str, dict[str, set[str]]] = defaultdict(lambda: defaultdict(set))
    ext_members: dict[str, set[str]] = defaultdict(set)
    sealed_children: dict[str, set[str]] = defaultdict(set)
    contents: dict[pathlib.Path, str] = {}
    known_layout: set[str] = set()
    known_icons: set[str] = set()

    for path in kotlin_files():
        text = path.read_text(encoding="utf-8", errors="ignore")
        contents[path] = text
        package = ""
        for line in text.splitlines():
            m = PACKAGE.match(line)
            if m:
                package = m.group(1)
                continue
            m = SEALED_IFACE.match(line)
            if m:
                sealed_children.setdefault(m.group(1), set())
                continue
            m = EXT_FUN.match(line)
            if m:
                ext_fun[m.group(1)][m.group(2)].add(package)
                ext_members[m.group(2)].add(package)
                continue
            m = EXT_PROP.match(line)
            if m:
                ext_prop[m.group(1)][m.group(2)].add(package)
                continue
            m = DECL_FILE.match(line)
            if m:
                top_level[package].add(m.group(1))
                continue
            m = DECL_FUN.match(line)
            if m:
                top_level[package].add(m.group(1))
                continue
            m = DECL_TOP.match(line)
            if m:
                top_level[package].add(m.group(1))

    # sealed 子类：形如 "data object X : SealedBase" / "data class X(val ...) : SealedBase"
    for path, text in contents.items():
        for line in text.splitlines():
            m = re.match(r"^\s*(?:internal |private |public |data |value |enum |sealed )*"
                         r"(?:object|class|interface)\s+([A-Za-z_][A-Za-z0-9_]*)[^(]*:\s*([A-Za-z_][A-Za-z0-9_.]*)", line)
            if m:
                child, parent = m.group(1), m.group(2).split(".")[-1]
                if parent in sealed_children:
                    sealed_children[parent].add(child)

    return top_level, ext_fun, ext_prop, sealed_children, contents, known_layout, known_icons, ext_members


def check(paths, top_level, ext_fun, ext_prop, sealed_children, contents, known_layout, known_icons, ext_members) -> list[str]:
    problems: list[str] = []
    modifier_use = re.compile(r"\bModifier\.([a-z][A-Za-z0-9_]*)")
    icon_use = re.compile(r"\bIcons\.(?:AutoMirrored\.)?Rounded\.([A-Z][A-Za-z0-9_]*)")
    for path in paths:
        text = contents.get(path) or path.read_text(encoding="utf-8", errors="ignore")
        package = ""
        imports: set[str] = set()
        imported_simple: set[str] = set()
        for line in text.splitlines():
            m = PACKAGE.match(line)
            if m:
                package = m.group(1)
            m = IMPORT.match(line)
            if m:
                full = m.group(1)
                imports.add(full)
                imported_simple.add(full.split(".")[-1])
                if full.startswith("androidx.compose.foundation.layout."):
                    known_layout.add(full.split(".")[-1])
                if full.startswith("androidx.compose.material.icons.rounded."):
                    known_icons.add(full.split(".")[-1])
                if full.startswith("androidx.compose.material.icons.automirrored.rounded."):
                    known_icons.add(full.split(".")[-1])

        local_names = top_level.get(package, set())

        # -1a) BottomSheet/Dialog 组件不能放进 LazyColumn 的 item 里：
        #      弹层挂在 item 的 composition 上，dismiss 之后残留的层会吃掉整页手势，
        #      用户看到的就是「配置页滑不动、点哪都没反应」（mk49 实测）。
        if "item(" in text:
            for opener in ("GlassBottomSheet(", "GlassDialog(", "GlassTransformPopup(", "ModalBottomSheet("):
                for match in re.finditer(r"item\s*\(", text):
                    body = _lambda_block(text, match.end() - 1)
                    if body and opener in body:
                        problems.append(
                            f"{path.relative_to(ROOT)}: {opener} 不能放在 LazyColumn 的 item 里"
                            f"（会被 item 的 composition 卡住），提到 ScaffoldPage 的 overlay 或页面级"
                        )

        # -1b) AgentAppRoot 外层已经套了 ChatImagePreviewHost，LocalChatImagePreviewer.current
        #      在壳内恒为非空——别拿它当「挂不挂常驻悬浮组件」的开关，否则组件永远不出现。
        for m in re.finditer(r"if\s*\(\s*LocalChatImagePreviewer\.current\s*!=\s*null\s*\)\s*\{", text):
            block = _lambda_block(text, m.end() - 1)
            if block and ("UtilityDock(" in block or "FloatingTaskPanel(" in block):
                problems.append(
                    f"{path.relative_to(ROOT)}: 常驻悬浮组件挂在 LocalChatImagePreviewer.current 的分支里，"
                    "该条件在壳内恒为真/恒为假（外层已提供 previewer），组件可能永远不出现"
                )

        # 0) MiuixIcons.Glass.X 漏 import：扩展属性必须单独 import 对应 icon 包
        used_glass = set(MIUIX_GLASS_USE.findall(text))
        if used_glass:
            imported_glass = set()
            for line in text.splitlines():
                m = MIUIX_GLASS_IMPORT.match(line)
                if m:
                    imported_glass.add(m.group(1))
            for name in sorted(used_glass - imported_glass):
                problems.append(
                    f"{path.relative_to(ROOT)}: MiuixIcons.Glass.{name} 需要 import "
                    f"top.yukonga.miuix.kmp.icon.glass.{name}"
                )

        # 1) 漏 import：项目内定义的扩展函数/属性被用到，但当前文件没有 import
        for owner, member in set(USE_MEMBER.findall(text)):
            if owner in STDLIB_OWNERS:
                continue
            if owner in imported_simple or owner in local_names:
                continue
            if member in imported_simple:
                # 已经 import 了同名扩展（如 kotlin.text.format），不报
                continue
            targets = ext_fun.get(owner, {}).get(member)
            if not targets:
                targets = ext_prop.get(owner, {}).get(member)
            if not targets:
                continue
            needed = {f"{pkg}.{member}" for pkg in targets if pkg != package}
            if needed and not (needed & imports):
                problems.append(
                    f"{path.relative_to(ROOT)}: 可能漏 import —— {owner}.{member} 定义在 "
                    f"{', '.join(sorted(needed))}，当前文件未 import"
                )

        # 2) when 穷尽：when(x) 的 x 是 sealed 类型时，检查是否覆盖全部子类
        sealed_types = {name for name in sealed_children if sealed_children[name]}
        for subject in set(WHEN_SUBJ.findall(text)):
            if subject not in sealed_types:
                continue
            children = sealed_children[subject]
            if not children:
                continue
            # 粗略取该 when 覆盖的分支：is X -> / X -> / X, -> 形式
            window = text
            branches = set(re.findall(r"\bis\s+([A-Za-z_][A-Za-z0-9_]*)\s*(?:,|->)", window))
            branches |= set(re.findall(r"^\s*([A-Z][A-Za-z0-9_]*)\s*(?:,|->)", window, re.M))
            missing = {c for c in children if c not in branches}
            if missing and "else ->" not in window:
                problems.append(
                    f"{path.relative_to(ROOT)}: when({subject}) 可能不穷尽 —— 缺少 "
                    f"{', '.join(sorted(missing))}（新增 sealed 子类后记得补分支）"
                )
        # 3) Compose Modifier 扩展漏 import（padding / clickable / background …）
        project_modifier_members = set(ext_fun.get("Modifier", {}).keys()) | set(ext_prop.get("Modifier", {}).keys())
        for name in set(modifier_use.findall(text)):
            if name in known_layout or name in imported_simple:
                continue
            if name in project_modifier_members:
                continue  # 项目内自定义扩展，由检查 1 负责
            if name in SCOPE_MEMBERS:
                continue  # RowScope/ColumnScope 成员，作用域内无需 import
            problems.append(
                f"{path.relative_to(ROOT)}: 可能漏 import —— Modifier.{name} "
                f"(androidx.compose.foundation.layout.{name})"
            )

        # 4) Material 图标名写错 / 漏 import
        for name in set(icon_use.findall(text)):
            if name in known_icons or name in imported_simple:
                continue
            problems.append(
                f"{path.relative_to(ROOT)}: 可能漏 import 或图标不存在 —— Icons.Rounded.{name}"
            )
    return problems


def changed_files() -> list[pathlib.Path]:
    out = subprocess.run(
        ["git", "-C", str(ROOT), "diff", "--name-only", "HEAD"],
        capture_output=True, text=True, check=False,
    ).stdout.split()
    out += subprocess.run(
        ["git", "-C", str(ROOT), "diff", "--name-only", "--cached"],
        capture_output=True, text=True, check=False,
    ).stdout.split()
    files = []
    for name in set(out):
        if name.endswith(".kt"):
            files.append(ROOT / name)
    return files


def deleted_symbols() -> dict[str, str]:
    """从 git diff 里找出被删除的顶层/成员声明名 → 文件。"""
    diffs = []
    for args in (["HEAD"], ["HEAD~1"]):
        diffs.append(subprocess.run(
            ["git", "-C", str(ROOT), "diff", *args, "--unified=0"],
            capture_output=True, text=True, check=False,
        ).stdout)
    diff = "\n".join(diffs)
    removed: dict[str, str] = {}
    for line in diff.splitlines():
        if not line.startswith("-") or line.startswith("---"):
            continue
        body = line[1:]
        # 只认顶层/成员声明（缩进 ≤ 4）；深缩进的局部变量改名不算“删除公共符号”
        indent = len(body) - len(body.lstrip())
        if indent > 4:
            continue
        m = re.match(r"\s*(?:internal |private |public |protected |const |lateinit |override |suspend |inline |operator |infix )*"
                     r"(?:const\s+)?(?:val|var|fun|object|class|interface|typealias)\s+"
                     r"(?:<[^>]+>\s*)?(?:[A-Za-z_][A-Za-z0-9_<>?,.\s]*\.)?([A-Za-z_][A-Za-z0-9_]*)", body)
        if m:
            removed.setdefault(m.group(1), body.strip())
    return removed


def check_removed_symbols(contents) -> list[str]:
    """被删掉的声明如果还在别处被引用，就是 unresolved reference。"""
    removed = deleted_symbols()
    if not removed:
        return []
    # 仍然存在的同名声明（改了签名/换了位置）不算“删除后仍被引用”
    still_declared = set()
    decl_scan = re.compile(r"^\s*(?:internal |private |public |protected |const |lateinit |override |suspend |inline |operator |infix )*"
                          r"(?:const\s+)?(?:val|var|fun|object|class|interface|typealias)\s+([A-Za-z_][A-Za-z0-9_]*)\b")
    for text in contents.values():
        for line in text.splitlines():
            m = decl_scan.match(line)
            if m:
                still_declared.add(m.group(1))
    removed = {name: origin for name, origin in removed.items() if name not in still_declared}
    if not removed:
        return []
    problems = []
    for path, text in contents.items():
        for name, origin in removed.items():
            if len(name) < 3:
                continue
            pattern = re.compile(rf"\b{re.escape(name)}\b")
            hits = [line for line in text.splitlines() if pattern.search(line)]
            if not hits:
                continue
            # 只剩声明行（没有别人引用）则不算问题
            decl_re = re.compile(rf"^\s*(?:internal |private |public |protected |const |lateinit |override |suspend |inline |operator |infix )*"
                                 rf"(?:const\s+)?(?:val|var|fun|object|class|interface|typealias)\s+{re.escape(name)}\b")
            if all(decl_re.match(line) for line in hits):
                continue
            problems.append(
                f"{path.relative_to(ROOT)}: 仍引用已删除的声明 {name}（原：{origin[:60]}）"
            )
    return problems


def tool_icon_gaps() -> list[str]:
    """AgentToolRequirements 里登记的工具，必须在 ToolIcons 有专属图标（与 ToolCatalogUiTest 同规则）。"""
    req_path = ROOT / "app/src/main/kotlin/io/github/mangi/eta/agent/tool/AgentToolRequirements.kt"
    icons_path = ROOT / "app/src/main/kotlin/io/github/mangi/eta/ui/components/ToolIcons.kt"
    if not req_path.is_file() or not icons_path.is_file():
        return []
    req_text = req_path.read_text(encoding="utf-8", errors="ignore")
    icons_text = icons_path.read_text(encoding="utf-8", errors="ignore")
    registered = set()
    for block in re.findall(r"register\(\s*RootRequirement\.\w+,(.*?)\n\s*\)", req_text, re.S):
        registered |= set(re.findall(r'"([a-z0-9_]+)"', block))
    mapped = set(re.findall(r'"([a-z0-9_]+)"', icons_text))
    return sorted(name for name in registered if name not in mapped)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--changed", action="store_true", help="只检查 git 改动的文件（默认）")
    parser.add_argument("--all", action="store_true", help="扫描全项目（只作体检报告）")
    args = parser.parse_args()

    top_level, ext_fun, ext_prop, sealed_children, contents, known_layout, known_icons, ext_members = scan()
    if args.all:
        paths = list(kotlin_files())
    else:
        paths = changed_files()
    problems = check(paths, top_level, ext_fun, ext_prop, sealed_children, contents, known_layout, known_icons, ext_members)
    problems += check_removed_symbols(contents)
    for name in tool_icon_gaps():
        problems.append(f"工具 {name} 已登记但没有专属图标（ToolIcons.kt 缺少映射）")

    if not problems:
        print(f"静态自查通过：检查 {len(paths)} 个文件，无问题。")
        return 0
    print(f"静态自查发现 {len(problems)} 个疑似问题：")
    for problem in sorted(set(problems)):
        print(" -", problem)
    return 1


if __name__ == "__main__":
    sys.exit(main())

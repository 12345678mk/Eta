---
name: eta-search
description: 联网检索：先探可达性再抓、多角度交叉验证
triggers: 搜索, 查一下, 联网, 资料, 出处, 对比
anti-triggers: 闲聊, 情绪
mode: soft
stage: once
---

# 搜索与抓取（抗波动版）

## 0. 取数优先级（能不联网就不联网）

1. 本机已有：`grep_files` 搜本地代码/文档，`find` 找本地缓存，`command -v xxx --help`。
2. 项目自带：`README`、`docs/`、`CHANGELOG`、`node_modules/*/README.md`。
3. 国内可达站点：官方中文文档、镜像站、国内博客。
4. 境外站点（GitHub / Stack Overflow / 官方英文文档）：最后才用，且必须带备选。

## 0.1 先探可达性，别盲等超时

```sh
curl -sS -o /dev/null -w '%{http_code} %{time_total}s\n' --connect-timeout 5 --max-time 8 "https://目标" \
  || echo "UNREACHABLE"
```

- 200/301/302 且 time < 3s：可用。
- 超时 / 000 / 5xx：换镜像或改走 `web_search` 拿摘要，不要硬重试十次。

GitHub 类资源的多镜像顺序见 `eta-download` 技能第 2 节；抓仓库文件优先用：

```
https://cdn.jsdelivr.net/gh/<owner>/<repo>@<branch>/<path>
https://ghproxy.net/https://raw.githubusercontent.com/<owner>/<repo>/<branch>/<path>
```

## 1. 拆查询，不要一句到底

同一个问题至少给 2–3 个角度：

```
<主题> 官方文档
<主题> site:github.com
<主题> <版本号> changelog
<报错原文>
```

`web_search` 一次一条，多条并行发（同一轮多个工具调用）。

## 2. 读正文，别只看摘要

```sh
# 拿到 URL 后抓正文（max_chars 1000..16000，默认 12000）
fetch_url url="https://..." max_chars=8000
```

- 查资料用 8000；只要确认一个事实用 1000–2000，别动不动拉整页。
- `web_search` 默认返回 5 条，可传 `max_results=8`（上限 10）；快速确认传 3。
- 长页面只读需要的段落：先看标题结构，再定位小节；续页用返回的 `document_id + offset_chars`。
- 官方文档优先于博客，博客优先于论坛，论坛优先于问答站的二手转述。
- 版本敏感（API、CLI 参数、配置项）必须确认文档对应版本。

## 3. 需要交互才用浏览器

`browser_use` 只在以下情况用：

- 页面要登录 / 要 JS 渲染才出内容；
- 要点击、翻页、填表单；
- `fetch_url` 返回空或乱码。

**铁律：`screenshot` 必须传 `read_image=false`**。默认是 true，截图会原图尺寸进上下文，一次就能吃掉几千 token。只有看视觉验证码、确认页面布局时才开 true，看完立刻给结论。

可用 action：`navigate / get_readable / get_text / find_elements / click / type / scroll / screenshot / get_page_info / go_back / go_forward / reload / wait_for_selector`（没有执行任意 JS 的 action）。

**浏览器没有下载能力**：网页下载一律改走 `terminal` 的 `curl/wget`，别指望点下载链接。

## 4. 交叉验证

- 同一个结论至少两个独立来源，或一个官方文档 + 自己跑一遍验证。
- 代码类结论优先「跑一遍」：`curl` 试接口、`--help` 看参数、装个最小例子。

## 5. 输出

```
「结论」一句话
来源    标题 — URL（几条就列几条，标注哪个是主源哪个是备选）
依据    文档原文关键句 / 实测输出
不确定  哪些是推测，为什么
```

不写没有链接的"据说"。境外源抓取失败时，说明失败原因与已尝试的镜像。

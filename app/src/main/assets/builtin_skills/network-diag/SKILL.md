---
name: network-diag
description: 网络诊断：DNS、代理、中转站、连通性、速度，逐层排查。
triggers: [连不上, 超时, 网络, 代理, dns, 打不开, 慢, 中转站, 梯子, 404, 403, 证书]
anti-triggers: [写文案]
mode: hard
stage: once
---

# 网络诊断

1. 分层测：本机网络 → DNS → TCP → TLS → HTTP 状态码 → 应用层。
2. 命令：
   - `ping -c3 8.8.8.8`（通不通）
   - `nslookup 域名`（DNS）
   - `curl -I -m10 网址`（TLS/状态码）
   - `curl -o /dev/null -w "%{speed_download}"`（速度）
3. 区分病因：
   - DNS 失败 → 换 DNS / 检查 resolv.conf
   - 连接超时 → 被墙或路由问题，试代理
   - 403/429 → 反爬/限流，换 UA 或换源
   - 证书错误 → 时间不对或中间人
4. 代理验证：设 `http_proxy/https_proxy` 后重测；对比直连与代理结果。
5. 结论格式：哪一层失败 + 证据 + 建议动作（换源/换 DNS/上代理/等一会）。

判定：不要用"网络不好"当结论，必须落到某一层。

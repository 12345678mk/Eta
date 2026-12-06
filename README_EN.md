# Eta (personal fork)

Personal fork of [Mangi-11/Eta](https://github.com/Mangi-11/Eta), used only on the owner's own device.
See the original project for upstream documentation, licensing and design notes.

## What differs from upstream

- 26 built-in skills (24 added, compressed to 300–800 tokens each) with a trigger engine that injects relevant skill bodies automatically
- Skill injection audit page, prompt fragment overrides (`files/prompts.custom/*.md`)
- Task timeline panel (live steps, stall detection, zoom, filtering, stop)
- `ask_user` choice interaction with a dedicated page and per-run toggle
- SearXNG search backend with a fallback chain; global HTTP/SOCKS5 proxy
- In-app updates served from this repository's Releases

See [`docs/FORK.md`](docs/FORK.md) for the full change list and [`DISCLAIMER.md`](DISCLAIMER.md) for terms.

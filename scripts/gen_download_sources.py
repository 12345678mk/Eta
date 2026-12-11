#!/usr/bin/env python3
"""生成内置下载源清单：app/src/main/assets/download_sources.json

结构：
- mirrors[]：GitHub 等资源的加速镜像前缀（{raw} 会被替换成原始 URL）
- sources[]：按 URL 模板匹配的通用源（包管理器、系统镜像等）
- direct[]：常用工具的固定下载入口
"""
import json
import pathlib

OUT = pathlib.Path(__file__).resolve().parents[1] / "app/src/main/assets/download_sources.json"

# ── GitHub / Git 加速镜像 ────────────────────────────────────────────────
GITHUB_MIRRORS = [
    ("ghproxy.net", "https://ghproxy.net/{raw}"),
    ("gh-proxy.com", "https://gh-proxy.com/{raw}"),
    ("ghfast.top", "https://ghfast.top/{raw}"),
    ("ghproxy.cc", "https://ghproxy.cc/{raw}"),
    ("ghproxy.cn", "https://ghproxy.cn/{raw}"),
    ("gh.llkk.cc", "https://gh.llkk.cc/{raw}"),
    ("ghproxy.home", "https://ghproxy.home/{raw}"),
    ("gh.ddlc.top", "https://gh.ddlc.top/{raw}"),
    ("gitproxy.click", "https://gitproxy.click/{raw}"),
    ("hub.gitmirror.com", "https://hub.gitmirror.com/{raw}"),
    ("github.moeyy.xyz", "https://github.moeyy.xyz/{raw}"),
    ("ghproxy.imciel.com", "https://ghproxy.imciel.com/{raw}"),
    ("wproxy.org", "https://wproxy.org/{raw}"),
    ("ghproxy.19940731.xyz", "https://ghproxy.19940731.xyz/{raw}"),
    ("ghp.ci", "https://ghp.ci/{raw}"),
    ("github.tbedu.top", "https://github.tbedu.top/{raw}"),
    ("gh.api.99988866.xyz", "https://gh.api.99988866.xyz/{raw}"),
    ("ghproxy.home.local", "https://ghproxy.home/{raw}"),
    ("github.site", "https://github.site/{raw}"),
    ("ghproxy.link", "https://ghproxy.link/{raw}"),
    ("gh-proxy.ygxz.in", "https://gh-proxy.ygxz.in/{raw}"),
    ("ghproxy.cfd", "https://ghproxy.cfd/{raw}"),
    ("ghproxy.zenopin.top", "https://ghproxy.zenopin.top/{raw}"),
    ("ghproxy.cyl0828.top", "https://ghproxy.cyl0828.top/{raw}"),
    ("gh-proxy.luckly.workers.dev", "https://gh-proxy.luckly.workers.dev/{raw}"),
    ("ghproxy.abskoop.workers.dev", "https://ghproxy.abskoop.workers.dev/{raw}"),
    ("ghfast.link", "https://ghfast.link/{raw}"),
    ("gh-proxy.cn", "https://gh-proxy.cn/{raw}"),
    ("ghproxy.top", "https://ghproxy.top/{raw}"),
]

# ── 通用镜像站（包管理器 / 系统 / 容器）────────────────────────────────
GENERIC_MIRRORS = [
    # PyPI
    ("tsinghua-pypi", "python", ["https://pypi.tuna.tsinghua.edu.cn/simple/{name}/"]),
    ("aliyun-pypi", "python", ["https://mirrors.aliyun.com/pypi/simple/{name}/"]),
    ("ustc-pypi", "python", ["https://pypi.mirrors.ustc.edu.cn/simple/{name}/"]),
    ("huawei-pypi", "python", ["https://mirrors.huaweicloud.com/repository/pypi/simple/{name}/"]),
    ("nju-pypi", "python", ["https://mirror.nju.edu.cn/pypi/web/simple/{name}/"]),
    ("bfsu-pypi", "python", ["https://mirrors.bfsu.edu.cn/pypi/web/simple/{name}/"]),
    ("sjtu-pypi", "python", ["https://mirror.sjtu.edu.cn/pypi/web/simple/{name}/"]),
    ("tencent-pypi", "python", ["https://mirrors.cloud.tencent.com/pypi/simple/{name}/"]),
    ("ustc-pypi-ts", "python", ["https://mirrors.ustc.edu.cn/pypi/web/simple/{name}/"]),
    ("pypi-official", "python", ["https://pypi.org/simple/{name}/"]),
    # npm
    ("npmmirror", "npm", ["https://registry.npmmirror.com/{name}/"]),
    ("ustclug-npm", "npm", ["https://npmreg.proxy.ustclug.org/{name}/"]),
    ("huawei-npm", "npm", ["https://mirrors.huaweicloud.com/repository/npm/{name}/"]),
    ("tencent-npm", "npm", ["https://mirrors.cloud.tencent.com/npm/{name}/"]),
    ("npm-official", "npm", ["https://registry.npmjs.org/{name}/"]),
    # Maven
    ("aliyun-maven-public", "maven", ["https://maven.aliyun.com/repository/public/"]),
    ("aliyun-maven-central", "maven", ["https://maven.aliyun.com/repository/central/"]),
    ("aliyun-maven-google", "maven", ["https://maven.aliyun.com/repository/google/"]),
    ("aliyun-maven-gradle-plugin", "maven", ["https://maven.aliyun.com/repository/gradle-plugin/"]),
    ("aliyun-maven-spring", "maven", ["https://maven.aliyun.com/repository/spring/"]),
    ("aliyun-maven-jcenter", "maven", ["https://maven.aliyun.com/repository/jcenter/"]),
    ("tencent-maven", "maven", ["https://mirrors.cloud.tencent.com/nexus/repository/maven-public/"]),
    ("huawei-maven", "maven", ["https://mirrors.huaweicloud.com/repository/maven/"]),
    ("ustc-maven", "maven", ["https://mirrors.ustc.edu.cn/maven/maven2/"]),
    ("maven-central-official", "maven", ["https://repo1.maven.org/maven2/"]),
    # Gradle
    ("gradle-official", "gradle", ["https://services.gradle.org/distributions/"]),
    ("tencent-gradle", "gradle", ["https://mirrors.cloud.tencent.com/gradle/"]),
    ("huawei-gradle", "gradle", ["https://mirrors.huaweicloud.com/gradle/"]),
    ("aliyun-gradle-plugin", "gradle", ["https://maven.aliyun.com/repository/gradle-plugin/"]),
    # Debian / Ubuntu / Alpine
    ("tsinghua-debian", "debian", ["https://mirrors.tuna.tsinghua.edu.cn/debian/"]),
    ("aliyun-debian", "debian", ["https://mirrors.aliyun.com/debian/"]),
    ("ustc-debian", "debian", ["https://mirrors.ustc.edu.cn/debian/"]),
    ("huawei-debian", "debian", ["https://mirrors.huaweicloud.com/debian/"]),
    ("sjtu-debian", "debian", ["https://mirror.sjtu.edu.cn/debian/"]),
    ("tencent-debian", "debian", ["https://mirrors.cloud.tencent.com/debian/"]),
    ("nju-debian", "debian", ["https://mirror.nju.edu.cn/debian/"]),
    ("bfsu-debian", "debian", ["https://mirrors.bfsu.edu.cn/debian/"]),
    ("tsinghua-ubuntu", "ubuntu", ["https://mirrors.tuna.tsinghua.edu.cn/ubuntu/"]),
    ("aliyun-ubuntu", "ubuntu", ["https://mirrors.aliyun.com/ubuntu/"]),
    ("ustc-ubuntu", "ubuntu", ["https://mirrors.ustc.edu.cn/ubuntu/"]),
    ("huawei-ubuntu", "ubuntu", ["https://mirrors.huaweicloud.com/ubuntu/"]),
    ("sjtu-ubuntu", "ubuntu", ["https://mirror.sjtu.edu.cn/ubuntu/"]),
    ("tencent-ubuntu", "ubuntu", ["https://mirrors.cloud.tencent.com/ubuntu/"]),
    ("tsinghua-alpine", "alpine", ["https://mirrors.tuna.tsinghua.edu.cn/alpine/"]),
    ("aliyun-alpine", "alpine", ["https://mirrors.aliyun.com/alpine/"]),
    ("ustc-alpine", "alpine", ["https://mirrors.ustc.edu.cn/alpine/"]),
    ("tencent-alpine", "alpine", ["https://mirrors.cloud.tencent.com/alpine/"]),
    # Go / Rust / Conda
    ("goproxy-cn", "go", ["https://goproxy.cn/"]),
    ("goproxy-io", "go", ["https://goproxy.io/"]),
    ("goproxy-tencent", "go", ["https://mirrors.cloud.tencent.com/go/"]),
    ("goproxy-aliyun", "go", ["https://mirrors.aliyun.com/goproxy/"]),
    ("rsproxy", "rust", ["https://rsproxy.cn/"]),
    ("ustc-crates", "rust", ["https://mirrors.ustc.edu.cn/crates.io-index/"]),
    ("tuna-crates", "rust", ["https://mirrors.tuna.tsinghua.edu.cn/crates.io-index/"]),
    ("conda-tuna", "conda", ["https://mirrors.tuna.tsinghua.edu.cn/anaconda/"]),
    ("conda-aliyun", "conda", ["https://mirrors.aliyun.com/anaconda/"]),
    ("conda-official", "conda", ["https://repo.anaconda.com/"]),
    # 容器镜像
    ("docker-daocloud", "docker", ["https://docker.m.daocloud.io/"]),
    ("docker-1panel", "docker", ["https://docker.1panel.live/"]),
    ("docker-tencent", "docker", ["https://mirror.ccs.tencentyun.com/"]),
    ("docker-hub-mirror", "docker", ["https://hub-mirror.c.163.com/"]),
    # 其他生态
    ("composer-aliyun", "composer", ["https://mirrors.aliyun.com/composer/"]),
    ("packagist", "composer", ["https://repo.packagist.org/"]),
    ("rubygems-tuna", "rubygems", ["https://mirrors.tuna.tsinghua.edu.cn/rubygems/"]),
    ("rubygems-aliyun", "rubygems", ["https://mirrors.aliyun.com/rubygems/"]),
    ("homebrew-tuna", "homebrew", ["https://mirrors.tuna.tsinghua.edu.cn/homebrew/"]),
    ("homebrew-ustc", "homebrew", ["https://mirrors.ustc.edu.cn/homebrew-bottles/"]),
    ("node-npmmirror", "node", ["https://npmmirror.com/mirrors/node/"]),
    ("node-huawei", "node", ["https://mirrors.huaweicloud.com/nodejs/"]),
    ("node-tuna", "node", ["https://mirrors.tuna.tsinghua.edu.cn/nodejs-release/"]),
    ("python-npmmirror", "python-binary", ["https://npmmirror.com/mirrors/python/"]),
    ("python-huawei", "python-binary", ["https://mirrors.huaweicloud.com/python/"]),
    ("electron-npmmirror", "electron", ["https://npmmirror.com/mirrors/electron/"]),
    ("flutter-tuna", "flutter", ["https://mirrors.tuna.tsinghua.edu.cn/flutter/"]),
    ("flutter-storage", "flutter", ["https://storage.flutter-io.cn/"]),
    ("android-sdk-tencent", "android-sdk", ["https://mirrors.cloud.tencent.com/AndroidSDK/"]),
    ("android-googlesource-aliyun", "android-sdk", ["https://mirrors.aliyun.com/android.googlesource.com/"]),
    ("android-official", "android-sdk", ["https://dl.google.com/android/repository/"]),
    ("android-ndk-official", "android-ndk", ["https://dl.google.com/android/repository/android-ndk-r27-windows.zip"]),
    ("maven-google-official", "maven", ["https://dl.google.com/dl/android/maven2/"]),
]

# ── 常用工具直链 ─────────────────────────────────────────────────────────
DIRECT = [
    ("jdk-temurin17", "Eclipse Temurin JDK 17", "tool", ["jdk", "java", "temurin"],
     ["https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse",
      "https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse"]),
    ("jdk-temurin21", "Eclipse Temurin JDK 21", "tool", ["jdk", "java", "temurin"],
     ["https://api.adoptium.net/v3/binary/latest/21/ga/linux/x64/jdk/hotspot/normal/eclipse",
      "https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jdk/hotspot/normal/eclipse"]),
    ("jdk-temurin25", "Eclipse Temurin JDK 25", "tool", ["jdk", "java", "temurin"],
     ["https://api.adoptium.net/v3/binary/latest/25/ga/linux/x64/jdk/hotspot/normal/eclipse"]),
    ("gradle-8.12", "Gradle 8.12", "tool", ["gradle"],
     ["https://services.gradle.org/distributions/gradle-8.12-bin.zip"]),
    ("gradle-8.12-all", "Gradle 8.12 (含源码)", "tool", ["gradle"],
     ["https://services.gradle.org/distributions/gradle-8.12-all.zip"]),
    ("android-platform-tools", "Android SDK Platform Tools", "tool", ["adb", "platform-tools"],
     ["https://dl.google.com/android/repository/platform-tools-latest-linux.zip",
      "https://dl.google.com/android/repository/platform-tools-latest-windows.zip"]),
    ("android-cmdline-tools", "Android SDK Command Line Tools", "tool", ["sdkmanager", "cmdline-tools"],
     ["https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip"]),
    ("android-ndk-r27", "Android NDK r27", "tool", ["ndk"],
     ["https://dl.google.com/android/repository/android-ndk-r27-windows.zip"]),
    ("android-build-tools", "Android Build Tools 35.0.0", "tool", ["aapt2", "build-tools"],
     ["https://dl.google.com/android/repository/build-tools_r35-linux.zip",
      "https://dl.google.com/android/repository/build-tools_r35-windows.zip"]),
    ("jadx", "jadx", "tool", ["jadx", "反编译"],
     ["https://github.com/skylot/jadx/releases/latest/download/jadx-1.5.2.zip"]),
    ("apktool", "Apktool", "tool", ["apktool"],
     ["https://github.com/iBotPeaches/Apktool/releases/download/v2.11.1/apktool_2.11.1.jar"]),
    ("scrcpy", "scrcpy", "tool", ["scrcpy", "投屏"],
     ["https://github.com/Genymobile/scrcpy/releases/download/v2.7/scrcpy-win64-v2.7.zip",
      "https://github.com/Genymobile/scrcpy/releases/download/v2.7/scrcpy-linux-amd64-v2.7.tar.gz"]),
    ("ffmpeg", "FFmpeg (BtbN builds)", "tool", ["ffmpeg", "视频"],
     ["https://github.com/BtbN/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-win64-gpl.zip"]),
    ("yt-dlp", "yt-dlp", "tool", ["yt-dlp", "下载器"],
     ["https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp"]),
    ("aria2", "aria2", "tool", ["aria2", "下载"],
     ["https://github.com/aria2/aria2/releases/download/release-1.37.0/aria2-1.37.0-win64.zip"]),
    ("notepad-plus-plus", "Notepad++", "tool", ["notepad++", "编辑器"],
     ["https://github.com/notepad-plus-plus/notepad-plus-plus/releases/download/v8.8.5/npp.8.8.5.Installer.exe"]),
    ("vscode", "Visual Studio Code", "tool", ["vscode", "编辑器"],
     ["https://update.code.visualstudio.com/latest/linux-deb-x64/stable",
      "https://update.code.visualstudio.com/latest/win32-x64-user/stable"]),
    ("obsidian", "Obsidian", "tool", ["obsidian", "笔记"],
     ["https://github.com/obsidianmd/obsidian-releases/releases/download/v1.8.10/Obsidian-1.8.10.AppImage"]),
    ("element", "Element Desktop", "tool", ["element", "聊天"],
     ["https://github.com/element-hq/element-desktop/releases/download/v1.11.69/Element-1.11.69-x86_64.AppImage"]),
    ("vlc", "VLC", "tool", ["vlc", "播放器"],
     ["https://get.videolan.org/vlc/3.0.21/linux/vlc-3.0.21-linux-x86_64.tar.xz"]),
    ("gimp", "GIMP", "tool", ["gimp", "图像"],
     ["https://download.gimp.org/pub/gimp/2.10/gimp-2.10.38-x86_64.AppImage"]),
    ("krita", "Krita", "tool", ["krita", "绘画"],
     ["https://github.com/KDE/krita/releases/download/v5.2.6/Krita-5.2.6-x86_64.AppImage"]),
    ("blender", "Blender", "tool", ["blender", "建模"],
     ["https://download.blender.org/release/Blender4.3/blender-4.3.1-linux-x64.tar.xz"]),
    ("cmake", "CMake", "tool", ["cmake", "构建"],
     ["https://github.com/Kitware/CMake/releases/download/v3.31.6/cmake-3.31.6-linux-x86_64.tar.gz"]),
    ("ninja", "Ninja", "tool", ["ninja", "构建"],
     ["https://github.com/ninja-build/ninja/releases/download/v1.12.1/ninja-linux.zip"]),
    ("msys2", "MSYS2", "tool", ["msys2", "终端"],
     ["https://repo.msys2.org/distrib/msys2-x86_64-latest.sfx.exe"]),
    ("git-windows", "Git for Windows", "tool", ["git", "版本控制"],
     ["https://github.com/git-for-windows/git/releases/download/v2.48.1.windows.1/PortableGit-2.48.1-64-bit.7z.exe"]),
    ("putty", "PuTTY", "tool", ["putty", "ssh"],
     ["https://the.earth.li/~sgtatham/putty/latest/x64/putty.exe"]),
    ("rustup", "rustup-init", "tool", ["rust", "rustup"],
     ["https://static.rust-lang.org/rustup/dist/x86_64-unknown-linux-gnu/rustup-init"]),
    ("golang", "Go 官方包", "tool", ["go", "golang"],
     ["https://golang.google.cn/dl/go1.23.4.linux-amd64.tar.gz"]),
    ("flutter-linux", "Flutter SDK (linux)", "tool", ["flutter"],
     ["https://storage.flutter-io.cn/flutter_infra_release/releases/stable/linux/flutter_linux_3.27.1-stable.tar.xz"]),
    ("intellij", "IntelliJ IDEA Community", "tool", ["idea", "jetbrains"],
     ["https://download.jetbrains.com/idea/ideaIC-2024.3.4.tar.gz"]),
    ("winscp", "WinSCP", "tool", ["winscp", "sftp"],
     ["https://winscp.net/download/WinSCP-6.3.5-Installer.exe"]),
    ("7zip", "7-Zip", "tool", ["7zip", "压缩"],
     ["https://www.7-zip.org/a/7z2409-x64.exe"]),
    ("everything", "Everything (Windows 搜索)", "tool", ["everything", "搜索"],
     ["https://www.voidtools.com/Everything-1.4.1.1028.x64-Installer.exe"]),
    ("huggingface", "Hugging Face 模型仓库", "model", ["huggingface", "模型", "hf"],
     ["https://huggingface.co/{owner}/{repo}/resolve/main/{file}"]),
    ("modelscope", "ModelScope 模型仓库", "model", ["modelscope", "魔搭", "模型"],
     ["https://modelscope.cn/models/{owner}/{repo}/resolve/master/{file}"]),
    ("ollama-registry", "Ollama 模型仓库", "model", ["ollama", "模型"],
     ["https://registry.ollama.ai/v2/library/{name}/tags/list"]),
    ("civitai", "Civitai 模型仓库", "model", ["civitai", "模型"],
     ["https://civitai.com/api/download/models/{id}"]),
    ("ubuntu-iso", "Ubuntu ISO", "system", ["ubuntu", "iso"],
     ["https://mirrors.tuna.tsinghua.edu.cn/ubuntu-releases/24.04/ubuntu-24.04.2-desktop-amd64.iso"]),
    ("debian-iso", "Debian ISO", "system", ["debian", "iso"],
     ["https://mirrors.tuna.tsinghua.edu.cn/debian-cd/current/amd64/"]),
    ("android-studio", "Android Studio", "tool", ["android studio", "as"],
     ["https://redirector.gvt1.com/edgedl/android/studio/ide-zips/2024.2.1.12/android-studio-2024.2.1.12-linux.tar.gz"]),
    ("mongodb", "MongoDB 社区版", "tool", ["mongodb"],
     ["https://fastdl.mongodb.org/linux/mongodb-linux-x86_64-ubuntu2204-8.0.4.tgz"]),
    ("redis", "Redis 源码包", "tool", ["redis"],
     ["https://download.redis.io/releases/redis-7.4.1.tar.gz"]),
    ("mysql", "MySQL 社区版", "tool", ["mysql"],
     ["https://mirrors.tuna.tsinghua.edu.cn/mysql/downloads/MySQL-8.4.2/mysql-8.4.2-linux-glibc2.28-x86_64.tar.xz"]),
    ("postgres", "PostgreSQL 源码包", "tool", ["postgres", "postgresql"],
     ["https://ftp.postgresql.org/pub/source/v16.4/postgresql-16.4.tar.gz"]),
    ("openjdk-src", "OpenJDK 源码", "source", ["jdk", "源码"],
     ["https://github.com/openjdk/jdk/releases/download/jdk-21.0.2%2B13/openjdk-21.0.2_linux-x64_bin.tar.gz"]),
    ("busybox", "BusyBox", "tool", ["busybox"],
     ["https://busybox.net/downloads/binaries/1.35.0-x86_64-linux-musl/busybox"]),
    ("toybox", "ToyBox", "tool", ["toybox"],
     ["https://github.com/landley/toybox/archive/refs/tags/0.8.11.zip"]),
    ("alpine-minirootfs", "Alpine minirootfs", "system", ["alpine", "rootfs"],
     ["https://mirrors.tuna.tsinghua.edu.cn/alpine/v3.21/releases/x86_64/alpine-minirootfs-3.21.0-x86_64.tar.gz"]),
    ("termux-bootstrap", "Termux bootstrap", "system", ["termux"],
     ["https://github.com/termux/termux-packages/releases/download/bootstrap/bootstrap-aarch64.zip"]),
    ("apkmirror", "APKMirror 应用下载", "apk", ["apk", "应用"],
     ["https://apkmirror.com/apk/{owner}/{app}/"]),
    ("f-droid", "F-Droid 应用仓库", "apk", ["apk", "f-droid", "应用"],
     ["https://f-droid.org/repo/index.xml"]),
    ("itch", "itch.io 下载页", "generic", ["itch", "游戏"],
     ["https://itch.io/"]),
    ("steam", "Steam 安装包", "tool", ["steam", "游戏"],
     ["https://cdn.akamai.steamstatic.com/client/installer/SteamSetup.exe"]),
    ("winget-cli", "winget-cli 源码", "tool", ["winget"],
     ["https://github.com/microsoft/winget-cli/releases/download/v1.9.25200/DesktopAppInstaller.zip"]),
]


# 探测样本：每个源挑一个“真实存在、体积小、能代表该源可用性”的地址。
PROBE_SAMPLE = {
    "python": ("{name}", "requests"),
    "npm": ("{name}", "react"),
    "maven": ("", "junit/junit/4.13.2/junit-4.13.2.pom"),
    "gradle": ("", "gradle-8.12-bin.zip"),
    "debian": ("", "dists/stable/Release"),
    "ubuntu": ("", "dists/jammy/Release"),
    "alpine": ("", "latest-stable/main/x86_64/APKINDEX.tar.gz"),
    "go": ("", "github.com/@v/list"),
    "rust": ("", "config.json"),
    "conda": ("", "repodata.json"),
    "docker": ("", "v2/"),
    "composer": ("", "packages.json"),
    "rubygems": ("", "specs.4.8.gz"),
    "homebrew": ("", "api/formula.json"),
    "node": ("", "latest-v20.x/"),
    "python-binary": ("", "3.12.0/"),
    "electron": ("", "latest-linux-x64.zip"),
    "flutter": ("", "releases_linux.json"),
    "android-sdk": ("", "repository2-1.xml"),
}

GITHUB_PROBE = "https://github.com/Genymobile/scrcpy/releases/download/v2.7/scrcpy-win64-v2.7.zip"


def probe_for(kind, template):
    """给一条源算一个探测地址（真实存在的小文件），探测结果才代表它真能用。"""
    if kind == "release" or "{raw}" in template:
        return GITHUB_PROBE
    entry = PROBE_SAMPLE.get(kind)
    if not entry:
        return template
    placeholder, sample = entry
    if placeholder:
        return template.replace(placeholder, sample)
    if not template.endswith("/"):
        return template + "/" + sample
    return template + sample


def build():
    mirrors = [
        {"name": name, "prefix": prefix, "probe": prefix.replace("{raw}", GITHUB_PROBE)}
        for name, prefix in GITHUB_MIRRORS
    ]
    sources = [
        {
            "id": "github-release",
            "name": "GitHub Releases",
            "kind": "release",
            "tags": ["github", "gh", "release", "releases"],
            "urls": ["https://github.com/{owner}/{repo}/releases/download/{tag}/{file}"],
            "probe": GITHUB_PROBE,
            "raw": "https://github.com/{owner}/{repo}/releases/download/{tag}/{file}",
            "priority": 10,
        },
        {
            "id": "github-archive",
            "name": "GitHub 源码包",
            "kind": "source",
            "tags": ["github", "源码", "archive", "tar.gz"],
            "urls": ["https://github.com/{owner}/{repo}/archive/refs/tags/{tag}.tar.gz"],
            "probe": GITHUB_PROBE,
            "raw": "https://github.com/{owner}/{repo}/archive/refs/tags/{tag}.tar.gz",
            "priority": 11,
        },
        {
            "id": "github-raw",
            "name": "GitHub Raw",
            "kind": "raw",
            "tags": ["raw", "github"],
            "urls": ["https://raw.githubusercontent.com/{owner}/{repo}/{tag}/{file}"],
            "probe": "https://raw.githubusercontent.com/octocat/Hello-World/master/README",
            "raw": "https://raw.githubusercontent.com/{owner}/{repo}/{tag}/{file}",
            "priority": 12,
        },
    ]
    for name, kind, urls in GENERIC_MIRRORS:
        sources.append({
            "id": name,
            "name": name,
            "kind": kind,
            "tags": [kind],
            "urls": urls,
            "probe": probe_for(kind, urls[0]),
            "priority": 20,
        })
    direct = []
    for did, name, kind, tags, urls in DIRECT:
        direct.append({
            "id": did,
            "name": name,
            "kind": kind,
            "tags": tags,
            "urls": urls,
            "probe": probe_for(kind, urls[0]),
            "priority": 30,
        })
    doc = {
        "version": 1,
        "updatedAt": "2026-12-10",
        "mirrors": mirrors,
        "sources": sources,
        "direct": direct,
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(doc, ensure_ascii=False, indent=1), encoding="utf-8")
    total = len(mirrors) + len(sources) + len(direct)
    print(f"wrote {OUT} : mirrors={len(mirrors)} sources={len(sources)} direct={len(direct)} total={total}")


if __name__ == "__main__":
    build()

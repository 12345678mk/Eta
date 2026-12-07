# =====================================================================
# 富江构建机 · Y410P 一键部署脚本（Windows 10/11）
# 用法：管理员 PowerShell 里执行
#   powershell -ExecutionPolicy Bypass -File .\builder-deploy.ps1
# 装完桌面会出现「一键构建Eta.bat」，以后双击就出 APK。
# 需要：能上网、约 30GB 磁盘空间、管理员权限。全程无需 U 盘。
# =====================================================================
#requires -RunAsAdministrator
param(
    [string]$RepoUrl = "https://github.com/12345678mk/Eta.git",
    [string]$Root    = "$env:USERPROFILE\eta-builder"
)

$ErrorActionPreference = "Stop"
$ProgressPreference = "SilentlyContinue"

function Step($msg) { Write-Host "`n===== $msg =====" -ForegroundColor Cyan }

# ---------- 0. 环境检查 ----------
Step "0/9 环境检查"
if (-not (Get-Command winget -ErrorAction SilentlyContinue)) {
    throw "没有 winget（微软商店版本太老）。先去微软商店装个『应用安装程序』再跑一次。"
}
$freeGB = [math]::Round((Get-PSDrive C).Free / 1GB, 1)
Write-Host "C 盘剩余 ${freeGB} GB（建议 >= 40）"
if ($freeGB -lt 25) { throw "磁盘空间不够，先清出 25GB 以上。" }

# ---------- 1. 装 JDK 21 + Git ----------
Step "1/9 安装 JDK 21 与 Git"
if (-not (Get-Command git -ErrorAction SilentlyContinue)) {
    winget install --id Git.Git -e --accept-source-agreements --accept-package-agreements
}
if (-not (Get-Command java -ErrorAction SilentlyContinue) -and -not (Test-Path "C:\Program Files\Eclipse Adoptium")) {
    winget install --id EclipseAdoptium.Temurin.21.JDK -e --accept-source-agreements --accept-package-agreements
}
# 刷新 PATH（当前会话）
$env:Path = [Environment]::GetEnvironmentVariable("Path","Machine") + ";" + [Environment]::GetEnvironmentVariable("Path","User")
$jdk = Get-ChildItem "C:\Program Files\Eclipse Adoptium" -Directory |
       Sort-Object Name -Descending | Select-Object -First 1
if ($jdk) {
    $env:JAVA_HOME = $jdk.FullName
    [Environment]::SetEnvironmentVariable("JAVA_HOME", $jdk.FullName, "Machine")
    Write-Host "JAVA_HOME = $($jdk.FullName)"
} else {
    Write-Warning "没找到 Adoptium JDK 目录，若已装过别的 JDK 请手动设 JAVA_HOME。"
}

# ---------- 2. 安装 Android SDK（命令行工具，无 UI） ----------
Step "2/9 安装 Android SDK"
$sdk = "$Root\android-sdk"
New-Item -ItemType Directory -Force -Path "$sdk\cmdline-tools" | Out-Null
if (-not (Test-Path "$sdk\cmdline-tools\latest\bin\sdkmanager.bat")) {
    $zip = "$env:TEMP\cmdtools.zip"
    Invoke-WebRequest "https://dl.google.com/android/repository/commandlinetools-win-11076708_latest.zip" -OutFile $zip
    Expand-Archive $zip "$env:TEMP\cmdtools" -Force
    Move-Item "$env:TEMP\cmdtools\cmdline-tools" "$sdk\cmdline-tools\latest"
    Remove-Item $zip
}
$env:ANDROID_HOME = $sdk
[Environment]::SetEnvironmentVariable("ANDROID_HOME", $sdk, "Machine")
$sdkmgr = "$sdk\cmdline-tools\latest\bin\sdkmanager.bat"
# 接受全部许可 + 装平台/构建工具（版本与 CI 一致）
Yes | & $sdkmgr --licenses | Out-Null
Yes | & $sdkmgr "platform-tools" "platforms;android-36" "build-tools;35.0.0" | Out-Null
Write-Host "SDK 就绪：$sdk"

# ---------- 3. 克隆/更新仓库 ----------
Step "3/9 拉取 Eta 源码"
$repo = "$Root\Eta"
if (Test-Path $repo) { git -C $repo pull --ff-only }
else { git clone $RepoUrl $repo }

# ---------- 4. 内存调优（Y410P 8GB 也稳） ----------
Step "4/9 Gradle 内存调优"
[Environment]::SetEnvironmentVariable("GRADLE_OPTS",
  "-Dorg.gradle.jvmargs=-Xmx3g -XX:MaxMetaspaceSize=512m -Dorg.gradle.workers.max=3 -Dorg.gradle.daemon=true", "Machine")

# ---------- 5. 防睡眠（插电永不睡眠） ----------
Step "5/9 电源设置：插电永不睡眠"
powercfg /change standby-timeout-ac 0
powercfg /change hibernate-timeout-ac 0
Write-Host "完成（屏幕可以自动关，系统不会睡）。"

# ---------- 6. 开 SSH 服务（手机以后可以直接远程指挥它） ----------
Step "6/9 开启 OpenSSH 服务"
try {
    $cap = Get-WindowsCapability -Online -Name "OpenSSH.Server*"
    if ($cap.State -ne "Installed") {
        Add-WindowsCapability -Online -Name "OpenSSH.Server~~~~0.0.1.0"
    }
    Set-Service sshd -StartupType Automatic
    Start-Service sshd
    if (-not (Get-NetFirewallRule -Name "OpenSSH-Server-In-TCP" -ErrorAction SilentlyContinue)) {
        New-NetFirewallRule -Name "OpenSSH-Server-In-TCP" -DisplayName "OpenSSH Server" `
            -Enabled True -Direction Inbound -Protocol TCP -Action Allow -LocalPort 22 | Out-Null
    }
    Write-Host "SSH 已开启。用户名：$env:USERNAME  密码：你的 Windows 登录密码"
} catch {
    Write-Warning "SSH 开启失败（不影响本机构建，跳过）：$_"
}

# ---------- 7. 生成桌面一键构建图标 ----------
Step "7/9 生成桌面「一键构建Eta」"
$outDir = "C:\Users\Public\eta-apk"
New-Item -ItemType Directory -Force -Path $outDir | Out-Null
$bat = @"
@echo off
chcp 65001 >nul
title 一键构建 Eta
cd /d "$repo"
echo [1/3] 拉取最新代码...
git pull --ff-only
if errorlevel 1 goto fail
echo [2/3] 开始构建（首次约 15-30 分钟，之后增量 3-6 分钟）...
call gradlew.bat --build-cache --parallel assembleRelease
if errorlevel 1 goto fail
echo [3/3] 拷贝 APK 到共享目录...
copy /y app\build\outputs\apk\release\*.apk "$outDir\" >nul
echo.
echo ============ 完成！APK 在 $outDir ============
pause
exit /b 0
:fail
echo.
echo ============ 构建失败，看上面的报错 ============
pause
exit /b 1
"@
$bat | Out-File -Encoding utf8 "$env:USERPROFILE\Desktop\一键构建Eta.bat"
# 顺手生成一个给手机 SSH 远程触发的版本（不带 pause）
$batSsh = $bat -replace "pause\r?\n", ""
$batSsh | Out-File -Encoding utf8 "C:\Users\Public\build-eta-remote.bat"
Write-Host "桌面快捷方式已生成；远程触发版在 C:\Users\Public\build-eta-remote.bat"

# ---------- 8. 可选：Tailscale（在外面也能访问构建机） ----------
Step "8/9 可选：Tailscale 异地组网"
$ans = Read-Host "要在外面也能用这台构建机吗？装 Tailscale（y/n，回车跳过）"
if ($ans -eq "y") {
    winget install --id Tailscale.Tailscale -e --accept-source-agreements --accept-package-agreements
    Write-Host "装好了。去任务栏 Tailscale 图标登录一次即可。"
}

# ---------- 9. 可选：注册成 GitHub 自托管 Runner ----------
Step "9/9 可选：注册 GitHub Actions 自托管 Runner"
$ans2 = Read-Host "注册为 Eta 仓库的 Actions Runner（以后 CI 自动在你这台机器上跑，签名密钥不用管）？(y/n，回车跳过)"
if ($ans2 -eq "y") {
    $token = Read-Host "粘贴 runner 注册 token（GitHub 网页：仓库 Settings→Actions→Runners→New self-hosted runner→Windows→那页里的 token）"
    $rdir = "$Root\actions-runner"
    if (-not (Test-Path $rdir)) {
        Invoke-WebRequest "https://github.com/actions/runner/releases/download/v2.322.101/actions-runner-win-x64-2.322.101.zip" -OutFile "$env:TEMP\runner.zip"
        Expand-Archive "$env:TEMP\runner.zip" $rdir -Force
    }
    Push-Location $rdir
    ./config.cmd --url $RepoUrl --token $token --name "y410p" --work "_work" --unattended
    ./svc install; ./svc start
    Pop-Location
    Write-Host "Runner 注册完成，GitHub 上可见机器名 y410p。"
}

# ---------- 汇总 ----------
$ip = (Get-NetIPAddress -AddressFamily IPv4 |
       Where-Object { $_.IPAddress -like "192.168.*" -or $_.IPAddress -like "10.*" } |
       Select-Object -First 1).IPAddress
Write-Host ""
Write-Host "================ 部署完成 ================" -ForegroundColor Green
Write-Host "  桌面双击「一键构建Eta」→ APK 出现在 C:\Users\Public\eta-apk"
Write-Host "  本机局域网 IP：$ip  （手机 scp/ssh 用这个）"
Write-Host "  SSH：ssh $env:USERNAME@$ip"
Write-Host "==========================================" -ForegroundColor Green

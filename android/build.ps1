# 一键构建脚本：把 JDK / Gradle 缓存 / 临时目录全部指向项目内的 .toolchain
#
#   .\build.ps1                       等价于 :app:assembleDebug
#   .\build.ps1 :app:assembleRelease
#   .\build.ps1 :app:compileDebugKotlin --stacktrace

$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$toolchain = Join-Path $root '.toolchain'

$env:JAVA_HOME        = Join-Path $toolchain 'sdk\jdk17'
$env:ANDROID_HOME     = Join-Path $toolchain 'sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
$env:GRADLE_USER_HOME = Join-Path $toolchain 'gradle-home'
$env:TMP              = Join-Path $toolchain 'temp'
$env:TEMP             = $env:TMP

foreach ($p in @($env:GRADLE_USER_HOME, $env:TMP)) {
    if (-not (Test-Path $p)) { New-Item -ItemType Directory -Force -Path $p | Out-Null }
}

$tasks = if ($args.Count -gt 0) { $args } else { @(':app:assembleDebug') }

Write-Host "JAVA_HOME        = $env:JAVA_HOME"
Write-Host "ANDROID_SDK_ROOT = $env:ANDROID_SDK_ROOT"
Write-Host "GRADLE_USER_HOME = $env:GRADLE_USER_HOME"
Write-Host "TMP              = $env:TMP"
Write-Host "tasks            = $($tasks -join ' ')"
Write-Host ''

# 经 cmd 调用：PowerShell 5.1 会把原生命令的 stderr 当成异常中断脚本
# 限制内存/并行度 + 降低进程优先级，避免构建时把用户电脑拖卡：
#   - Gradle JVM 3g（gradle.properties 的 8g 是给 CI/大资源压缩留的，本机日常构建用不到）
#   - --no-parallel / --max-workers=1：一次只跑一个任务
#   - Kotlin 编译器在 Gradle 进程内执行，不再额外拉起一个 Kotlin daemon
$gradlew = Join-Path $root 'gradlew.bat'
$cmdLine = [string]::Concat('"', $gradlew, '" ', ($tasks -join ' '),
    ' --no-daemon --console=plain --no-parallel --max-workers=1',
    ' -Dorg.gradle.jvmargs=-Xmx3g -Dkotlin.compiler.execution.strategy=in-process')
$proc = Start-Process -FilePath 'cmd.exe' -ArgumentList '/c', $cmdLine -PassThru -NoNewWindow
try { $proc.PriorityClass = 'BelowNormal' } catch {}
$proc.WaitForExit()
exit $proc.ExitCode

# 清理构建产物与日志；默认保留 .toolchain 与 .gradle 缓存
#   .\tools\clean.ps1          清 build / app\build / *.log
#   .\tools\clean.ps1 -Deep    连 .gradle / .kotlin 项目缓存一起清（下次构建会重新生成）

param([switch]$Deep)

$root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)

$targets = @(
    (Join-Path $root 'build'),
    (Join-Path $root 'app\build'),
    (Join-Path $root 'build_tc.log')
)
if ($Deep) {
    $targets += @(
        (Join-Path $root '.gradle'),
        (Join-Path $root '.kotlin')
    )
}

foreach ($t in $targets) {
    if (Test-Path -LiteralPath $t) {
        Remove-Item -LiteralPath $t -Recurse -Force
        Write-Host "removed  $t"
    }
}

Get-ChildItem -LiteralPath $root -Filter '*.log' -File -ErrorAction SilentlyContinue |
    ForEach-Object { Remove-Item -LiteralPath $_.FullName -Force; Write-Host "removed  $($_.FullName)" }

Write-Host 'clean done.'

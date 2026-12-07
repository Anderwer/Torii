<#
发布助手：把「发布说明 + APK」发成 GitHub Release，并发完回读校验。

存在的理由（踩过）：`Invoke-RestMethod -Body <字符串>` 会按 ASCII 发送，中文全部变成 '?'。
0.4.5 / 0.4.6 / 0.4.7 的发布说明就是这样被打成 ????????? 的，连提交信息也一起被打烂
（4 条提交因此重写）。这里一律 `[Text.Encoding]::UTF8.GetBytes()` + 显式 `charset=utf-8`，
提交信息同理，并且发布后 GET 回来检查有没有 '????'，有就直接报错。

用法（在仓库根目录执行）：
  .\android\tools\release.ps1 -Tag v0.4.8 -NotesFile docs\release\v0.4.8.md -Apk Torii-0.4.8-release.apk

令牌：优先 $env:GITHUB_TOKEN；没有就用 git credential manager 里存的 github.com 凭据。
#>
param(
    [Parameter(Mandatory = $true)][string]$Tag,
    [Parameter(Mandatory = $true)][string]$NotesFile,
    [Parameter(Mandatory = $true)][string]$Apk,
    [string]$Name = "",
    [string]$Repo = "Anderwer/Torii",
    [switch]$Prerelease
)

$ErrorActionPreference = "Stop"

function Get-Token {
    if ($env:GITHUB_TOKEN) { return $env:GITHUB_TOKEN }
    $cred = "protocol=https`nhost=github.com`n`n" | git credential fill
    $line = $cred | Where-Object { $_ -match '^password=' }
    if (-not $line) { throw "拿不到 GitHub 令牌：设置 GITHUB_TOKEN，或在 git 里登录一次 github.com" }
    return ($line -replace '^password=', '')
}

function Send-Json {
    param([string]$Method, [string]$Uri, [hashtable]$Headers, $Payload)
    $json = if ($Payload -is [string]) { $Payload } else { $Payload | ConvertTo-Json -Depth 6 }
    # 关键一步：UTF-8 字节 + charset=utf-8
    return Invoke-RestMethod -Uri $Uri -Method $Method -Headers $Headers `
        -Body ([Text.Encoding]::UTF8.GetBytes($json)) `
        -ContentType 'application/json; charset=utf-8'
}

$headers = @{
    Authorization = "Bearer $(Get-Token)"
    Accept        = 'application/vnd.github+json'
    'User-Agent'  = 'Torii-Release'
}

$notes = [IO.File]::ReadAllText((Resolve-Path $NotesFile))
if ($notes -notmatch '[\u4e00-\u9fff]') { Write-Host "提示：$NotesFile 里没有中文，确认说明文件没读错" }
if (-not (Test-Path $Apk)) { throw "找不到 APK：$Apk" }

if (-not $Name) { $Name = "Torii $($Tag.TrimStart('v'))" }

$release = Send-Json -Method Post -Uri "https://api.github.com/repos/$Repo/releases" -Headers $headers -Payload @{
    tag_name         = $Tag
    target_commitish = 'main'
    name             = $Name
    body             = $notes
    draft            = $false
    prerelease       = [bool]$Prerelease
}
Write-Host "已创建 Release $($release.tag_name) (id=$($release.id))"

$uploadUrl = "https://uploads.github.com/repos/$Repo/releases/$($release.id)/assets?name=$([uri]::EscapeDataString((Split-Path $Apk -Leaf)))"
$asset = Invoke-RestMethod -Uri $uploadUrl -Method Post -Headers $headers -InFile $Apk `
    -ContentType 'application/vnd.android.package-archive' -TimeoutSec 1800
Write-Host "已上传 $($asset.name)  $($asset.size) B  state=$($asset.state)"

# 回读校验：说明里一旦出现 '????' 就说明编码又错了
$check = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/$($release.id)" -Headers $headers
$body = [string]$check.body
$broken = @($body -split "`n" | Where-Object { $_ -match '\?\?\?\?' })
if ($broken.Count -gt 0) {
    throw "发布说明编码异常（$($broken.Count) 行含 ????）：$($broken[0])"
}
Write-Host "校验通过：说明 $($body.Length) 字符，无乱码"

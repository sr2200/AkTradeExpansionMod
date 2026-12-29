# AK Trade Expansion：公開する版を決める（release.bat から呼ぶ。CLAUDE.md の「版の付け方」）。
#   -Part patch : 0.2.0 -> 0.2.1（直しだけ）
#   -Part minor : 0.2.1 -> 0.3.0（機能を足した・変えた）
#   -Part major : 0.3.0 -> 1.0.0（ワールド・設定・データパックの形が変わる）
#   1. gradle.properties の version（最後に公開した版）を新しい版にする
#   2. Docs/release/CHANGES.md・CHANGES-short.md の「## 未リリース」を「## <版>（<日付>）」にし、新しい「## 未リリース」を上に作る
#   開発中のビルドの版（0.2.1-dev.3+26.4.1 など）は build.gradle が付けるので、ここでは扱わない。
param(
    [Parameter(Mandatory = $true)]
    [ValidateSet('patch', 'minor', 'major')]
    [string]$Part
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)   # Source/TradeExpansion
$repo = Split-Path -Parent (Split-Path -Parent $root)           # リポジトリの一番上
$props = Join-Path $root 'gradle.properties'
$text = [IO.File]::ReadAllText($props)
$m = [regex]::Match($text, '(?m)^version=(\d+)\.(\d+)\.(\d+)[ \t]*(?=\r?$)')
if (-not $m.Success) {
    Write-Host 'gradle.properties に version=1.2.3 の形の行がありません'
    exit 1
}
$major = [int]$m.Groups[1].Value
$minor = [int]$m.Groups[2].Value
$patch = [int]$m.Groups[3].Value
$old = "$major.$minor.$patch"
switch ($Part) {
    'major' { $new = "$($major + 1).0.0" }
    'minor' { $new = "$major.$($minor + 1).0" }
    default { $new = "$major.$minor.$($patch + 1)" }
}

# 同じ版のタグがもうあれば止める（公開した版を作り直さない）
if (Get-Command git -ErrorAction SilentlyContinue) {
    $old_eap = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $tag = (& git -C $repo tag -l "v$new" 2>$null)
    $ErrorActionPreference = $old_eap
    if ($tag) {
        Write-Host "タグ v$new がもうあります。gradle.properties の version（$old）を確かめてください"
        exit 1
    }
}

# 変更履歴：「## 未リリース」を版と日付の見出しにする
$date = Get-Date -Format 'yyyy-MM-dd'
$utf8 = New-Object Text.UTF8Encoding $false
$changes = Join-Path $repo 'Docs\release\CHANGES.md'
foreach ($file in @($changes, (Join-Path $repo 'Docs\release\CHANGES-short.md'))) {
    if (-not (Test-Path -LiteralPath $file)) { continue }
    $c = [IO.File]::ReadAllText($file, [Text.Encoding]::UTF8)
    $h = [regex]::Match($c, '(?m)^## 未リリース[ \t]*(?=\r?$)')
    if (-not $h.Success) {
        Write-Host "$(Split-Path -Leaf $file) に「## 未リリース」の見出しがありません"
        exit 1
    }
    if ($file -eq $changes) {
        $rest = $c.Substring($h.Index + $h.Length)
        $next = [regex]::Match($rest, '(?m)^## ')
        $body = if ($next.Success) { $rest.Substring(0, $next.Index) } else { $rest }
        if (-not $body.Trim()) {
            Write-Host "注意：CHANGES.md の「未リリース」が空です（GitHub Releases の説明も空になります）" -ForegroundColor Yellow
        }
    }
    $nl = if ($c.Contains("`r`n")) { "`r`n" } else { "`n" }
    $c = $c.Substring(0, $h.Index) + "## 未リリース$nl$nl## $new（$date）" + $c.Substring($h.Index + $h.Length)
    [IO.File]::WriteAllText($file, $c, $utf8)
}

$text = $text.Substring(0, $m.Index) + "version=$new" + $text.Substring($m.Index + $m.Length)
[IO.File]::WriteAllText($props, $text)
Write-Host "version $old -> $new"

param(
    [Parameter(Mandatory)][string]$Main,
    [string]$JavaHome = "$env:APPDATA/.minecraft/runtime/java-runtime-epsilon"
)
$ErrorActionPreference = 'Stop'
$Main = (Resolve-Path -LiteralPath $Main).Path
$root = Split-Path $PSScriptRoot -Parent
$jar = Join-Path $Main 'dist/0.1.0-rc.5/smallgame-0.1.0-rc.5.jar'
if ((Get-FileHash $jar).Hash -ne 'CC3DC7E3865E6777BF02C686F3EECDE272DEEE5F996C1A78E2AFA6FCC089810F') {
    throw 'Expected the pinned rc.5 JAR'
}
$cp = $jar + ';' + (Get-Content "$Main/.local/server.cp" -Raw).Trim()
$java = Join-Path $JavaHome 'bin/java.exe'
$base = (Resolve-Path -LiteralPath $env:TEMP).Path
$tmp = (New-Item -ItemType Directory -Path (Join-Path $base ('sg8-' + [guid]::NewGuid()))).FullName
try {
    foreach ($version in '1.0.1','1.0.2/candidate-01','1.0.2/candidate-02') {
        $dir = Join-Path $root "releases/$version"
        $hash = (Get-FileHash "$dir/ColorParty.zip").Hash
        if ($hash -ne ((Get-Content "$dir/SHA256SUMS.txt" -Raw) -split ' ')[0]) { throw "Hash mismatch $version" }
        & $java '-Dstdout.encoding=UTF-8' -cp $cp "$Main/scripts/VerifyPreviousPacks.java" $dir
        if ($LASTEXITCODE) { throw "VerifyPreviousPacks failed $version" }
    }
    New-Item -ItemType Directory "$tmp/build" | Out-Null
    Copy-Item -Recurse "$Main/build/packs" "$tmp/build"
    Copy-Item -Recurse (Split-Path $root -Parent) "$tmp/gamepacks"
    Push-Location $tmp
    try {
        & $java '-Dstdout.encoding=UTF-8' -cp $cp "$Main/scripts/VerifyGamepacks.java"
        if ($LASTEXITCODE) { throw 'VerifyGamepacks failed' }
    } finally { Pop-Location }
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -cp $cp -d $tmp "$PSScriptRoot/ColorPartyCheck.java" "$PSScriptRoot/Candidate02Check.java"
    if ($LASTEXITCODE) { throw 'javac failed' }
    & $java '-Dstdout.encoding=UTF-8' -Xmx384m -cp "$tmp;$cp" io.github.jiaotianjian67.smallgame.Candidate02Check $root $tmp
    if ($LASTEXITCODE) { throw 'Candidate02Check failed' }
    $html = Get-Content -Raw -Encoding utf8 "$root/回合预览.html"
    if (!$html.Contains((Get-Content -Raw "$tmp/frames.json"))) { throw 'Preview data is stale' }
    'PASS preview matches all 64 frames'
} finally {
    if ((Resolve-Path -LiteralPath $tmp).Path -eq $tmp -and (Split-Path $tmp -Parent) -eq $base -and (Split-Path $tmp -Leaf) -match '^sg8-[0-9a-f-]{36}$') {
        Remove-Item -Recurse -LiteralPath $tmp
    }
}

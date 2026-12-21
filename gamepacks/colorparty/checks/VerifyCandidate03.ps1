param(
    [Parameter(Mandatory)][string]$Main,
    [string]$JavaHome = "$env:APPDATA/.minecraft/runtime/java-runtime-epsilon",
    [string]$Jar,
    [switch]$RefreshPreview
)
$ErrorActionPreference = 'Stop'
$Main = (Resolve-Path -LiteralPath $Main).Path
$root = Split-Path $PSScriptRoot -Parent
if (!$Jar) { $Jar = "$Main/dist/0.1.0-rc.11/smallgame-0.1.0-rc.11.jar" }
$Jar = (Resolve-Path -LiteralPath $Jar).Path
if ((Get-FileHash $Jar).Hash -ne '6E9BD8C42FA059A11B4073A2F4A4CD433E67EAA7C22BE2D760D9A4C5E9547F4C') {
    throw 'Expected the rc.11 acceptance JAR'
}
$cp = $jar + ';' + (Get-Content "$Main/.local/server.cp" -Raw).Trim()
foreach ($version in '1.0.1','1.0.2/candidate-02','1.0.2/candidate-03') {
    $dir = Join-Path $root "releases/$version"
    if ((Get-FileHash "$dir/ColorParty.zip").Hash -ne ((Get-Content "$dir/SHA256SUMS.txt" -Raw) -split ' ')[0]) {
        throw "Hash mismatch $version"
    }
}
$tmp = (New-Item -ItemType Directory -Path (Join-Path $PSScriptRoot ('run03-' + [guid]::NewGuid()))).FullName
try {
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -cp $cp -d $tmp "$PSScriptRoot/ColorPartyCheck.java" "$PSScriptRoot/Candidate03Check.java"
    if ($LASTEXITCODE) { throw 'javac failed' }
    Push-Location $tmp
    try {
        New-Item -ItemType Directory -Path 'build','gamepacks/colorparty','tmp' | Out-Null
        Copy-Item -LiteralPath "$Main/build/packs" -Destination 'build/packs' -Recurse
        Copy-Item -LiteralPath "$root/src" -Destination 'gamepacks/colorparty/src' -Recurse
        & "$JavaHome/bin/java.exe" "-Djava.io.tmpdir=$tmp/tmp" '-Dstdout.encoding=UTF-8' -cp $cp "$Main/scripts/VerifyGamepacks.java"
        if ($LASTEXITCODE) { throw 'VerifyGamepacks failed' }
        & "$JavaHome/bin/java.exe" '-Dstdout.encoding=UTF-8' -Xmx384m -cp "$tmp;$cp" io.github.jiaotianjian67.smallgame.Candidate03Check $root $tmp
        if ($LASTEXITCODE) { throw 'Candidate03Check failed' }
    } finally { Pop-Location }
    $file = (Get-Item "$root/*.html").FullName
    $html = Get-Content -Raw -Encoding utf8 $file
    $frames = Get-Content -Raw -Encoding utf8 "$tmp/frames.json"
    if ($RefreshPreview) {
        $html = $html -replace '(<script [^>]*id="frames"[^>]*>).*?(</script>)', ('$1' + $frames + '$2')
        [IO.File]::WriteAllText($file,$html,[Text.UTF8Encoding]::new($false))
    }
    if (!$html.Contains($frames)) { throw 'Preview data is stale' }
    'PASS preview matches all 80 frames'
} finally {
    if ((Split-Path $tmp -Parent) -eq $PSScriptRoot -and (Split-Path $tmp -Leaf) -match '^run03-[0-9a-f-]{36}$') {
        Remove-Item -Recurse -LiteralPath $tmp
    }
}

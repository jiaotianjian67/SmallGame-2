param(
    [Parameter(Mandatory)][string]$Main,
    [string]$JavaHome = "$env:APPDATA/.minecraft/runtime/java-runtime-epsilon",
    [Parameter(Mandatory)][string]$Jar
)
$ErrorActionPreference = 'Stop'
$Main = (Resolve-Path -LiteralPath $Main).Path
$root = Split-Path $PSScriptRoot -Parent
$Jar = (Resolve-Path -LiteralPath $Jar).Path
$cp = $jar + ';' + (Get-Content "$Main/.local/server.cp" -Raw).Trim()
foreach ($version in '1.0.1','1.0.2/candidate-04','1.0.2/candidate-05') {
    $dir = Join-Path $root "releases/$version"
    if ((Get-FileHash "$dir/ColorParty.zip").Hash -ne ((Get-Content "$dir/SHA256SUMS.txt" -Raw) -split ' ')[0]) {
        throw "Hash mismatch $version"
    }
}
$tmp = (New-Item -ItemType Directory -Path (Join-Path $PSScriptRoot ('run05-' + [guid]::NewGuid()))).FullName
try {
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -cp $cp -d $tmp "$PSScriptRoot/ColorPartyCheck.java" "$PSScriptRoot/Candidate04Check.java" "$PSScriptRoot/Candidate05Check.java"
    if ($LASTEXITCODE) { throw 'javac failed' }
    Push-Location $tmp
    try {
        New-Item -ItemType Directory -Path 'build','gamepacks/colorparty','tmp' | Out-Null
        Copy-Item -LiteralPath "$Main/build/packs" -Destination 'build/packs' -Recurse
        Copy-Item -LiteralPath "$root/src" -Destination 'gamepacks/colorparty/src' -Recurse
        & "$JavaHome/bin/java.exe" "-Djava.io.tmpdir=$tmp/tmp" '-Dstdout.encoding=UTF-8' -cp $cp "$Main/scripts/VerifyGamepacks.java"
        if ($LASTEXITCODE) { throw 'VerifyGamepacks failed' }
        & "$JavaHome/bin/java.exe" '-Dstdout.encoding=UTF-8' -Xmx384m -cp "$tmp;$cp" io.github.jiaotianjian67.smallgame.Candidate05Check $root $tmp
        if ($LASTEXITCODE) { throw 'Candidate05Check failed' }
    } finally { Pop-Location }
} finally {
    if ((Split-Path $tmp -Parent) -eq $PSScriptRoot -and (Split-Path $tmp -Leaf) -match '^run05-[0-9a-f-]{36}$') {
        Remove-Item -Recurse -LiteralPath $tmp
    }
}

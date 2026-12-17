param([Parameter(Mandatory)][string]$Core,[string]$JavaHome=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
$base=(Resolve-Path $Core).Path
$dist="$base/dist/0.1.0-rc.39"
$jar="$dist/smallgame-0.1.0-rc.39.jar"
$geometry="$base/.local/checks/enclosure-116/enclosure-116.jar"
if((Get-FileHash $jar).Hash -ne '36A5B17D6C135A711944C180A63516C1FC9E61A909BC8D1F2B2E4E5177A8FF0A'){throw 'rc.39 摘要错误'}
if((Get-FileHash $geometry).Hash -ne 'DF802BC3911DFD2BD055E8A8FCDCAB6005C0C4CC3AD3720E7AFA92299701F445'){throw '#116 摘要错误'}
$deps=((Get-Content "$base/.local/server.cp" -Raw).Trim().Split(';') | Where-Object {$_ -like '*.jar'}) -join ';'
$cp="$jar;$geometry;$deps"
$tmp=New-Item -ItemType Directory "$PSScriptRoot/../.local/$([guid]::NewGuid())"
Push-Location $tmp.FullName
try {
    New-Item -ItemType Directory packs | Out-Null
    Copy-Item "$dist/*.zip" packs
    & node "$PSScriptRoot/check.mjs" $tmp.FullName
    if($LASTEXITCODE){throw '模型失败'}
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -cp $cp -d . "$PSScriptRoot/Probe.java"
    if($LASTEXITCODE){throw '编译失败'}
    & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.Probe "$PSScriptRoot/../src/manifest.json"
    if($LASTEXITCODE){throw '核心验证失败'}
} finally {Pop-Location}

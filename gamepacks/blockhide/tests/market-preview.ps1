param([Parameter(Mandatory)][string]$Core,[string]$JavaHome="$env:APPDATA/.minecraft/runtime/java-runtime-epsilon")
$ErrorActionPreference='Stop'
$jar="$Core/.local/rc11/town-preview.jar"
if((Get-FileHash $jar).Hash -ne 'D2DCE6F84355BAFA1D2499E524ED27D7B427B063F42ACFB248738D101387C2D3'){throw '预览摘要不符'}
$deps=((Get-Content "$Core/.local/server.cp" -Raw).Trim().Split(';') | Where-Object {$_ -like '*.jar'}) -join ';'
$cp="$jar;$deps"
$tmp=New-Item -ItemType Directory "$PSScriptRoot/../.local/$([guid]::NewGuid())"
Push-Location $tmp.FullName
try {
    New-Item -ItemType Directory packs | Out-Null
    Copy-Item "$PSScriptRoot/../releases/1.0.0/candidate-01/blockhide.zip" old.zip
    if((Get-FileHash old.zip).Hash -ne '2d770a6f060d6e900f3f2d31a6fafc8650f9e20e3d72469d8526974f469a6651'){throw '旧包摘要不符'}
    Copy-Item old.zip packs/blockhide.zip
    node "$PSScriptRoot/market-fixture.mjs" $tmp.FullName
    if($LASTEXITCODE){throw '生成失败'}
    & "$JavaHome/bin/javac.exe" -proc:none -encoding UTF-8 -cp $cp -d . "$PSScriptRoot/RuntimeProbe.java" "$PSScriptRoot/MarketProbe.java"
    if($LASTEXITCODE){throw '编译失败'}
    & "$JavaHome/bin/java.exe" -ea "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" -cp ".;$cp" io.github.jiaotianjian67.smallgame.MarketProbe
    if($LASTEXITCODE){throw '探针失败'}
} finally { Pop-Location }

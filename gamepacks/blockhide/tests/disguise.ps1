param([Parameter(Mandatory)][string]$Core,[string]$JavaHome="$env:APPDATA/.minecraft/runtime/java-runtime-epsilon")
$ErrorActionPreference='Stop'
$dir="$Core/dist/0.3.0-rc.14"
$jar="$dir/smallgame-0.3.0-rc.14.jar"
if((Get-FileHash $jar).Hash -ne '049E8E28DF5FC9A5AF24896F6B02579C26AEBAD21537EBCF7C6875D9BB5A6AF8'){throw '基线摘要不符'}
$deps=((Get-Content "$Core/.local/server.cp" -Raw).Trim().Split(';') | Where-Object {$_ -like '*.jar'}) -join ';'
$tmp=New-Item -ItemType Directory "$PSScriptRoot/../.local/$([guid]::NewGuid())"
Push-Location $tmp.FullName
try {
    New-Item -ItemType Directory packs | Out-Null
    Copy-Item "$dir/*.zip" packs
    node "$PSScriptRoot/disguise.mjs" $tmp.FullName
    if($LASTEXITCODE){throw '模型失败'}
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -cp "$jar;$deps" -d . "$PSScriptRoot/DisguiseProbe.java"
    if($LASTEXITCODE){throw '编译失败'}
    & "$JavaHome/bin/java.exe" -ea "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" -cp ".;$jar;$deps" io.github.jiaotianjian67.smallgame.DisguiseProbe
    if($LASTEXITCODE){throw '旧核心回归失败'}
} finally {Pop-Location}

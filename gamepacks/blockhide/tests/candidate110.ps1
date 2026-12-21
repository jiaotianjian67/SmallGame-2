param([Parameter(Mandatory)][string]$Core,[string]$JavaHome="$env:APPDATA/.minecraft/runtime/java-runtime-epsilon",[switch]$Build)
$ErrorActionPreference='Stop'
$jar="$Core/.local/dev15-185/smallgame-0.2.0-dev.15.jar"
$base="$Core/dist/0.2.0-rc.11"
$old="$base/smallgame-0.2.0-rc.11.jar"
if((Get-FileHash $jar).Hash -ne '79CE38575E9A099E7A29C227BECFE40C753DD221D4BE1E459C43DE11C9FF752F'){throw '开发版摘要错误'}
if((Get-FileHash $old).Hash -ne '88c4c43efa41b1a776eba47c558b683088f35c431f5b508ef4eecc2661fa09e2'){throw '旧核心摘要错误'}
$deps=((Get-Content "$Core/.local/server.cp" -Raw).Trim().Split(';') | Where-Object {$_ -like '*.jar'}) -join ';'
$tmp=New-Item -ItemType Directory "$PSScriptRoot/../.local/$([guid]::NewGuid())"
Push-Location $tmp.FullName
try {
    node "$PSScriptRoot/../design/build110.mjs"
    if($LASTEXITCODE){throw '源文件校验失败'}
    New-Item -ItemType Directory packs | Out-Null
    Copy-Item "$base/*.zip" packs
    if((Get-FileHash packs/blockhide.zip).Hash -ne (Get-FileHash "$PSScriptRoot/../releases/1.0.0/candidate-01/blockhide.zip").Hash){throw '旧包不一致'}
    & "$JavaHome/bin/javac.exe" -proc:none -encoding UTF-8 -cp "$jar;$deps" -d . "$PSScriptRoot/RuntimeProbe.java" "$PSScriptRoot/CaptureProbe.java"
    if($LASTEXITCODE){throw '编译失败'}
    foreach($version in $old,$jar){
        $params=@("$PSScriptRoot/../src-1.1.0")
        if($version -eq $old){$params+='reject'}
        & "$JavaHome/bin/java.exe" -ea "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" -cp ".;$version;$deps" io.github.jiaotianjian67.smallgame.CaptureProbe @params
        if($LASTEXITCODE){throw '探针失败'}
    }
    $out="$PSScriptRoot/../releases/1.1.0/candidate-01"
    $sha=(Get-FileHash candidate.zip).Hash.ToLowerInvariant()
    if($Build){
        New-Item -ItemType Directory $out | Out-Null
        Copy-Item candidate.zip "$out/blockhide.zip"
        "$sha  blockhide.zip" | Set-Content "$out/SHA256SUMS.txt" -Encoding ascii
    }
    if((Test-Path $out) -and (Get-FileHash "$out/blockhide.zip").Hash -ne $sha){throw '候选不一致'}
} finally {Pop-Location}

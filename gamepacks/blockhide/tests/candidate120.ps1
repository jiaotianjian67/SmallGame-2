param([Parameter(Mandatory)][string]$Core,[string]$JavaHome="$env:APPDATA/.minecraft/runtime/java-runtime-epsilon",[Parameter(Mandatory)][string]$ApiJar,[switch]$Build)
$ErrorActionPreference='Stop'
$jar=(Resolve-Path -LiteralPath $ApiJar).Path
$base="$Core/dist/0.3.0-rc.14"
$old="$base/smallgame-0.3.0-rc.14.jar"
if((Get-FileHash $jar).Hash -ne '7B399583166D040C5815F1F089864D626E06F214526CCCC62CF965AE0571949C'){throw '开发版摘要错误'}
if((Get-FileHash $old).Hash -ne '049E8E28DF5FC9A5AF24896F6B02579C26AEBAD21537EBCF7C6875D9BB5A6AF8'){throw '旧核心摘要错误'}
$deps=((Get-Content "$Core/.local/server.cp" -Raw).Trim().Split(';') | Where-Object {$_ -like '*.jar'}) -join ';'
$tmp=New-Item -ItemType Directory "$PSScriptRoot/../.local/$([guid]::NewGuid())"
Push-Location $tmp.FullName
try {
    node "$PSScriptRoot/../design/build120.mjs"
    if($LASTEXITCODE){throw '源文件校验失败'}
    New-Item -ItemType Directory packs | Out-Null
    Copy-Item "$base/*.zip" packs
    if((Get-FileHash packs/blockhide.zip).Hash -ne (Get-FileHash "$PSScriptRoot/../releases/1.1.0/candidate-01/blockhide.zip").Hash){throw '旧包不一致'}
    & "$JavaHome/bin/javac.exe" -proc:none -encoding UTF-8 -cp "$jar;$deps" -d . "$PSScriptRoot/RuntimeProbe.java" "$PSScriptRoot/CaptureProbe.java" "$PSScriptRoot/PinProbe.java"
    if($LASTEXITCODE){throw '编译失败'}
    foreach($version in $old,$jar){
        $params=@("$PSScriptRoot/../src-1.2.0")
        if($version -eq $old){$params+='reject'}
        & "$JavaHome/bin/java.exe" -ea "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" -cp ".;$version;$deps" io.github.jiaotianjian67.smallgame.PinProbe @params
        if($LASTEXITCODE){throw '探针失败'}
    }
    $out="$PSScriptRoot/../releases/1.2.0/candidate-01"
    $sha=(Get-FileHash candidate.zip).Hash.ToLowerInvariant()
    if($Build){
        New-Item -ItemType Directory $out | Out-Null
        Copy-Item candidate.zip "$out/blockhide.zip"
        "$sha  blockhide.zip" | Set-Content "$out/SHA256SUMS.txt" -Encoding ascii
    }
    if((Test-Path $out) -and (Get-FileHash "$out/blockhide.zip").Hash -ne $sha){throw '候选不一致'}
} finally {Pop-Location}

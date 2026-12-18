param([Parameter(Mandatory)][string]$Core,[string]$JavaHome=$env:JAVA_HOME,[string]$Candidate,[switch]$Rc47)
$ErrorActionPreference='Stop'
$base=(Resolve-Path $Core).Path
if($Rc47){
    if($Candidate){throw '基线回归不能归档'}
    $jar="$base/dist/0.1.0-rc.47/smallgame-0.1.0-rc.47.jar"
    if((Get-FileHash $jar).Hash -ne 'DFF0E49D9B6EEC00CB7834EFE2629A563646A4C81DCE15B9057349DF5BD1CE96'){throw 'rc.47 摘要错误'}
}else{
    $jar="$base/.local/checks/search-runtime/core.jar"
    if((Get-FileHash $jar).Hash -ne 'EF2810A0D4AA75301774810192E921718462E19FFA3EA85F354ECE6CA66F605F'){throw '核心摘要错误'}
}
$deps=((Get-Content "$base/.local/server.cp" -Raw).Trim().Split(';') | Where-Object {$_ -like '*.jar'}) -join ';'
$cp="$jar;$deps"
$tmp=New-Item -ItemType Directory "$PSScriptRoot/../.local/$([guid]::NewGuid())"
Push-Location $tmp.FullName
try {
    & node "$PSScriptRoot/../design/build.mjs"
    if($LASTEXITCODE){throw '源文件不匹配'}
    New-Item -ItemType Directory packs | Out-Null
    Copy-Item "$base/dist/0.1.0-rc.42/*.zip" packs
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -cp $cp -d . "$PSScriptRoot/RuntimeProbe.java" "$PSScriptRoot/SearchProbe.java"
    if($LASTEXITCODE){throw '编译失败'}
    & node "$PSScriptRoot/check.mjs" $tmp.FullName
    if($LASTEXITCODE){throw '模型失败'}
    foreach($test in 'SearchProbe','RuntimeProbe'){
        & "$JavaHome/bin/java.exe" -ea "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" -cp ".;$cp" "io.github.jiaotianjian67.smallgame.$test" "$PSScriptRoot/../src"
        if($LASTEXITCODE){throw "$test 失败"}
    }
    if($Rc47){
        if((Get-FileHash packs/blockhide.zip).Hash -ne (Get-FileHash "$base/dist/0.1.0-rc.47/blockhide.zip").Hash){throw '与 rc.47 交付包不一致'}
    }
    $old="$base/dist/0.1.0-rc.42/smallgame-0.1.0-rc.42.jar"
    if((Get-FileHash $old).Hash -ne '0504E8B820CD49239BCDEE91E567D1FD76B62601ED0BC97C28F3B9B4380F9C18'){throw 'rc.42 摘要错误'}
    Move-Item -LiteralPath packs/blockhide.zip -Destination ./blockhide.zip
    & "$JavaHome/bin/java.exe" -ea "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" -cp ".;$old;$deps" io.github.jiaotianjian67.smallgame.RuntimeProbe "$PSScriptRoot/../src" "$tmp/blockhide.zip"
    if($LASTEXITCODE){throw '旧核心回归失败'}
    if($Candidate){
        if($Candidate -notmatch '^candidate-[0-9]{2}$'){throw '候选号无效'}
        $out=New-Item -ItemType Directory "$PSScriptRoot/../releases/1.0.0/$Candidate"
        Copy-Item ./blockhide.zip $out.FullName
        "$((Get-FileHash ./blockhide.zip).Hash.ToLowerInvariant())  blockhide.zip" | Set-Content "$out/SHA256SUMS.txt" -Encoding ascii
    }
} finally {Pop-Location}

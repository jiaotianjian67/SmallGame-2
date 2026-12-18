param([Parameter(Mandatory)][string]$Core,[string]$JavaHome=$env:JAVA_HOME,[ValidateSet(39,42)][int]$Rc=42,[switch]$Dev3,[switch]$Search,[switch]$StrictCopy)
$ErrorActionPreference='Stop'
$base=(Resolve-Path $Core).Path
$dist="$base/dist/0.1.0-rc.$Rc"
$jar="$dist/smallgame-0.1.0-rc.$Rc.jar"
$cp=$jar
$count=7
if($Dev3){
    if($Rc -ne 42){throw 'dev.3 使用 rc.42 原七包'}
    $cp="$base/.local/checks/decks-119/core.jar"
    if((Get-FileHash $cp).Hash -ne 'FBA0984D4EB4E9C956AECFCD07B046A3735658BD6B48E6830B453F26D3A3735C'){throw 'dev.3 摘要错误'}
}elseif($Rc -eq 42){
    if((Get-FileHash $jar).Hash -ne '0504E8B820CD49239BCDEE91E567D1FD76B62601ED0BC97C28F3B9B4380F9C18'){throw 'rc.42 摘要错误'}
}else{
    $count=5
    if((Get-FileHash $jar).Hash -ne '36A5B17D6C135A711944C180A63516C1FC9E61A909BC8D1F2B2E4E5177A8FF0A'){throw 'rc.39 摘要错误'}

}
$deps=((Get-Content "$base/.local/server.cp" -Raw).Trim().Split(';') | Where-Object {$_ -like '*.jar'}) -join ';'
$cp="$cp;$deps"
$tmp=New-Item -ItemType Directory "$PSScriptRoot/../.local/$([guid]::NewGuid())"
Push-Location $tmp.FullName
try {
    New-Item -ItemType Directory packs | Out-Null
    Copy-Item "$dist/*.zip" packs
    & node "$PSScriptRoot/check.mjs" $tmp.FullName
    if($LASTEXITCODE){throw '模型失败'}
    if($Search -or $StrictCopy){
        $searchJar="$base/.local/checks/search-127/core.jar"
        if((Get-FileHash $searchJar).Hash -ne '0F37B12476A976836F3B5E4D0C4F68AA3E579115CFA132A4D3AFAE99B690CF45'){throw 'SearchRound 摘要错误'}
        & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -cp $searchJar -d . "$PSScriptRoot/SearchProbe.java"
        if($LASTEXITCODE){throw 'SearchProbe 编译失败'}
        & "$JavaHome/bin/java.exe" -ea "-DstrictCopy=$($StrictCopy.IsPresent)" -cp ".;$searchJar" io.github.jiaotianjian67.smallgame.SearchProbe
        if($LASTEXITCODE){throw 'SearchProbe 失败'}
    }
    $extra=@()
    if($Rc -eq 39) {
        $source=git -C $base show 1194c81275e13906e6dd685055dd711872be6922:src/main/java/io/github/jiaotianjian67/smallgame/EnclosedLayout.java
        if($LASTEXITCODE){throw '缺少 #116 原始提交'}
        $source | Set-Content EnclosedLayout.java -Encoding utf8NoBOM
        $extra=@('EnclosedLayout.java')
    }
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -cp $cp -d . "$PSScriptRoot/Probe.java" @extra
    if($LASTEXITCODE){throw '编译失败'}
    & "$JavaHome/bin/java.exe" "-Dstdout.encoding=UTF-8" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.Probe "$PSScriptRoot/../src/manifest.json" $count $Dev3.IsPresent
    if($LASTEXITCODE){throw '核心验证失败'}
} finally {Pop-Location}

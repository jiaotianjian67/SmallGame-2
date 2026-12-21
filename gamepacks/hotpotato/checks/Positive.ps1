param([Parameter(Mandatory)][string]$CoreRoot,[ValidateSet("35","36","37")][string]$Cooldown,[switch]$Reach,[switch]$Four,[string]$TestJar,[string]$Digest,[switch]$Warning,[switch]$Pursuit)
$ErrorActionPreference='Stop'
$root=(Resolve-Path -LiteralPath $CoreRoot).Path
$dist="$root/dist/0.1.0-rc.14"
$jar="$dist/smallgame-0.1.0-rc.14.jar"
$zip="$PSScriptRoot/../releases/1.0.0/candidate-01/hotpotato.zip"
if((Get-FileHash $zip).Hash -ne '06DDAB830D37649D232542FFE8DFB7C36415468C452925031BA9B936DC780ABD'){throw 'Unexpected ZIP'}
if($Pursuit){
    if($Warning -or $Reach -or $Cooldown){throw 'Run -Pursuit separately'}
    $Four=$true
}
if($Warning -and (!$Four -or !$TestJar)){throw 'Warning needs -Four and -TestJar'}
if($TestJar -and (!$Four -or $Digest -notmatch '^[0-9a-f]{64}$')){throw 'Use -Four with the verified JAR SHA-256'}
if($Four){$Reach=$true}
if($Reach){
    if($Cooldown){throw 'Run -Reach separately'}
    $dist="$root/dist/0.1.0-rc.42"
    $jar="$dist/smallgame-0.1.0-rc.42.jar"
    $expected='0504e8b820cd49239bcdee91e567d1fd76b62601ed0bc97c28f3b9b4380f9c18'
    $zip="$PSScriptRoot/../releases/1.1.0/candidate-01/hotpotato.zip"
    $new="$PSScriptRoot/../releases/1.1.1/candidate-01/hotpotato.zip"
    if((Get-FileHash $new).Hash -ne '448FA17211D7194643E8E04562FF780311410CB78A242EDFD3BA6A50E1D8B8C5'){throw 'Unexpected reach candidate'}
    if($Four){
        $new="$PSScriptRoot/../releases/1.1.1/candidate-02/hotpotato.zip"
        if((Get-FileHash $new).Hash -ne 'D72F8616839F47167738F94DAB013DB76AED3FCABD6BEF2BC86B29EE577C0AA4'){throw 'Unexpected 4-block candidate'}
        if($TestJar){
            $jar=(Resolve-Path -LiteralPath $TestJar).Path
            $expected=$Digest
        }
    }
}elseif($Cooldown){
    $dist="$root/dist/0.1.0-rc.$Cooldown"
    $jar="$dist/smallgame-0.1.0-rc.$Cooldown.jar"
    $new="$PSScriptRoot/../releases/1.1.0/candidate-01/hotpotato.zip"
    $expected=if($Cooldown -eq '37'){'0473661DA7F50EFBD368EE8844E403D0CEDCA7A5A7E70DF35DC310524EE63118'}elseif($Cooldown -eq '36'){'040dff6c822ee2fdc1a01ddebb2b7b38263dc601f158073dfb33b734f89e7ca7'}else{'C28A64B577C17C9F7EC987D077A18B44D6DBB2EEE446778731EAF803CCCB5AF6'}
    if((Get-FileHash $new).Hash -ne 'A8E22AC545B88FFBDBF6FC1B1E9BE3B7C4AD839195BE468ED41DD7F99E3AE7CD'){throw 'Unexpected candidate'}
}else{$expected='662CD48309A07DB47FF0326B1491F3CA85A57964F77F30B771D4EFCB6B97CCD8'}
if((Get-FileHash $jar).Hash -ne $expected){throw 'Unexpected JAR'}
if($Pursuit){
    $zip=$new
    $new="$PSScriptRoot/../releases/1.2.0/candidate-01/hotpotato.zip"
    if((Get-FileHash $new).Hash -ne 'E6CD30CBCFCC818FB0A2B1C47951DD927AA52CB6C257E23062F500B6DE130962'){throw 'Unexpected pursuit candidate'}
    if(!$TestJar){
        $jar="$root/dist/0.2.0-rc.7/smallgame-0.2.0-rc.7.jar"
        if((Get-FileHash $jar).Hash -ne 'BD0F71426E742E45F7BC5647DDBA9E6CA7178FFE1EE82F437B7851C06D8858A3'){throw 'Unexpected baseline JAR'}
    }
}
$class=if($Cooldown -and $Cooldown -ne '37'){'Cooldown'}else{'Positive'}
$deps=(Get-Content "$root/.local/server.cp" -Raw).Trim().Split([IO.Path]::PathSeparator) |
    Where-Object { $_ -match '\.jar$' -and $_ -notmatch '[\\/]smallgame[^\\/]*\.jar$' }
$work=Join-Path $PSScriptRoot ('positive-'+[guid]::NewGuid().ToString('N'))
$cp=(@($jar,$work)+$deps) -join [IO.Path]::PathSeparator
$bin=if($env:JAVA_HOME){"$env:JAVA_HOME/bin/"}else{''}
[void][IO.Directory]::CreateDirectory("$work/packs")
Push-Location $work
try {
    foreach($name in 'ColorParty.zip','TNTRun.zip','snowfight.zip'){Copy-Item "$dist/$name" ./packs}
    Copy-Item $zip ./packs
    & "$($bin)javac" -proc:none -encoding UTF-8 -cp $cp -d . "$PSScriptRoot/$class.java"
    if($LASTEXITCODE){throw "javac $LASTEXITCODE"}
    if($Pursuit){
        $class='Pursuit'
        & "$($bin)javac" -proc:none -encoding UTF-8 -cp $cp -d . "$PSScriptRoot/Tracks.java" "$PSScriptRoot/Pursuit.java"
        if($LASTEXITCODE){throw "pursuit javac $LASTEXITCODE"}
    }
    $kind=if(!$Four){'reach'}elseif($TestJar){'four'}else{'unsupported'}
    $inputs=if($Reach){@($new,$zip,$kind)}elseif($Cooldown){@($new,$zip)}else{@()}
    & "$($bin)java" '-Dstdout.encoding=UTF-8' -cp $cp "io.github.jiaotianjian67.smallgame.$class" @inputs
    if($LASTEXITCODE){throw "java $LASTEXITCODE"}
    if($Pursuit -and $TestJar){
        Copy-Item $new ./packs -Force
        & "$($bin)javac" -proc:none -encoding UTF-8 -cp $cp -d . "$PSScriptRoot/Chase.java"
        if($LASTEXITCODE){throw "chase javac $LASTEXITCODE"}
        & "$($bin)java" -cp $cp io.github.jiaotianjian67.smallgame.Chase
        if($LASTEXITCODE){throw "chase java $LASTEXITCODE"}
    }
    if($Warning){
        Copy-Item $new ./packs -Force
        & "$($bin)javac" -proc:none -encoding UTF-8 -cp $cp -d . "$PSScriptRoot/Warning.java"
        if($LASTEXITCODE){throw "warning javac $LASTEXITCODE"}
        & "$($bin)java" -cp $cp io.github.jiaotianjian67.smallgame.Warning
        if($LASTEXITCODE){throw "warning java $LASTEXITCODE"}
    }
}finally{
    Pop-Location
    $resolved=(Resolve-Path -LiteralPath $work).Path
    if((Split-Path $resolved) -eq $PSScriptRoot -and (Split-Path $resolved -Leaf) -match '^positive-[a-f0-9]{32}$'){
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
}

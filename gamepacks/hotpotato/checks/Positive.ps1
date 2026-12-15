param([Parameter(Mandatory)][string]$CoreRoot)
$ErrorActionPreference='Stop'
$root=(Resolve-Path -LiteralPath $CoreRoot).Path
$dist="$root/dist/0.1.0-rc.14"
$jar="$dist/smallgame-0.1.0-rc.14.jar"
$zip="$PSScriptRoot/../releases/1.0.0/candidate-01/hotpotato.zip"
if((Get-FileHash $jar).Hash -ne '662CD48309A07DB47FF0326B1491F3CA85A57964F77F30B771D4EFCB6B97CCD8'){throw 'Unexpected JAR'}
if((Get-FileHash $zip).Hash -ne '06DDAB830D37649D232542FFE8DFB7C36415468C452925031BA9B936DC780ABD'){throw 'Unexpected ZIP'}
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
    & "$($bin)javac" -proc:none -encoding UTF-8 -cp $cp -d . "$PSScriptRoot/Positive.java"
    if($LASTEXITCODE){throw "javac $LASTEXITCODE"}
    & "$($bin)java" '-Dstdout.encoding=UTF-8' -cp $cp io.github.jiaotianjian67.smallgame.Positive
    if($LASTEXITCODE){throw "java $LASTEXITCODE"}
}finally{
    Pop-Location
    $resolved=(Resolve-Path -LiteralPath $work).Path
    if((Split-Path $resolved) -eq $PSScriptRoot -and (Split-Path $resolved -Leaf) -match '^positive-[a-f0-9]{32}$'){
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
}

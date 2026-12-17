param([Parameter(Mandatory)][string]$Core, [string]$Version='0.1.0-rc.39',
  [string]$Sha256='36a5b17d6c135a711944c180a63516c1fc9e61a909bc8d1f2b2e4e5177a8ff0a',
  [string]$JavaHome=$env:JAVA_HOME, [switch]$All)
$ErrorActionPreference='Stop'
$pack=(Resolve-Path "$PSScriptRoot/..").Path
$dist=(Resolve-Path "$Core/dist/$Version").Path
$jar="$dist/smallgame-$Version.jar"
if((Get-FileHash $jar).Hash -ne $Sha256){throw 'wrong core digest'}
$deps=(Get-Content "$Core/.local/server.cp" -Raw).Trim().Split(';') |
  Where-Object {$_ -like '*.jar' -and $_ -notmatch '[/\\]smallgame[^/\\]*\.jar$'}
$cp=(@($jar)+$deps) -join ';'
$dir=New-Item -ItemType Directory -Path "$pack/.local/$([guid]::NewGuid())"
Push-Location $dir.FullName
try {
  & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp $cp "$PSScriptRoot/CoreProbe.java"
  if($LASTEXITCODE){throw 'compile failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.CoreProbe $pack $dist
  if($LASTEXITCODE){throw 'probe failed'}
} finally {Pop-Location}
if($All){
  foreach($test in 'check','session','actions','rounds','batch'){
    & node "$PSScriptRoot/$test.mjs" "$($dir.FullName)/limits.json"
    if($LASTEXITCODE){throw "$test failed"}
  }
}

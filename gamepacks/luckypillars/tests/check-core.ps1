param([Parameter(Mandatory)][string]$Core, [string]$Version='0.1.0-rc.38',
  [string]$Sha256='b6fdd6cab4c007de32a669d211241ceae0831fe3f896b06b25b75ba6aea6d721',
  [string]$JavaHome=$env:JAVA_HOME)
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

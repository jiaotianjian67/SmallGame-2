param([Parameter(Mandatory)][string]$Core,[string]$JavaHome=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
$jar=(Resolve-Path "$Core/.local/checks/building-104/building-104.jar").Path
if((Get-FileHash $jar).Hash -ne '41C9B521D47BCE97553B31D7DCD4DEFF4D5144A7A1AF558357DF5C8F576BBC14'){
  throw 'unexpected #104 test JAR'
}
$pack=(Resolve-Path "$PSScriptRoot/..").Path
$dist=(Resolve-Path "$Core/dist/0.1.0-rc.41").Path
$deps=(Get-Content "$Core/.local/server.cp" -Raw).Trim().Split(';') |
  Where-Object {$_ -like '*.jar' -and $_ -notmatch '[/\\]smallgame[^/\\]*\.jar$'}
$cp=(@($jar)+$deps) -join ';'
$dir=New-Item -ItemType Directory -Path "$pack/.local/$([guid]::NewGuid())"
Push-Location $dir.FullName
try {
  foreach($name in 'islands','supply','foundation','supply-trace'){
    & node "$PSScriptRoot/$name.mjs"
    if($LASTEXITCODE){throw "$name failed"}
  }
  & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp $cp "$PSScriptRoot/CoreProbe.java" "$PSScriptRoot/IslandProbe.java" "$PSScriptRoot/FoundationProbe.java" "$PSScriptRoot/SupplyProbe.java" "$PSScriptRoot/ClockProbe.java" "$PSScriptRoot/BuildProbe.java"
  if($LASTEXITCODE){throw 'compile failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.IslandProbe $pack $dist
  if($LASTEXITCODE){throw 'island test failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.SupplyProbe
  if($LASTEXITCODE){throw 'storage replay failed'}
} finally {Pop-Location}

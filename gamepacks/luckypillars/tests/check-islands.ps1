param([Parameter(Mandatory)][string]$Core,[string]$JavaHome=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
$jar=(Resolve-Path "$Core/.local/checks/islands-101/islands-101.jar").Path
if((Get-FileHash $jar).Hash -ne 'CD7E4BAA615FB08ABB7B053E7345F2FBE42DF70A5AEE0A89C7173E7099F7B1F0'){
  throw 'unexpected #101 test JAR'
}
$pack=(Resolve-Path "$PSScriptRoot/..").Path
$dist=(Resolve-Path "$Core/dist/0.1.0-rc.40").Path
$deps=(Get-Content "$Core/.local/server.cp" -Raw).Trim().Split(';') |
  Where-Object {$_ -like '*.jar' -and $_ -notmatch '[/\\]smallgame[^/\\]*\.jar$'}
$cp=(@($jar)+$deps) -join ';'
$dir=New-Item -ItemType Directory -Path "$pack/.local/$([guid]::NewGuid())"
Push-Location $dir.FullName
try {
  foreach($name in 'islands','foundation','supply-trace'){
    & node "$PSScriptRoot/$name.mjs"
    if($LASTEXITCODE){throw "$name failed"}
  }
  & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp $cp "$PSScriptRoot/CoreProbe.java" "$PSScriptRoot/IslandProbe.java" "$PSScriptRoot/FoundationProbe.java" "$PSScriptRoot/SupplyProbe.java"
  if($LASTEXITCODE){throw 'compile failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.IslandProbe $pack $dist
  if($LASTEXITCODE){throw 'island test failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.SupplyProbe
  if($LASTEXITCODE){throw 'storage replay failed'}
} finally {Pop-Location}

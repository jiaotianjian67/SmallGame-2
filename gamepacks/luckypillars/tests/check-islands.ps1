param([Parameter(Mandatory)][string]$Core,[string]$JavaHome=$env:JAVA_HOME,[switch]$Candidate)
$ErrorActionPreference='Stop'
$jar=(Resolve-Path "$Core/.local/checks/relic-107/relic-107.jar").Path
if((Get-FileHash $jar).Hash -ne 'A09AE9A36E2E22C510063841539DE88180F8C5B93377214B0DA26E35035938AF'){
  throw 'unexpected relic test JAR'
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
  & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp $cp "$PSScriptRoot/CoreProbe.java" "$PSScriptRoot/IslandProbe.java" "$PSScriptRoot/FoundationProbe.java" "$PSScriptRoot/SupplyProbe.java" "$PSScriptRoot/ClockProbe.java" "$PSScriptRoot/BuildProbe.java" "$PSScriptRoot/SurvivalProbe.java" "$PSScriptRoot/RewardProbe.java" "$PSScriptRoot/ViewProbe.java" "$PSScriptRoot/ActionProbe.java"
  if($LASTEXITCODE){throw 'compile failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.IslandProbe $pack $dist
  if($LASTEXITCODE){throw 'island test failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.SupplyProbe
  if($LASTEXITCODE){throw 'storage replay failed'}
  $matrix=git -C $Core show 54254fb8fb9a7d986a0b680b7e07d5b238b607e0:scripts/ReadyMatrix.java
  if($LASTEXITCODE){throw 'pinned matrix source unavailable'}
  $matrix | Set-Content -Encoding utf8NoBOM ReadyMatrix.java
  & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp $cp ReadyMatrix.java
  if($LASTEXITCODE){throw 'matrix compilation failed'}
  $fixture=New-Item -ItemType Directory -Path 'fixture/packs'
  Get-ChildItem -LiteralPath $dist -Filter '*.zip' -File | Copy-Item -Destination $fixture.FullName
  foreach($count in 6,7){
    if($count -eq 7){Copy-Item -LiteralPath 'verified.zip' -Destination "$($fixture.FullName)/luckypillars.zip"}
    & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.ReadyMatrix $count
    if($LASTEXITCODE){throw "ready matrix $count failed"}
  }
  if($Candidate){
    $dest=Join-Path $pack 'releases/1.0.0/candidate-01'
    if(Test-Path -LiteralPath $dest){throw 'candidate-01 already exists'}
    $null=New-Item -ItemType Directory -Path $dest
    $zip=Join-Path $dest 'luckypillars.zip'
    [IO.File]::Copy((Resolve-Path 'verified.zip').Path,$zip,$false)
    $digest=(Get-FileHash -LiteralPath $zip).Hash.ToLowerInvariant()
    [IO.File]::WriteAllText((Join-Path $dest 'SHA256SUMS.txt'),"$digest  luckypillars.zip`n")
    Write-Output $digest
  }
} finally {Pop-Location}

param([Parameter(Mandatory)][string]$Core,[string]$JavaHome=$env:JAVA_HOME,[switch]$Candidate)
$ErrorActionPreference='Stop'
$jar=(Resolve-Path "$Core/.local/checks/materials-104/materials-104.jar").Path
if((Get-FileHash $jar).Hash -ne '480523E4620F8379B76894F9CEE89EDC5D88C3BA064A4ABBBEB3BC82164AF6D9'){
  throw 'unexpected materials test JAR'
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
  & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp $cp "$PSScriptRoot/CoreProbe.java" "$PSScriptRoot/IslandProbe.java" "$PSScriptRoot/FoundationProbe.java" "$PSScriptRoot/SupplyProbe.java" "$PSScriptRoot/ClockProbe.java" "$PSScriptRoot/BuildProbe.java" "$PSScriptRoot/SurvivalProbe.java" "$PSScriptRoot/RewardProbe.java" "$PSScriptRoot/ViewProbe.java"
  if($LASTEXITCODE){throw 'compile failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.IslandProbe $pack $dist
  if($LASTEXITCODE){throw 'island test failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.SupplyProbe
  if($LASTEXITCODE){throw 'storage replay failed'}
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

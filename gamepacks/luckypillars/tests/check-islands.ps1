param([Parameter(Mandatory)][string]$Core,[string]$JavaHome=$env:JAVA_HOME,[switch]$Candidate,[switch]$Preview6,[switch]$Rc5,[string]$Dev103,[string]$Dev101,[string]$Dev106,[string]$Dev98)
$ErrorActionPreference='Stop'
$scheduledWater=$false
$probeArgs=@()
if($Preview6 -and $Rc5){throw 'select one baseline'}
$revisionArgs=@('legacy')
if($Candidate -and !$Dev98){throw '1.0.1 requires the event baseline'}
if($Dev98){
  if($Dev106 -or $Dev101 -or $Dev103 -or $Preview6 -or $Rc5){throw 'select one baseline'}
  $jar=(Resolve-Path -LiteralPath $Dev98).Path
  $scheduledWater=(Get-FileHash $jar).Hash -eq '174A3AB3F003FC2E54E99487164586376BFC7B63CFCA73771B789EB19717E786'
  if(!$scheduledWater -and (Get-FileHash $jar).Hash -notin @('88867DBC62F22E75DB32B34323019A82DC8ED2B7E63AA36650067F55C41C550C','DCC52B2214F704CC14D3A25E790E81408C65D50CD64F023DEE46997294BCD0A3','BD0F71426E742E45F7BC5647DDBA9E6CA7178FFE1EE82F437B7851C06D8858A3')){throw 'unexpected #98 JAR'}
  $revisionArgs=@('pillars')
} elseif($Dev106){
  if($Dev101 -or $Dev103 -or $Preview6 -or $Rc5 -or $Candidate){throw 'dev106 is for isolated verification only'}
  $jar=(Resolve-Path -LiteralPath $Dev106).Path
  if((Get-FileHash $jar).Hash -ne '15BD721A5BA1A684DC0EEDD23BEF278EA07E350883A8123EAFE150FA067115E2'){throw 'unexpected #106 JAR'}
  $revisionArgs=@('pillars')
} elseif($Dev101){
  if($Dev103 -or $Preview6 -or $Rc5 -or $Candidate){throw 'dev101 is for isolated verification only'}
  $jar=(Resolve-Path -LiteralPath $Dev101).Path
  if((Get-FileHash $jar).Hash -ne '276CD6D1E7C1101620D47C01812302A00AAC9B0ED24A627915EA39FB05FD8891'){throw 'unexpected #101 JAR'}
  $revisionArgs=@('pillars')
} elseif($Dev103){
  if($Preview6 -or $Rc5 -or $Candidate){throw 'dev103 is for isolated verification only'}
  $jar=(Resolve-Path -LiteralPath $Dev103).Path
  if((Get-FileHash $jar).Hash -ne '0824B41EBC22469350E14C3102E5DA286759AB7AE61EF8D7B0351AF2A5D6BEFF'){throw 'unexpected #103 JAR'}
  $revisionArgs=@('single')
} elseif($Preview6){
  $jar=(Resolve-Path "$Core/.local/preview6/102.jar").Path
  if((Get-FileHash $jar).Hash -ne '22CE844C06955AADC3B2236AD379643D7D940D6110EF3A60B5ADF19F0729F3B1'){throw 'unexpected preview JAR'}
} elseif($Rc5){
  $probeArgs=@('rc5')
  $jar=(Resolve-Path "$Core/dist/0.2.0-rc.5/smallgame-0.2.0-rc.5.jar").Path
  if((Get-FileHash $jar).Hash -ne 'B2238DBBC46B9CEA43764307D05A90AEE0C927D991B57BB3064F0CF4B5026D30'){
    throw 'unexpected rc.5 JAR'
  }
} else {
  $jar=(Resolve-Path "$Core/dist/0.2.0-rc.6/smallgame-0.2.0-rc.6.jar").Path
  if((Get-FileHash $jar).Hash -ne '00BC348B3380D873E43D6CBED43C21256375F444A598713B1107AE689242C0BA'){throw 'unexpected rc.6 JAR'}
}
$pack=(Resolve-Path "$PSScriptRoot/..").Path
$dist=(Resolve-Path "$Core/dist/0.1.0-rc.41").Path
$deps=(Get-Content "$Core/.local/server.cp" -Raw).Trim().Split(';') |
  Where-Object {$_ -like '*.jar' -and $_ -notmatch '[/\\]smallgame[^/\\]*\.jar$'}
$cp=(@($jar)+$deps) -join ';'
$dir=New-Item -ItemType Directory -Path "$pack/.local/$([guid]::NewGuid())"
Push-Location $dir.FullName
try {
  foreach($name in 'islands','supply','foundation','supply-trace','frontier','revision','source'){
    & node "$PSScriptRoot/$name.mjs"
    if($LASTEXITCODE){throw "$name failed"}
  }
  & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp $cp "$PSScriptRoot/CoreProbe.java" "$PSScriptRoot/IslandProbe.java" "$PSScriptRoot/FoundationProbe.java" "$PSScriptRoot/SupplyProbe.java" "$PSScriptRoot/ClockProbe.java" "$PSScriptRoot/BuildProbe.java" "$PSScriptRoot/SurvivalProbe.java" "$PSScriptRoot/RewardProbe.java" "$PSScriptRoot/ViewProbe.java" "$PSScriptRoot/ActionProbe.java" "$PSScriptRoot/GrantPlacementProbe.java" "$PSScriptRoot/RevisionProbe.java" "$PSScriptRoot/PillarProbe.java"
  if($LASTEXITCODE){throw 'compile failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.GrantPlacementProbe @probeArgs
  if($LASTEXITCODE){throw 'grant/placement failed'}
  & "$JavaHome/bin/java.exe" -ea "-DscheduledWater=$scheduledWater" -cp ".;$cp" io.github.jiaotianjian67.smallgame.IslandProbe $pack $dist
  if($LASTEXITCODE){throw 'island test failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.SupplyProbe
  if($LASTEXITCODE){throw 'storage replay failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.RevisionProbe @revisionArgs
  if($LASTEXITCODE){throw 'revision test failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.PillarProbe @revisionArgs
  if($LASTEXITCODE){throw 'pillar test failed'}
  if($Dev106 -or $Dev98){
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp ".;$cp" "$PSScriptRoot/LavaProbe.java"
    if($LASTEXITCODE){throw 'lava probe compilation failed'}
    & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.LavaProbe
    if($LASTEXITCODE){throw 'lava test failed'}
  }
  if($Dev98){
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp ".;$cp" "$PSScriptRoot/EventProbe.java"
    if($LASTEXITCODE){throw 'event probe compilation failed'}
    & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.EventProbe $pack
    if($LASTEXITCODE){throw 'event test failed'}
  }
  $matrixRef=if($scheduledWater){'a0a99c34d0ee2fed1e6a481edecc42f8c1936e46'}else{'54254fb8fb9a7d986a0b680b7e07d5b238b607e0'}
  $matrix=git -C $Core show "${matrixRef}:scripts/ReadyMatrix.java"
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
  if(!$Preview6 -and !$Rc5){
    if(!$scheduledWater){$matrix=git -C $Core show 47a0c6583fe57b8a32e52b319f4de4b70e5497d9:scripts/ReadyMatrix.java}
    if($LASTEXITCODE){throw 'rc.6 matrix source unavailable'}
    $matrix | Set-Content -Encoding utf8NoBOM ReadyMatrix.java
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp $cp ReadyMatrix.java
    if($LASTEXITCODE){throw 'rc.6 matrix compilation failed'}
    $current=New-Item -ItemType Directory -Path 'current/fixture/packs'
    Get-ChildItem -LiteralPath "$Core/dist/0.2.0-rc.6" -Filter '*.zip' -File | Copy-Item -Destination $current.FullName
    if((Get-FileHash "$current/luckypillars.zip").Hash -ne (Get-FileHash 'verified.zip').Hash){
      throw 'rc.6 archived pack differs'
    }
    if($Dev98){Copy-Item -LiteralPath 'verified101.zip' -Destination "$current/luckypillars.zip"}
    Push-Location current
    try {
      & "$JavaHome/bin/java.exe" -ea -cp "..;$cp" io.github.jiaotianjian67.smallgame.ReadyMatrix 10
      if($LASTEXITCODE){throw 'rc.6 ready matrix failed'}
    } finally {Pop-Location}
  }
  if($scheduledWater){
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp $cp "$PSScriptRoot/WaterTimingProbe.java"
    if($LASTEXITCODE){throw 'water timing probe compilation failed'}
    & "$JavaHome/bin/java.exe" -ea -cp ".;$cp" io.github.jiaotianjian67.smallgame.WaterTimingProbe
    if($LASTEXITCODE){throw 'water timing probe failed'}
    $release=New-Item -ItemType Directory -Path 'release/fixture/packs'
    Get-ChildItem -LiteralPath "$Core/dist/0.2.0-rc.17" -Filter '*.zip' -File | Copy-Item -Destination $release.FullName
    if((Get-FileHash "$release/luckypillars.zip").Hash -ne (Get-FileHash 'verified101.zip').Hash){
      throw 'rc.17 archived pack differs'
    }
    Push-Location release
    try {
      & "$JavaHome/bin/java.exe" -ea -cp "..;$cp" io.github.jiaotianjian67.smallgame.ReadyMatrix 10
      if($LASTEXITCODE){throw 'rc.17 ready matrix failed'}
    } finally {Pop-Location}
  }
  if($Candidate){
    $dest=Join-Path $pack 'releases/1.0.1/candidate-01'
    if(Test-Path -LiteralPath $dest){throw 'candidate-01 already exists'}
    $null=New-Item -ItemType Directory -Path $dest
    $zip=Join-Path $dest 'luckypillars.zip'
    [IO.File]::Copy((Resolve-Path 'verified101.zip').Path,$zip,$false)
    $digest=(Get-FileHash -LiteralPath $zip).Hash.ToLowerInvariant()
    [IO.File]::WriteAllText((Join-Path $dest 'SHA256SUMS.txt'),"$digest  luckypillars.zip`n")
    Write-Output $digest
  }
} finally {Pop-Location}

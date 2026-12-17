param([Parameter(Mandatory)][string]$Core,[string]$JavaHome=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
$jar=(Resolve-Path "$Core/.local/checks/101-102/foundation-test.jar").Path
if((Get-FileHash $jar).Hash -ne 'EDCC6AA59C73EDE6A27A54B02D2473C2CF9DCBA301AFF97E0DEFADDA737AC07F'){
  throw 'Expected foundation-test.jar from e884d0320e00ad7c796385a932aa341a10e08c95'
}
$dir=New-Item -ItemType Directory -Path "$PSScriptRoot/../.local/$([guid]::NewGuid())"
Push-Location $dir.FullName
try {
  & node "$PSScriptRoot/foundation.mjs"
  if($LASTEXITCODE){throw 'vector export failed'}
  $pkg='io.github.jiaotianjian67.smallgame'
  & "$JavaHome/bin/java.exe" -ea -cp $jar "$pkg.MatchFoundationCheck" centers.txt
  if($LASTEXITCODE){throw 'foundation suite failed'}
  & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp $jar "$PSScriptRoot/FoundationProbe.java"
  if($LASTEXITCODE){throw 'probe compilation failed'}
  & "$JavaHome/bin/java.exe" -ea -cp ".;$jar" "$pkg.FoundationProbe"
  if($LASTEXITCODE){throw 'parity failed'}
} finally {Pop-Location}

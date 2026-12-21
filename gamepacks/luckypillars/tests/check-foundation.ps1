param([Parameter(Mandatory)][string]$Core,[string]$JavaHome=$env:JAVA_HOME,[switch]$Legacy)
$ErrorActionPreference='Stop'
$name=if($Legacy){'foundation-test'}else{'foundation-batch'}
$jar=(Resolve-Path "$Core/.local/checks/101-102/$name.jar").Path
$hash=if(!$Legacy){'FA4B092E7239C3F3D5CA1E2A7F170B24721AA636CE1A9D37EC602625D28F176F'}else{'EDCC6AA59C73EDE6A27A54B02D2473C2CF9DCBA301AFF97E0DEFADDA737AC07F'}
if((Get-FileHash $jar).Hash -ne $hash){
  throw "unexpected digest for $name.jar"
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
  if(!$Legacy){
    & node "$PSScriptRoot/batch.mjs" --export
    if($LASTEXITCODE){throw 'batch vectors failed'}
    & "$JavaHome/bin/javac.exe" -encoding UTF-8 -proc:none -d . -cp ".;$jar" "$PSScriptRoot/BatchProbe.java"
    if($LASTEXITCODE){throw 'batch compilation failed'}
    & "$JavaHome/bin/java.exe" -ea -cp ".;$jar" "$pkg.BatchProbe"
    if($LASTEXITCODE){throw 'batch parity failed'}
  }
} finally {Pop-Location}

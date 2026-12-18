param(
  [Parameter(Mandatory)][string]$Jar,
  [Parameter(Mandatory)][string]$Gson,
  [Parameter(Mandatory)][string]$Dist43,
  [Parameter(Mandatory)][string]$JavaHome
)
$ErrorActionPreference='Stop'
$Jar=(Resolve-Path $Jar).Path
$Gson=(Resolve-Path $Gson).Path
$Dist43=(Resolve-Path $Dist43).Path
$JavaHome=(Resolve-Path $JavaHome).Path
if((Get-FileHash $Jar).Hash -ne 'A0C49A94948DD53A5C68B97CE25913ED025D28F0FE51037EED8AAEA54EEA3860'){throw '需要已核准 dev.3 0910de8'}
Push-Location (Split-Path $PSScriptRoot)
try {
    $out=Join-Path $PSScriptRoot ('build/tmp-'+[guid]::NewGuid().ToString('N'))
    $zip='releases/1.0.0/candidate-01/dropzone.zip'
    $pkg='io.github.jiaotianjian67.smallgame.PackCheck'
    $null=New-Item -Path "$out/old" -ItemType Directory -Force
    & "$JavaHome/bin/javac.exe" -cp "$Jar;$Gson" -d $out tests/PackCheck.java
    if($LASTEXITCODE){throw '编译失败'}
    & "$JavaHome/bin/java.exe" -ea -cp "$Jar;$Gson;$out" $pkg $out $Dist43 $zip
    if($LASTEXITCODE){throw 'dev.3 验证失败'}
    & "$JavaHome/bin/java.exe" -ea -cp "$Dist43/smallgame-0.1.0-rc.43.jar;$Gson;$out" $pkg "$out/old" $Dist43 $zip reject
    if($LASTEXITCODE){throw '旧版拒载验证失败'}
} finally { Pop-Location }

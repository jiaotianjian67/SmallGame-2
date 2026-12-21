param(
  [string]$PreviousJar,
  [Parameter(Mandatory)][string]$Jar,
  [Parameter(Mandatory)][string]$Gson,
  [Parameter(Mandatory)][string]$Dist43,
  [Parameter(Mandatory)][string]$JavaHome
)
$ErrorActionPreference='Stop'
if($PreviousJar){$PreviousJar=(Resolve-Path $PreviousJar).Path}
$Jar=(Resolve-Path $Jar).Path
$Gson=(Resolve-Path $Gson).Path
$Dist43=(Resolve-Path $Dist43).Path
$JavaHome=(Resolve-Path $JavaHome).Path
if((Get-FileHash $Jar).Hash -ne 'A984BD00E294DAF6703D3C4AAC41CBF2F5FE29EDBD6F4A5B698A84F59F1E3907'){throw '需要已核准 dev.3 775090e'}
Push-Location (Split-Path $PSScriptRoot)
try {
    $out=Join-Path $PSScriptRoot ('build/tmp-'+[guid]::NewGuid().ToString('N'))
    $zip='releases/1.0.0/candidate-02/dropzone.zip'
    $pkg='io.github.jiaotianjian67.smallgame.PackCheck'
    $null=New-Item -Path "$out/old" -ItemType Directory -Force
    & "$JavaHome/bin/javac.exe" -cp "$Jar;$Gson" -d $out tests/PackCheck.java
    if($LASTEXITCODE){throw '编译失败'}
    & "$JavaHome/bin/java.exe" -ea -cp "$Jar;$Gson;$out" $pkg $out $Dist43 $zip releases/1.0.0/candidate-01/dropzone.zip
    if($LASTEXITCODE){throw 'dev.3 验证失败'}
    & "$JavaHome/bin/java.exe" -ea -cp "$Dist43/smallgame-0.1.0-rc.43.jar;$Gson;$out" $pkg "$out/old" $Dist43 $zip reject
    if($LASTEXITCODE){throw '旧版拒载验证失败'}
    if($PreviousJar){
        if((Get-FileHash $PreviousJar).Hash -ne 'FBA0984D4EB4E9C956AECFCD07B046A3735658BD6B48E6830B453F26D3A3735C'){throw '需要已核准 dev.3 926ab2a'}
        $null=New-Item -Path "$out/previous" -ItemType Directory
        & "$JavaHome/bin/java.exe" -ea -cp "$PreviousJar;$Gson;$out" $pkg "$out/previous" $Dist43 $zip releases/1.0.0/candidate-01/dropzone.zip fallback
        if($LASTEXITCODE){throw '前一构建保留 01 失败'}
    }
} finally { Pop-Location }

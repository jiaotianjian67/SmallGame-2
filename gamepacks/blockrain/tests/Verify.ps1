param(
    [Parameter(Mandatory)][string]$Core,
    [Parameter(Mandatory)][string]$Dependencies,
    [Parameter(Mandatory)][string]$Jdk,
    [string]$PackageDir='releases/1.0.0/candidate-01'
)
$ErrorActionPreference='Stop'
$jar=(Resolve-Path $Core).Path
$libs=((Get-Content $Dependencies -Raw).Trim() -split ';' | Where-Object {
    $_ -match '\.jar$' -and (Split-Path $_ -Leaf) -notmatch '^smallgame-'
}) -join ';'
$jdkPath=(Resolve-Path $Jdk).Path
Push-Location (Join-Path $PSScriptRoot '..')
try{
    $zip=Join-Path $PackageDir 'blockrain.zip'
    $hash=(Get-FileHash $zip).Hash.ToLowerInvariant()
    if((Get-Content (Join-Path $PackageDir SHA256SUMS.txt) -Raw).Trim() -cne "$hash  blockrain.zip"){throw 'ZIP SHA mismatch'}
    $classes=Join-Path $PSScriptRoot ('classes-'+[guid]::NewGuid().ToString('N'))
    try{
        & "$jdkPath/bin/javac.exe" -proc:none -encoding UTF-8 -cp "$jar;$libs" -d $classes tests/Check.java
        if($LASTEXITCODE){throw 'compile failed'}
        & "$jdkPath/bin/java.exe" -ea -cp "$classes;$jar;$libs" io.github.jiaotianjian67.smallgame.Check $zip
        if($LASTEXITCODE){throw 'test failed'}
    }finally{
        if((Test-Path $classes) -and (Resolve-Path $classes).Path -eq $classes){
            Remove-Item -LiteralPath $classes -Recurse -Force
        }
    }
}finally{Pop-Location}

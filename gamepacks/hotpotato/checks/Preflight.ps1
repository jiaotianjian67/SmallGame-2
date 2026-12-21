param([Parameter(Mandatory)][string]$CoreRoot,[ValidateSet("10","11","13")][string]$RC="11")
$ErrorActionPreference='Stop'
$root=(Resolve-Path -LiteralPath $CoreRoot).Path
$dist=Join-Path $root "dist/0.1.0-rc.$RC"
$jar=Join-Path $dist "smallgame-0.1.0-rc.$RC.jar"
$expected=if($RC -eq '13'){'B0F4D7D1A38D55FF88FC8B59D39B2594D825F04836CE05430F0349097C2D47D0'}elseif($RC -eq '11'){'6E9BD8C42FA059A11B4073A2F4A4CD433E67EAA7C22BE2D760D9A4C5E9547F4C'}else{'9566F92E27D79D6B9D29679B7D1FEC4939530F74728430B88C906C31A2614D1F'}
if((Get-FileHash -LiteralPath $jar).Hash -ne $expected){throw "rc.$RC digest mismatch"}
Write-Output "rc.$RC $expected"
$deps=(Get-Content -LiteralPath (Join-Path $root '.local/server.cp') -Raw).Trim().Split([IO.Path]::PathSeparator) |
    Where-Object { $_ -match '\.jar$' -and $_ -notmatch '[\\/]smallgame[^\\/]*\.jar$' }
$java=if($env:JAVA_HOME){Join-Path $env:JAVA_HOME 'bin/java'}else{'java'}
Push-Location "$PSScriptRoot/.."
try {
    & $java '-Dfile.encoding=UTF-8' '-Dstdout.encoding=UTF-8' -cp ((@($jar)+$deps) -join [IO.Path]::PathSeparator) checks/Preflight.java $dist
    if($LASTEXITCODE -ne 0){throw "Preflight failed ($LASTEXITCODE)"}
}finally{Pop-Location}

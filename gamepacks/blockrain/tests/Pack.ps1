param([Parameter(Mandatory)][string]$Destination)
$ErrorActionPreference='Stop'
$src=Join-Path $PSScriptRoot '../src'
$names='manifest.json','arena.json','rules.json','views.json'
if(Compare-Object $names (Get-ChildItem $src -Force -Name) -CaseSensitive){throw 'Unexpected source files'}
New-Item -ItemType Directory -Path $Destination -ErrorAction Stop | Out-Null
$path=Join-Path (Resolve-Path $Destination).Path 'blockrain.zip'
$out=[IO.Compression.ZipFile]::Open($path,'Create')
try{
  foreach($name in $names){
    $json=[IO.File]::ReadAllText((Join-Path $src $name)).Replace("`r`n","`n")
    $null=ConvertFrom-Json $json
    $entry=$out.CreateEntry($name)
    $entry.LastWriteTime=[DateTimeOffset]'2026-12-16T00:00:00Z'
    $stream=$entry.Open()
    try{$stream.Write([Text.Encoding]::UTF8.GetBytes($json))}finally{$stream.Dispose()}
  }
}finally{$out.Dispose()}
$sum=(Get-FileHash -LiteralPath $path).Hash.ToLowerInvariant()+'  blockrain.zip'
Set-Content (Join-Path $Destination SHA256SUMS.txt) $sum -Encoding ascii
$sum

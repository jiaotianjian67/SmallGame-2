param([Parameter(Mandatory)][ValidatePattern('^candidate-[0-9]{2}$')][string]$Candidate)
$ErrorActionPreference='Stop'
$base=Split-Path $PSScriptRoot
$version=(Get-Content "$base/src/manifest.json" -Raw | ConvertFrom-Json).version
if($version -cnotmatch '^[0-9]+\.[0-9]+\.[0-9]+$'){throw '玩法版本非法'}
$dest=Join-Path $base "releases/$version/$Candidate"
if(Test-Path $dest){throw '候选目录已存在，禁止覆盖'}
$buffer=[IO.MemoryStream]::new()
$zip=[IO.Compression.ZipArchive]::new($buffer,'Create',$true)
try {
    foreach($part in 'manifest','arena','rules','views'){
        $raw=[IO.File]::ReadAllText("$base/src/$part.json").Replace("`r`n","`n")
        $null=ConvertFrom-Json -InputObject $raw
        $entry=$zip.CreateEntry("$part.json",[IO.Compression.CompressionLevel]::NoCompression)
        $entry.LastWriteTime=[DateTimeOffset]'2000-01-01T00:00:00Z'
        $stream=$entry.Open()
        try { $stream.Write([Text.Encoding]::UTF8.GetBytes($raw)) } finally { $stream.Dispose() }
    }
} finally { $zip.Dispose() }
$null=New-Item -ItemType Directory -Path $dest -Force
$file=[IO.File]::Open("$dest/dropzone.zip",'CreateNew')
try { $buffer.WriteTo($file) } finally { $file.Dispose(); $buffer.Dispose() }
$hash=(Get-FileHash "$dest/dropzone.zip").Hash.ToLowerInvariant()
"$hash  dropzone.zip" | Set-Content "$dest/SHA256SUMS.txt" -Encoding ascii
$hash

param([string]$Output='build/packs')
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$out = New-Item -ItemType Directory -Path $Output -Force
foreach ($name in 'TNTRun','ColorParty') {
  $source = Join-Path $PSScriptRoot "../examples/$name"
  $dest = Join-Path $out.FullName "$name.zip"
  $tmp = "$dest.$([guid]::NewGuid()).tmp"
  $zip = [IO.Compression.ZipFile]::Open($tmp,[IO.Compression.ZipArchiveMode]::Create)
  try {
    foreach ($file in 'manifest.json','arena.json','rules.json','views.json') {
      $entry = $zip.CreateEntry($file)
      $entry.LastWriteTime = [DateTimeOffset]::new(2000,1,1,0,0,0,[TimeSpan]::Zero)
      $stream = $entry.Open()
      try {
        $bytes = [IO.File]::ReadAllBytes((Join-Path $source $file))
        $stream.Write($bytes,0,$bytes.Length)
      } finally { $stream.Dispose() }
    }
  } finally { $zip.Dispose() }
  Move-Item -LiteralPath $tmp -Destination $dest -Force
  Get-FileHash -LiteralPath $dest
}

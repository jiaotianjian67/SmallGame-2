# PowerShell 7，使用 LF 归一化源码，固定压缩包顺序及时间。只创建新版本。
param([ValidateRange(1,99)][int]$Candidate)
$ErrorActionPreference = 'Stop'
$base = Split-Path $PSScriptRoot
$src = Join-Path $base 'src'
$names = 'arena.json','manifest.json','rules.json','views.json'
$files = Get-ChildItem -LiteralPath $src -Force
if (Compare-Object $names $files.Name -CaseSensitive) { throw '源文件集合不正确' }
$data = @{}
$utf8 = [Text.UTF8Encoding]::new($false,$true)
foreach ($name in $names) {
    $content = $utf8.GetString([IO.File]::ReadAllBytes((Join-Path $src $name))).Replace("`r`n","`n")
    if ($content.StartsWith([string][char]0xfeff,[StringComparison]::Ordinal)) { throw "禁止 BOM $name" }
    $null = ConvertFrom-Json -InputObject $content
    $data[$name] = $utf8.GetBytes($content)
}
$m = ConvertFrom-Json -InputObject $utf8.GetString($data['manifest.json'])
if ($m.id -cne 'snowfight' -or $m.version -cnotmatch '^[0-9]+\.[0-9]+\.[0-9]+$') { throw '清单错误' }
$out = Join-Path $base "releases/$($m.version)"
if ($PSBoundParameters.ContainsKey('Candidate')) {
    $out = Join-Path $out ('candidate-{0:D2}' -f $Candidate)
}
if (Test-Path -LiteralPath $out) { throw '禁止覆盖既有版本' }
$null = New-Item -ItemType Directory -Path $out
$path = Join-Path $out 'snowfight.zip'
$zip = [IO.Compression.ZipFile]::Open($path,[IO.Compression.ZipArchiveMode]::Create)
try {
    foreach ($name in $names) {
        $entry = $zip.CreateEntry($name,[IO.Compression.CompressionLevel]::NoCompression)
        $entry.LastWriteTime = [DateTimeOffset]::new(2000,1,1,0,0,0,[TimeSpan]::Zero)
        $stream = $entry.Open()
        try { $stream.Write($data[$name],0,$data[$name].Length) } finally { $stream.Dispose() }
    }
} finally { $zip.Dispose() }
$hash = (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash
[IO.File]::WriteAllText((Join-Path $out 'SHA256SUMS.txt'),"$hash  snowfight.zip`n",$utf8)
Write-Output "$hash  $path"

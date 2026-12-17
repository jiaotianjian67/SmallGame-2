param([ValidatePattern('^candidate-[0-9]{2}$')][string]$Candidate='candidate-02')
$ErrorActionPreference='Stop'
$base=Split-Path $PSScriptRoot
& node "$PSScriptRoot/expectations.mjs"
if($LASTEXITCODE -ne 0){throw 'Invalid source'}
$utf8=[Text.UTF8Encoding]::new($false,$true)
$memory=[IO.MemoryStream]::new()
$zip=[IO.Compression.ZipArchive]::new($memory,'Create',$true)
$entries=@{}
try {
    foreach($name in 'arena.json','manifest.json','rules.json','views.json'){
        $bytes=[IO.File]::ReadAllBytes("$base/src/$name")
        $json=$utf8.GetString($bytes)
        if($bytes.Length -gt 32768 -or $json[0] -eq [char]0xfeff -or $json.Contains([char]13)){throw "Expected UTF-8 LF, <=32KiB: $name"}
        $entries[$name]=$bytes
        $entry=$zip.CreateEntry($name,[IO.Compression.CompressionLevel]::NoCompression)
        $entry.LastWriteTime=[datetimeoffset]::new(2000,1,1,0,0,0,[timespan]::Zero)
        $stream=$entry.Open()
        try {$stream.Write($bytes,0,$bytes.Length)} finally {$stream.Dispose()}
    }
}finally{$zip.Dispose()}
$data=$memory.ToArray()
$memory.Position=0
$read=[IO.Compression.ZipArchive]::new($memory,'Read')
try {
    if($data.Length -gt 131072 -or $read.Entries.Count -ne 4){throw 'Archive limits'}
    foreach($entry in $read.Entries){
        $stream=$entry.Open()
        $buf=[IO.MemoryStream]::new()
        try {
            $stream.CopyTo($buf)
            if(![Linq.Enumerable]::SequenceEqual[byte]($buf.ToArray(),$entries[$entry.FullName])){throw $entry.FullName}
            $entries.Remove($entry.FullName)
        }finally{$stream.Dispose();$buf.Dispose()}
    }
    if($entries.Count){throw 'Missing entry'}
}finally{$read.Dispose()}
$dir="$base/releases/1.1.1/$Candidate"
[void][IO.Directory]::CreateDirectory($dir)
function Save-Immutable([string]$Path,[byte[]]$Bytes){
    if([IO.File]::Exists($Path)){
        if(![Linq.Enumerable]::SequenceEqual[byte]([IO.File]::ReadAllBytes($Path),$Bytes)){throw "Candidate already differs: $Path"}
        return
    }
    $out=[IO.File]::Open($Path,'CreateNew')
    try {$out.Write($Bytes,0,$Bytes.Length)} finally {$out.Dispose()}
}
$digest=[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($data))
Save-Immutable "$dir/hotpotato.zip" $data
Save-Immutable "$dir/SHA256SUMS.txt" ($utf8.GetBytes("$digest  hotpotato.zip"+[char]10))
Write-Output "$digest  $dir/hotpotato.zip"

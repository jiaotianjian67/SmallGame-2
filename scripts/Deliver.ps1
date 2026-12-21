#requires -Version 7.2
# 只读取已验收的版本目录，禁止从运行服或工作树收集远程包内容。
[CmdletBinding()]
param([switch]$PackageOnly,[switch]$FullInstall,[string]$MapBaseline,[string]$PrebuiltSource,[string[]]$ChangedMaps)
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
Set-Location "$PSScriptRoot/.."
function Digest([string]$Path){ (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash.ToLowerInvariant() }
function Read-Entry($Zip,[string]$Name){
    $item=$Zip.GetEntry($Name)
    if(!$item -or $item.Length -gt 1048576){throw "无效清单 $Name"}
    $reader=[IO.StreamReader]::new($item.Open())
    try { $reader.ReadToEnd() | ConvertFrom-Json } finally { $reader.Dispose() }
}
function Entry-Hash($Entry){
    $stream=$Entry.Open()
    try { [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($stream)).ToLowerInvariant() }
    finally { $stream.Dispose() }
}
function Check-Archive($File,$Expected){
    $zip=[IO.Compression.ZipFile]::OpenRead($File)
    try {
        $seen=@{}
        foreach($entry in $zip.Entries){
            $key=$entry.FullName
            if($seen.ContainsKey($key) -or !$Expected.Contains($key) -or (Entry-Hash $entry) -ne $Expected[$key]){
                throw "更新包内文件不符 $key"
            }
            $seen[$key]=$true
        }
        if($seen.Count -ne $Expected.Count){throw '更新包缺文件'}
    } finally { $zip.Dispose() }
}
if((Get-Content build.gradle -Raw) -notmatch "(?m)^version\s*=\s*'(0\.[123]\.0-rc\.[1-9]\d*)'"){throw '仅支持 0.1.0 至 0.3.0 候选版'}
$version=$Matches[1]
$dir=(Resolve-Path "dist/$version").Path
$stem="$PWD/dist/SmallGame-$version"
$archive="$stem-update.zip"
$notes="$stem-更新说明.md"
$jar="smallgame-$version.jar"
$manifest=@{}
foreach($line in Get-Content "$dir/SHA256SUMS.txt"){
    if($line -notmatch '^([a-f0-9]{64})\s+\*?([^/\\:]+)$'){throw '无效摘要行'}
    $value=$Matches[1]; $file=$Matches[2]
    if($manifest.ContainsKey($file) -or (Digest "$dir/$file") -ne $value){throw "摘要错误 $file"}
    $manifest[$file]=$value
}
$binaries=@(Get-ChildItem $dir -File -Force | Where-Object Extension -in '.jar','.zip')
if(@($binaries | Where-Object Extension -eq '.jar').Count -ne 1 -or !$manifest.ContainsKey($jar)){throw '核心数量或版本不符'}
$inputs=[ordered]@{}
$hashes=[ordered]@{}
$ids=@{}
$lines=@()
foreach($f in $binaries | Sort-Object Name){
    if($f.Name -cnotmatch '^[a-zA-Z0-9._-]+\.(jar|zip)$' -or !$manifest.ContainsKey($f.Name) -or $f.LinkType){throw "非交付文件 $f"}
    $zip=[IO.Compression.ZipFile]::OpenRead($f.FullName)
    try {
        if($f.Name -ceq $jar){
            $mod=Read-Entry $zip 'fabric.mod.json'
            if($mod.id -cne 'smallgame' -or $mod.version -cne $version){throw '核心内置版本不符'}
            $path="mods/$jar"
        } else {
            $pack=Read-Entry $zip 'manifest.json'
            if($pack.id -cnotmatch '^[a-z0-9_-]+$' -or $ids.ContainsKey($pack.id)){throw '游戏 ID 错误或重复'}
            $ids[$pack.id]=$f.Name
            $path="world/smallgame/packs/$($f.Name)"
            $lines+="- $($pack.name) $($pack.version)  $($f.Name)  SHA-256 $($manifest[$f.Name])"
        }
    } finally { $zip.Dispose() }
    $inputs[$path]=$f.FullName
    $hashes[$path]=$manifest[$f.Name]
}
$assets=@()
if($manifest.ContainsKey('map-assets.txt')){
    . "$PSScriptRoot/MapAssets.ps1"
    $assets=@(Get-MapAssets $dir)
}
if($assets.Count -or $PrebuiltSource){
    . "$PSScriptRoot/RemoteParts.ps1"
    Export-MapParts -Assets $assets -Baseline $MapBaseline -Source $PrebuiltSource -Maps $ChangedMaps -Stem $stem
}
if(!$ids.Count){throw '缺少游戏包'}
& "$PSScriptRoot/Interfaces.ps1" -Write
$changes=(Get-Content CHANGELOG.md -Raw) -split '(?m)^## ' | Where-Object { $_.StartsWith("$version ") }
if(@($changes).Count -ne 1){throw '缺少唯一的本版 CHANGELOG 章节'}
$body=($changes -split "\n",2)[1].Trim()
if(!$body){throw '缺少更新说明'}
$description=@(
    "# SmallGame $version 更新说明",'',$body,'',
    '## 远程服升级','',
    '适用于已安装 Minecraft 26.1.2、Fabric Loader 0.19.3、Fabric API 和 Java 25 的服务器。本更新包仅含核心、游戏包和说明。投影资源及预建区按变更另包交付。沿用远端原有配置。','',
    '1. 确认无人、无活动房间和未保存编辑。执行 save-all flush，正常停服并完整备份。',
    '2. 将旧 SmallGame JAR 移出 mods，保留 Fabric API 与其他模组。检查下列同名游戏包，有自定义编辑时先比对，避免覆盖。',
    '3. 先解压到临时目录，将 world 对应到实际存档。升级时复制核心、确认无编辑冲突的游戏包，保留原地图、出生点、维度绑定和自定义容量，切勿整包覆盖。',
    '4. 确认 mods 中仅有一个 SmallGame，启动后用 /sg status 核对游戏及隔离状态。增强客户端只换同版 JAR，原版无需操作。失败时正常停服，移出新版并恢复升级前备份。','',
    '## 随包文件','',
    "- 核心 $jar  SHA-256 $($manifest[$jar])",
    "- 随附 $($ids.Count) 个游戏包，以下为可用版本，具体改动见上方更新内容。"
)+$lines
$utf8=[Text.UTF8Encoding]::new($false)
$extra=@{'更新说明.md'=($description -join [Environment]::NewLine)+[Environment]::NewLine}
foreach($key in $extra.Keys){
    $hashes[$key]=[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($utf8.GetBytes($extra[$key]))).ToLowerInvariant()
}
if((Test-Path $notes) -and (Digest $notes) -ne $hashes['更新说明.md']){throw '已有同版说明不同，禁止覆盖'}
if(!(Test-Path $archive)){
    $tmp="$archive.$([guid]::NewGuid()).tmp"
    try {
        $zip=[IO.Compression.ZipFile]::Open($tmp,'Create')
        try {
            foreach($key in $inputs.Keys){
                [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$inputs[$key],$key,'NoCompression') | Out-Null
            }
            foreach($key in $extra.Keys){
                $stream=$zip.CreateEntry($key).Open()
                try { $stream.Write($utf8.GetBytes($extra[$key])) } finally { $stream.Dispose() }
            }
        } finally { $zip.Dispose() }
        Check-Archive $tmp $hashes
        [IO.File]::Move($tmp,$archive)
    } finally { if(Test-Path -LiteralPath $tmp){Remove-Item -LiteralPath $tmp} }
}
Check-Archive $archive $hashes
if(!(Test-Path $notes)){[IO.File]::WriteAllText($notes,$extra['更新说明.md'],$utf8)}
"$version 远程包 $archive  SHA256 $(Digest $archive)"
"核心 $dir/$jar  游戏包 $($ids.Count) 个  说明 $notes"
# 仅接受冰面出生点已验证的原始地图。禁止从活动世界复制区块或玩家数据。
if($FullInstall){
foreach($asset in $assets){$inputs[$asset.Name]=$asset.Path;$hashes[$asset.Name]=$asset.Hash}
if($manifest.ContainsKey('plaza.txt') -or (Test-Path -LiteralPath '.local/winter28')){
    $regions=@{
        'entities/r.-1.0.mca'='F43BFBC4C11CFFCF75608B602EE1AAFF184DBED9F0094EF56DD2FABE550FFBAE'
        'region/r.-1.-1.mca'='23AA7ADAE64ADCA460AA91220AC5DFB905BBAB4D1812C08E986EF1BD4551671B'
        'region/r.-1.0.mca'='4D6533283BECF46380257A5D7381ADE98F5484B9B3AA2B3F423698CE3CE5E623'
        'region/r.0.-1.mca'='6A3F8CEDBED964F60AA9BD9E90E304CE1E051BC9F21D187F3673BBB937C609E5'
        'region/r.0.0.mca'='C1AA63B54322FB51008562E873721F79198CE17FFE5EEEE5492A84EF3EA068DF'
    }
    $winter="$stem-full-winter-hub.zip"
    $spawn="x=-53.5`ny=-54.0`nz=23.5`nyaw=-114`npitch=0`n"
    $expected=@{}
    foreach($key in $inputs.Keys){$expected[$key]=$hashes[$key]}
    if($manifest.ContainsKey('plaza.txt')){
        . "$PSScriptRoot/Plaza.ps1"
        $plaza=Read-Plaza $dir
        foreach($key in $plaza.Keys){
            $inputs[$key]="$dir/$key"
            $expected[$key]=$plaza[$key]
        }
        $meta=@{'world/smallgame/dimensions.properties'=("capacity=32"+[char]10);'更新说明.md'=$extra['更新说明.md']}
    }else{
    foreach($file in $regions.Keys){
        $key="world/dimensions/smallgame/winter_hub/$file"
        $inputs[$key]="$PWD/.local/winter28/$file"
        $expected[$key]=$regions[$file]
        if((Digest $inputs[$key]) -ne $expected[$key]){throw "雪城原件不符 $file"}
    }
    $meta=@{'world/smallgame/dimensions.properties'=("capacity=32"+[char]10);'更新说明.md'=$extra['更新说明.md'];'world/smallgame/winter-hub.enabled'='';'world/smallgame/hub.properties'=$spawn}
    if($manifest.ContainsKey('hub-entrances.txt')){
        $gates=@{}
        $spots=@{}
        foreach($line in Get-Content "$dir/hub-entrances.txt"){
            if($line -cnotmatch '^([a-z0-9_-]+) npc (-?\d+) (-?\d+) (-?\d+) (-?\d+)$'){throw '入口格式错误'}
            $id=$Matches[1]
            $pos=@($Matches[2],$Matches[3],$Matches[4]) -join ','
            if(!$ids.ContainsKey($id) -or $gates.ContainsKey($id) -or $spots.ContainsKey($pos)){throw "入口无效或重叠 $id"}
            $gates[$id]=1
            $spots[$pos]=1
        }
        $meta['world/smallgame/hub-entrances.txt']=[IO.File]::ReadAllText("$dir/hub-entrances.txt")
    }
    }
    foreach($key in $meta.Keys){
        $expected[$key]=[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($utf8.GetBytes($meta[$key])))
    }
    if(!(Test-Path -LiteralPath $winter)){
        $tmp="$winter.$([guid]::NewGuid()).tmp"
        try {
            $zip=[IO.Compression.ZipFile]::Open($tmp,'Create')
            try {
                foreach($key in $inputs.Keys){
                    [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,$inputs[$key],$key,'Optimal') | Out-Null
                }
                foreach($key in $meta.Keys){
                    $stream=$zip.CreateEntry($key).Open()
                    try {$stream.Write($utf8.GetBytes($meta[$key]))} finally {$stream.Dispose()}
                }
            } finally {$zip.Dispose()}
            Check-Archive $tmp $expected
            [IO.File]::Move($tmp,$winter)
        } finally {if(Test-Path -LiteralPath $tmp){Remove-Item -LiteralPath $tmp}}
    }
    Check-Archive $winter $expected
    "含主城地图 $winter  SHA256 $(Digest $winter)"
}else{throw '缺少经核验的雪城原件，不能完成完整包交付'}
}
if(!$PackageOnly){ & "$PSScriptRoot/Update-Local.ps1" -Version $version -Jar "$dir/$jar" -Hashes $manifest -Games $ids }

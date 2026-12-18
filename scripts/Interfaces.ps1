#requires -Version 7.2
[CmdletBinding()]
param([switch]$Write)
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$root=Split-Path $PSScriptRoot
if((Get-Content "$root/build.gradle" -Raw) -notmatch "(?m)^version\s*=\s*'(0\.[12]\.0-rc\.(\d+))'"){throw '无法确定候选版本'}
$version=$Matches[1]
$rc=if($version.StartsWith('0.2.0-')){54}else{[int]$Matches[2]}
$dir="$root/dist/$version"
$schema=Get-Content "$root/src/main/java/io/github/jiaotianjian67/smallgame/Schema.java" -Raw
if($schema -cnotmatch 'CAPABILITIES = Set\.of\((["a-z0-9_:,\s]+)\);'){throw '请核对 Schema 能力白名单格式'}
$keys=@([regex]::Matches($Matches[1],'"([^"]+)"') | ForEach-Object {$_.Groups[1].Value})
if('core:1' -cnotin $keys){throw '缺少基础能力'}
$catalog=@(Import-Csv "$PSScriptRoot/Interfaces.csv")
$users=@{}
$groups=@{}
$seen=@{}
foreach($row in $catalog){
    $k=$row.Key
    if($seen.ContainsKey($k) -or !$row.Function){throw "重复或缺说明 $k"}
    $seen[$k]=$true
    if($k -cmatch '^#[1-9]\d*$'){
        if($row.First -notin '开发中','待开发' -or !$row.Planned){throw "需求状态或游戏缺失 $k"}
    }else{
        $legacy=$row.First -match '^[1-9]\d*$' -and [int]$row.First -le $rc
        $current=$version.StartsWith('0.2.0-') -and $row.First -match '^0\.2\.0-rc\.[1-9]\d*$' -and
            [int]$row.First.Split('.')[-1] -le [int]$version.Split('.')[-1]
        if($k -cnotin $keys -or !($legacy -or $current)){throw "核对能力或首版 $k"}
        $users[$k]=@()
    }
    if($row.Compare){
        if(!$groups.ContainsKey($row.Compare)){$groups[$row.Compare]=@()}
        $groups[$row.Compare]+=$k
    }
}
foreach($k in $keys){if(!$users.ContainsKey($k)){throw "请在 Interfaces.csv 登记 $k"}}
$games=@{}
foreach($file in Get-ChildItem -LiteralPath $dir -File -Filter '*.zip' | Sort-Object Name){
    $zip=[IO.Compression.ZipFile]::OpenRead($file.FullName)
    try{
        $entry=@($zip.Entries | Where-Object FullName -CEQ 'manifest.json')
        if($entry.Count -ne 1 -or $entry[0].Length -gt 1048576){throw "无效清单 $file"}
        $reader=[IO.StreamReader]::new($entry[0].Open())
        try{$pack=$reader.ReadToEnd() | ConvertFrom-Json}finally{$reader.Dispose()}
    }finally{$zip.Dispose()}
    $id=$pack.id
    if($id -cnotmatch '^[a-z0-9_-]+$' -or $games.ContainsKey($id)){throw "游戏 ID 错误或重复 $id"}
    $games[$id]=@($pack.requires | Sort-Object -CaseSensitive -Unique)
    foreach($k in $games[$id]){
        if($k -cnotin $keys){throw "$id 未知依赖 $k"}
        $users[$k]+=$id
    }
}
if(!$games.Count){throw '没有交付包'}
function Names($items){if($items){$items -join '、'}else{'—'}}
$shared=@($keys | Where-Object {$users[$_].Count -ge 2})
$unused=@($keys | Where-Object {$users[$_].Count -eq 0})
$single=$keys.Count-$shared.Count-$unused.Count
$lines=@(
    "## $version 接口复用统计"
    ''
    "交付 $($games.Count) 款，已实现 $($keys.Count) 项，跨游戏复用 $($shared.Count) 项，单游戏使用 $single 项，未使用 $($unused.Count) 项。"
    ''
    '按候选 ZIP 的 `requires` 去重计数，含基础能力，不统计可选项、运行次数或无需声明的框架行为。未写全版本号的首版为 0.1.0 系列。计划含按玩法推定的候选项，在研状态依据[登记数据](scripts/Interfaces.csv)，均不计入使用量。'
    ''
    "未使用接口　$(Names $unused)"
    ''
    '### 按游戏查找'
    ''
    '|游戏 ID|复用接口|仅本游戏声明|'
    '|---|---|---|'
    foreach($id in $games.Keys | Sort-Object){
        $reuse=@($games[$id] | Where-Object {$_ -in $shared})
        $only=@($games[$id] | Where-Object {$_ -notin $shared})
        "|$id|$(Names $reuse)|$(Names $only)|"
    }
    ''
    '### 按接口查找'
    ''
    '|接口或申请|功能|首版|状态|游戏数|已使用游戏|计划复用|'
    '|---|---|---|---|---:|---|---|'
    foreach($row in $catalog){
        $k=$row.Key
        $ids=@()
        $state=$row.First
        $first='—'
        $label=$k
        if($users.ContainsKey($k)){
            $ids=$users[$k]
            $state='已实现'
            $first=if($row.First.StartsWith("0.")){$row.First}else{"rc.$($row.First)"}
        }else{$label="[$k](https://github.com/jiaotianjian67/SmallGame-2/issues/$($k.Substring(1)))"}
        $plans=@($row.Planned -split ' ' | Where-Object {$_ -and $_ -notin $ids} | Sort-Object -Unique)
        "|$label|$($row.Function)|$first|$state|$($ids.Count)|$(Names $ids)|$(Names $plans)|"
    }
    ''
    '### 潜在重复接口'
    ''
    '按登记的相近用途分组，仅供查重，是否可替换需核对契约。'
    ''
    foreach($tag in $groups.Keys | Sort-Object -Culture zh-CN){
        $members=$groups[$tag]
        if($members.Count -ge 2){"- $tag　$(Names $members)"}
    }
)
$path="$root/API_REGISTRY.md"
$old=Get-Content $path -Raw
$start='<!-- usage:start -->'
$end='<!-- usage:end -->'
$parts=$old -split "$start|$end"
if($parts.Count -ne 3 -or !$old.Contains("$start$($parts[1])$end")){throw '统计区标记不唯一或顺序错误'}
$nl=if($old.Contains("`r`n")){"`r`n"}else{"`n"}
$new=$parts[0]+(@($start)+$lines+@($end) -join $nl)+$parts[2]
if($old -cne $new){
    if(!$Write){throw '接口统计过期，请执行 pwsh -File scripts/Interfaces.ps1 -Write'}
    if((Get-Content $path -Raw) -cne $old){throw '登记表已被并行修改'}
    [IO.File]::WriteAllText($path,$new)
}
"$version $($lines[2])"

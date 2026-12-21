# 在 Deliver.ps1 中使用，输入为核准资源和 CheckPrebuilt 验证过的离线输出。
function Export-MapParts($Assets,[string]$Baseline,[string]$Source,[string[]]$Maps,[string]$Stem){
    if($Baseline -cnotmatch '^0\.\d+\.\d+-rc\.\d+$' -or !$Maps){throw '请提供地图基线版本和受影响地图 ID'}
    foreach($id in $Maps){if($id -cnotmatch '^[a-z0-9_-]{1,48}$'){throw '地图 ID 错误'}}
    $parts=@{resources=@{};prebuilt=@{}}
    if($Assets.Count){
        $old=@{}
        if(!(Test-Path "dist/$Baseline/map-assets.txt")){throw '需要上一次完整地图清单作为基线'}
        foreach($a in Get-MapAssets "dist/$Baseline"){$old[$a.Name]=$a.Hash}
        foreach($a in $Assets){
            if($old[$a.Name] -ne $a.Hash){$parts.resources[$a.Name]=$a.Path}
        }
    }
    if($Source){
        $base=(Resolve-Path -LiteralPath $Source).Path
        if((Test-Path "$base/level.dat") -or (Test-Path "$base/session.lock") -or (Get-Item $base).LinkType){throw '只接受离线预建输出'}
        foreach($id in $Maps){
            $index=@(Get-ChildItem "$base/smallgame/prebuilt/*/$id.properties" -File)
            if($index.Count -ne 1 -or $index[0].Length -gt 1024 -or $index[0].Directory.Name -cnotmatch '^[a-z0-9_-]{1,48}$'){throw "索引不唯一或无效 $id"}
            $p=Get-Content -LiteralPath $index[0].FullName -Raw|ConvertFrom-StringData
            if($p.deck -notin '1','2' -or $p.geometry -cnotmatch '^[a-f0-9]{64}$' -or $p.dimension -notmatch '^[1-9]\d*$' -or
                $p.plot -notmatch '^[1-9]\d{0,3}$' -or [int]$p.plot -gt 1024){throw "索引不合法 $id"}
            $parts.prebuilt["world/smallgame/prebuilt/$($index[0].Directory.Name)/$id.properties"]=$index[0].FullName
            foreach($slot in 1..4){foreach($dx in -1,0){foreach($dz in -1,0){
                $path="dimensions/smallgame/arena_$($p.dimension)/region/r.$($slot*4+$dx).$(16+4*[int]$p.plot+$dz).mca"
                if($parts.prebuilt.ContainsKey("world/$path") -or (Get-Item -LiteralPath "$base/$path").Length -lt 8192){throw "区域冲突或不完整 $path"}
                $parts.prebuilt["world/$path"]="$base/$path"
            }}}
        }
    }
    foreach($kind in 'resources','prebuilt'){
        $files=$parts[$kind]
        if(!$files.Count){continue}
        $target="$Stem-$kind.zip"
        $expected=@{}
        foreach($key in $files.Keys){
            $item=Get-Item -LiteralPath $files[$key]
            while($item){
                if($item.LinkType){throw "路径含链接 $key"}
                $item=if($item -is [IO.FileInfo]){$item.Directory}else{$item.Parent}
            }
            $expected[$key]=Digest $files[$key]
        }
        $note="地图基线 $Baseline，受影响地图 $($Maps -join '、')。停服并完整备份，核对地图、维度和地块编号。先解压到临时目录。对照文件表逐项核对服内编辑和区域占用，含 region、entities、poi。仅安装无冲突文件，保留绑定，禁止覆盖现有编辑。失败停服恢复完整备份。"
        $bytes=[Text.Encoding]::UTF8.GetBytes($note)
        $expected['安装与回退.txt']=[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($bytes)).ToLowerInvariant()
        if(!(Test-Path -LiteralPath $target)){
            $temp="$target.$([guid]::NewGuid()).tmp"
            try{
                $z=[IO.Compression.ZipFile]::Open($temp,'Create')
                try{
                    foreach($key in $files.Keys){[void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($z,$files[$key],$key,'Optimal')}
                    $s=$z.CreateEntry('安装与回退.txt').Open()
                    try{$s.Write($bytes)}finally{$s.Dispose()}
                }finally{$z.Dispose()}
                Check-Archive $temp $expected
                [IO.File]::Move($temp,$target)
            }finally{if(Test-Path -LiteralPath $temp){Remove-Item -LiteralPath $temp}}
        }
        Check-Archive $target $expected
        "$kind $target SHA256 $(Digest $target)"
    }
}

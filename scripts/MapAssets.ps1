# 仅分发已暂存的地图点表和投影。已有同名文件须逐摘要一致。
function Get-MapAssets([string]$Directory) {
    $list=Join-Path $Directory 'map-assets.txt'
    if(!(Test-Path -LiteralPath $list)){return}
    $seen=@{}
    foreach($line in Get-Content -LiteralPath $list){
        if($line -cnotmatch '^([a-f0-9]{64})  (world/smallgame/(?:maps/[a-z0-9_-]{1,48}\.(?:properties|water)|templates/[a-z0-9_-]{1,48}\.litematic))$'){throw '地图清单格式错误'}
        $hash=$Matches[1];$key=$Matches[2]
        $file=Get-Item -LiteralPath (Join-Path $Directory $key) -ErrorAction Stop
        if($seen[$key] -or $file.LinkType -or (Get-FileHash -LiteralPath $file.FullName).Hash -ne $hash){throw "地图摘要或路径异常 $key"}
        $seen[$key]=1
        [pscustomobject]@{Name=$key;Path=$file.FullName;Hash=$hash}
    }
}
function Install-MapAssets($Assets,[string]$Root,[switch]$Apply) {
    $missing=@()
    foreach($asset in $Assets){
        $dest=Join-Path $Root $asset.Name
        $parent=Split-Path $dest
        if((Test-Path -LiteralPath $parent) -and (Get-Item -LiteralPath $parent).LinkType){throw "地图目录链接 $parent"}
        if(Test-Path -LiteralPath $dest){
            if((Get-Item -LiteralPath $dest).LinkType -or (Get-FileHash -LiteralPath $dest).Hash -ne $asset.Hash){throw "地图同名冲突 $dest"}
        }else{$missing+=$asset}
    }
    foreach($water in $Assets|Where-Object Name -Like '*.water'){
        if(!($Assets.Name -ccontains ($water.Name -creplace '\.water$','.properties')) -or (Get-Item $water.Path).Length -gt 1572864){throw '水域缺少点表或文件超限'}
    }
    foreach($dir in 'templates','maps'){
        $path=Join-Path $Root "world/smallgame/$dir"
        $count=if(Test-Path -LiteralPath $path){@(Get-ChildItem -LiteralPath $path -File -Filter $(if($dir -eq 'maps'){'*.properties'}else{'*.litematic'})).Count}else{0}
        if($count+@($missing|Where-Object { $_.Name -Like "*/$dir/*" -and $_.Name -notlike "*.water" }).Count -gt 32){throw "地图数量超限 $dir"}
    }
    if(!$Apply){return}
    foreach($asset in $missing){
        $dest=Join-Path $Root $asset.Name
        [void][IO.Directory]::CreateDirectory((Split-Path $dest))
        [IO.File]::Copy($asset.Path,$dest,$false)
        if((Get-FileHash -LiteralPath $dest).Hash -ne $asset.Hash){throw "安装校验失败 $dest"}
    }
    "地图文件已核验 $($Assets.Count) 新增 $($missing.Count)"
}

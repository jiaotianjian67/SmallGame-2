# 只读私有交付目录。替换主城须显式指定，旧城额外移至备份旁，永不覆盖现有比赛区域。
function Read-Plaza([string]$Source){
    $files=@{}
    foreach($line in Get-Content -LiteralPath "$Source/plaza.txt" -ErrorAction Stop){
        if($line -cnotmatch '^([a-f0-9]{64})  (world/(?:smallgame-arenas\.properties|smallgame/(?:hub-entrances\.txt|hub\.properties|hub-default\.properties|hall-layout\.properties|winter-hub\.enabled)|dimensions/smallgame/(?:winter_hub|arena_[1-9][0-9]?)/region/r\.-?[0-9]+\.-?[0-9]+\.mca))$'){throw '主城清单格式错误'}
        $key=$Matches[2];$hash=$Matches[1]
        $f=Get-Item -LiteralPath "$Source/$key" -ErrorAction Stop
        if($f.LinkType -or $files.ContainsKey($key) -or (Get-FileHash $f.FullName).Hash -ne $hash){throw "主城文件重复或校验失败 $key"}
        $files[$key]=$hash
    }
    foreach($name in 'hub-entrances.txt','hub.properties','hub-default.properties','hall-layout.properties','winter-hub.enabled'){
        if(!$files.ContainsKey("world/smallgame/$name")){throw "主城文件缺失 $name"}
    }
    if(!$files.ContainsKey('world/smallgame-arenas.properties') -or !($files.Keys -like '*/winter_hub/region/*')){throw '缺少主城区块或维度清单'}
    return $files
}
function Install-Plaza([string]$Source,[string]$Server,[string]$Archive){
    $files=Read-Plaza $Source
    $mapping='world/smallgame-arenas.properties'
    $bindings=Get-Content "$Server/$mapping"
    foreach($line in Get-Content "$Source/$mapping"){
        if($line -cnotin $bindings){throw "维度绑定冲突 $line"}
    }
    $city='world/dimensions/smallgame/winter_hub'
    $old=@("$city/region","$city/entities","$city/poi",'world/smallgame/hub-entrances.txt','world/smallgame/hub.properties','world/smallgame/hub-default.properties','world/smallgame/hall-layout.properties')
    foreach($key in $files.Keys){
        if($key -like '*/arena_*/region/*' -and (Test-Path -LiteralPath "$Server/$key")){throw "已有区块，停止 $key"}
    }
    foreach($name in $old){
        if((Test-Path -LiteralPath "$Server/$name") -and (Get-Item -LiteralPath "$Server/$name").LinkType){throw "不处理链接 $name"}
    }
    if(!$Archive){return}
    if(Test-Path -LiteralPath $Archive){throw '旧主城归档路径已占用'}
    foreach($name in $old){
        if(Test-Path -LiteralPath "$Server/$name"){
            [void][IO.Directory]::CreateDirectory((Split-Path "$Archive/$name"))
            Move-Item -LiteralPath "$Server/$name" -Destination "$Archive/$name" -ErrorAction Stop
        }
    }
    foreach($key in $files.Keys){
        if($key -eq $mapping -or ($key -like '*/winter-hub.enabled' -and (Test-Path "$Server/$key"))){continue}
        [void][IO.Directory]::CreateDirectory((Split-Path "$Server/$key"))
        [IO.File]::Copy("$Source/$key","$Server/$key",$false)
        if((Get-FileHash "$Server/$key").Hash -ne $files[$key]){throw "主城安装核验失败 $key"}
    }
    "主城文件已核对 $($files.Count)，旧城归档 $Archive"
}

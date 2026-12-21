# 共享固定服检查。只允许脚本指定的本机控制器。
function File-Hash($file){(Get-FileHash -LiteralPath $file).Hash}
function Assert-Packs {
    $actual=@(Get-ChildItem -LiteralPath $packs -Filter '*.zip' -File -Force)
    if(!$Games.Count -or $actual.Count -ne $Games.Count){throw '原服包数变化，保留现场并复核'}
    foreach($file in $actual){
        if($file.LinkType -or !$Games.ContainsValue($file.Name) -or (File-Hash $file.FullName) -ne $Hashes[$file.Name]){
            throw "原服包与候选不一致，禁止覆盖，先核对编辑及授权 $($file.Name)"
        }
    }
}
function Get-Controller {
    $listener=@(netstat -ano -p tcp | Select-String '^\s*TCP\s+127\.0\.0\.1:25585\s+\S+\s+LISTENING\s+(\d+)\s*$')
    if($listener.Count -ne 1){throw '原服未监听或无法识别，先核对运行状态'}
    $serverId=[int]$listener[0].Matches[0].Groups[1].Value
    $java=Get-CimInstance Win32_Process -Filter "ProcessId=$serverId"
    $parent=Get-CimInstance Win32_Process -Filter "ProcessId=$($java.ParentProcessId)"
    if($java.Name -ne 'java.exe' -or $java.CommandLine -notmatch '@launch\.args' -or
       $parent.Name -ne 'node.exe' -or $parent.CommandLine -notmatch '\.local[/\\]fixed14\.mjs"?\s+"?([A-Za-z0-9_-]+)"?\s*$'){
        throw '未识别固定服控制器，禁止操作其他 Java 进程'
    }
    $key=$Matches[1]
    $cmd=(Resolve-Path ".local/$key.cmds").Path
    $log=(Resolve-Path ".local/$key.log").Path
    [pscustomobject]@{ServerId=$serverId;Log=$log;Commands=$cmd}
}
function Get-Reply($ctl,[string[]]$commands,[string]$pattern){
    $offset=(Get-Item -LiteralPath $ctl.Log).Length
    Add-Content -LiteralPath $ctl.Commands -Value $commands -Encoding ascii
    for($i=0;$i -lt 60;$i++){
        Start-Sleep -Milliseconds 250
        $s=[IO.File]::Open($ctl.Log,'Open','Read','ReadWrite')
        $reader=[IO.StreamReader]::new($s)
        try { $s.Position=$offset; $reply=$reader.ReadToEnd() } finally { $reader.Dispose() }
        if($reply -match $pattern){return $reply}
    }
    throw '未收到本次指令的有效响应'
}
function Assert-Running($ctl,$expected,[switch]$Idle){
    $log=Get-Content -LiteralPath $ctl.Log -Encoding utf8 -Raw
    # 本机离线服仍可能异步拉取 Mojang 公钥。仅豁免已核实的公开密钥读取超时。
    $properties=Get-Content -LiteralPath '.local/server/server.properties' -Raw
    if($properties -match '(?m)^server-ip=127\.0\.0\.1\r?$' -and $properties -match '(?m)^online-mode=false\r?$' -and
        $properties -match '(?m)^enforce-secure-profile=false\r?$'){
        $log=$log -replace '(?m)^\[\d\d:\d\d:\d\d\] \[Yggdrasil Key Fetcher/ERROR\]: Failed to request yggdrasil public key\r?\n(?=com\.mojang\.authlib\.exceptions\.MinecraftClientException: Failed to read from https://api\.minecraftservices\.com/publickeys due to Connect timed out\r?$)',''
    }
    if($log -notmatch ('(?m)- smallgame '+[regex]::Escape($expected)+'\s*$') -or $log -notmatch 'Done \(' -or $log -match '/ERROR|/FATAL'){
        throw '运行版本不符、未就绪或启动日志异常'
    }
    if($Idle -and ($log -match 'sg edit|草稿|编辑中|正在处理另一条' -or
        (Select-String -LiteralPath $ctl.Commands -Pattern 'sg edit'))){throw '发现编辑记录，需核对后处理'}
    $reply=Get-Reply $ctl @('list','sg status') '已加载 .* 隔离 \['
    if($reply -notmatch '已加载 \[([^\]]*)\] 房间 \[([^\]]*)\] 席位 (\d+) 隔离 \[\]'){throw '状态不明或存在隔离'}
    $loaded=$Matches[1] -split ',\s*'
    $busy=$Matches[2] -ne '' -or $Matches[3] -ne '0'
    if(Compare-Object @($Games.Keys) $loaded){throw '游戏目录不符'}
    if($reply -notmatch 'There are (\d+) of a max of \d+ players online'){throw '在线人数未知'}
    $online=[int]$Matches[1]
    if($Idle -and ($online -or $busy -or (netstat -ano -p tcp|Select-String ':25585\s+.*ESTABLISHED') -or
        $reply -match 'joined the game|sg edit|草稿|编辑中')){throw '玩家、房间、席位、编辑或连接占用，暂停升级'}
    Assert-Packs
    "原服 $expected 在线 $online  游戏 $($loaded.Count) 个  无隔离"
}

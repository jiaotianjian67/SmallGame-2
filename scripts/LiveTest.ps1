#requires -Version 7.2
# 主工作区独立测试角色。默认只输出计划，-Replay 纯离线。
param(
 [ValidateSet('Lobby','Opening','Match','Recovery','HotReload','Network','MultiRoom','ConstructionLoad','Compatibility')]
 [string]$Scene='Opening',
 [ValidatePattern('^[a-z0-9_-]{1,40}$')][string]$Game,
 [ValidatePattern('^[a-z0-9_-]{1,40}$')][string]$Mode,
 [ValidatePattern('^[a-z0-9_-]{1,32}$')][string]$TargetProfile,
 [ValidateSet('cat','fox','wolf')][string]$ExpectedEntity,
 [ValidateSet(8,12)][int]$LoadSeats=8,[ValidateSet(1,4)][int]$LoadRooms=4,
 [ValidateSet('adventure','survival')][string]$MatchMode='adventure',[string]$Replay,[switch]$Run,[ValidateRange(30,3900)][int]$Timeout=240)
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
Set-Location "$PSScriptRoot/.."
. "$PSScriptRoot/FixedServer.ps1"
function Test-Phases([string]$text,[string]$room,[string]$revision){
    $key=[regex]::Escape($room)
    $construction=[regex]::Match($text,"Construction $key tick=(\d+) columns=(\d+)")
    $start=[regex]::Match($text,"Preview $key .*? tick=(\d+) startAt=(\d+)")
    $hold=[regex]::Match($text,"Hover $key tick=(\d+) releaseAt=(\d+)")
    $play=[regex]::Match($text,"Started $key .*? revision (?i:$revision) layers \d+ tick=(\d+)")
    if(!$start.Success -or !$hold.Success -or !$play.Success -or $hold.Index -le $start.Index -or $play.Index -le $hold.Index){throw '阶段或开局修订不符'}
    $t=[long]$start.Groups[1].Value
    if(!$Replay -and (!$construction.Success -or [long]$construction.Groups[1].Value -ge $t)){throw '未确认运镜前分批建场'}
    if(!$Replay -or $text -match "SceneReady $key "){
        $build=[regex]::Match($text,"Construction $key tick=(\d+) columns=\d+ countdownEnd=(\d+)")
        $ready=[regex]::Match($text,"SceneReady $key tick=(\d+)")
        if(!$Replay -and $Scene -ne 'ConstructionLoad' -and ($t-[long]$build.Groups[1].Value -ne 100 -or [long]$ready.Groups[1].Value -ne $t)){throw '单房未在第 100 tick 完成建场并进入运镜'}
        if(!$build.Success -or !$ready.Success -or $ready.Index -le $build.Index -or $ready.Index -ge $start.Index -or [long]$ready.Groups[1].Value -gt $t -or [long]$build.Groups[2].Value -gt $t){throw '未确认场地就绪与倒计时均先于运镜完成'}
    }
    if([long]$hold.Groups[1].Value -ne ($t+120) -or [long]$hold.Groups[2].Value -ne ($t+180) -or
       [long]$play.Groups[1].Value -ne ($t+180) -or [long]$start.Groups[2].Value -ne ($t+180)){throw '阶段时钟不符'}
    if($Scene -eq 'Match'){
        $end=[regex]::Match($text,"Settlement $key tick=(\d+) returnAt=(\d+)")
        if(!$Replay -and ([long]$end.Groups[2].Value-[long]$end.Groups[1].Value) -ne 300){throw '终局旁观时长不符'}
        if(!$Replay -or $text -match "SceneReady $key "){
            $during=[regex]::Match($text.Substring($end.Index),"(?s)^.*?(?=Finish $key )")
            foreach($type in 'vanilla','enhanced'){
                if(!$during.Success -or $during.Value -notmatch "View $type (hud 本局结束|result [^\r\n]*actions=3)"){throw "缺少 $type 赛后界面"}
            }
        }
        if(!$end.Success -or $end.Index -le $play.Index -or $text -notmatch "Finish $key .* (有冠军|无人获胜) tick=$($end.Groups[2].Value)\b"){throw '未确认正常结算'}
    }
}
if(($TargetProfile -or $ExpectedEntity) -and ($Scene -notin 'Opening','Match' -or $Replay)){
    throw '目标预设和附近实体检查仅用于双端开局或整局实测'
}
if(($PSBoundParameters.ContainsKey('LoadSeats') -or $PSBoundParameters.ContainsKey('LoadRooms')) -and $Scene -ne 'ConstructionLoad'){
    throw '负载席位和房间数只适用于 ConstructionLoad'
}
if($Scene -eq 'ConstructionLoad'){
    $perRoom=[int]($LoadSeats/$LoadRooms)
    "负载计划 $LoadRooms 房，每房 $perRoom 席，共 $LoadSeats 席"
}
if(!$Run -and !$Replay){"PLAN $Scene $Game 不连接服务器。确认时段后指定 -Run";return}
if(!$Game){throw '需要 -Game 指定游戏 ID'}
if($Replay -and $Run){throw '回放不能启动实机'}
$root=(Resolve-Path .local/server).Path
$packs="$root/world/smallgame/packs"
$Games=@{};$Hashes=@{};$grace=0;$search=$false
foreach($f in Get-ChildItem "$packs/*.zip"){
    $zip=[IO.Compression.ZipFile]::OpenRead($f.FullName)
    try{
        $reader=[IO.StreamReader]::new($zip.GetEntry('manifest.json').Open())
        try{$definition=$reader.ReadToEnd()|ConvertFrom-Json}finally{$reader.Dispose()}
        $id=$definition.id
        if($id -eq $Game){
            $grace=[Math]::Clamp([int]$definition.grace,0,60)
            $search='rules:search' -in $definition.requires
            if(!$PSBoundParameters.ContainsKey('MatchMode') -and 'items:building' -in $definition.requires){
                $rulesReader=[IO.StreamReader]::new($zip.GetEntry('rules.json').Open())
                try{$rules=$rulesReader.ReadToEnd()|ConvertFrom-Json -AsHashtable}finally{$rulesReader.Dispose()}
                if($rules['supply'] -and $rules['supply']['building'] -eq $true){$MatchMode='survival'}
            }
        }
        $Games.Add($id,$f.Name);$Hashes[$f.Name]=File-Hash $f.FullName
    }finally{$zip.Dispose()}
}
$revision=$Hashes[$Games[$Game]].ToLowerInvariant()
if($Replay){
    if($Scene -notin 'Opening','Match'){throw '仅支持开场或结算日志回放'}
    Test-Phases (Get-Content -LiteralPath $Replay -Raw -Encoding utf8) "$($Game):1" $revision
    "OFFLINE $Scene 历史时序及磁盘修订匹配，不计作新实测";return
}
$version=[regex]::Match((Get-Content build.gradle -Raw),"(?m)^version\s*=\s*'([^']+)'").Groups[1].Value
if((File-Hash "$root/mods/smallgame.jar") -ne (File-Hash "dist/$version/smallgame-$version.jar")){throw '运行核心与交付摘要不同'}
$ctl=Get-Controller
Assert-Running $ctl $version -Idle
$base=(New-Item -ItemType Directory ".local/live/$([guid]::NewGuid())").FullName
$offset=(Get-Item $ctl.Log).Length
function Recent {
    $s=[IO.File]::Open($ctl.Log,'Open','Read','ReadWrite')
    $reader=[IO.StreamReader]::new($s)
    try{$s.Position=$offset;$text=$reader.ReadToEnd()}finally{$reader.Dispose()}
    if($text -match '/ERROR|/FATAL|恢复失败|被隔离'){throw '服务端异常，核对现场'}
    return $text
}
function Wait-Event($pattern,[int]$seconds){
    $until=[DateTime]::UtcNow.AddSeconds($seconds)
    do {
        if((Recent) -match $pattern){return}
        Start-Sleep -Milliseconds 250
    }while([DateTime]::UtcNow -lt $until)
    throw "未观察到 $pattern"
}
function Check-Players([int]$seats){
    $reply=Get-Reply $ctl @('list','sg status') '已加载 .* 隔离 \['
    if($reply -notmatch "There are $($names.Count) of a max" -or $reply -notmatch "席位 $seats 隔离 \[\]"){throw '玩家数、席位或隔离异常'}
    foreach($n in $names){if($reply -notmatch "\b$n\b"){throw '测试角色不符'}}
    if($seats -and $reply -notmatch "\b$($Game):1\b"){throw '房间不符'}
    return $reply
}
function Send-Test($role,$cmd){Add-Content $ctl.Commands "execute as $role at @s run sg $cmd" -Encoding ascii}
$native=$Scene -in 'Opening','Match','Lobby'
$names=if($native){'SGVanilla','SGEnhanced'}elseif($Scene -eq 'ConstructionLoad'){
    foreach($i in 1..($LoadSeats/2)){"SGV$i";"SGE$i"}
}elseif($Scene -eq 'MultiRoom'){'SGV1','SGE1','SGV2','SGE2'}else{'SGV1','SGE1'}
$clients=@();$proc=$null
$kind=if($native){'CLIENT'}else{'PROTOCOL'}
try{
    if($native){
        if((File-Hash "build/libs/smallgame-$version.jar") -ne (File-Hash "$root/mods/smallgame.jar")){throw '测试客户端构建不符'}
        foreach($type in 'Vanilla','Enhanced'){$clients+=& "$PSScriptRoot/Clients.ps1" -Mode $type}
    }else{
        $io="$base/input.txt";New-Item -ItemType File $io|Out-Null
        $info=[Diagnostics.ProcessStartInfo]::new((Get-Command node.exe).Source)
        $info.UseShellExecute=$false;$info.CreateNoWindow=$true;$info.RedirectStandardOutput=$true
        $info.Environment['SG_SCENE']=$Scene;$info.Environment['PROBE_INPUT']=$io;$info.Environment['PROBE_PORT']='25585'
        $info.ArgumentList.Add('scripts/Probe.mjs')
        foreach($n in $names){if($n.StartsWith('SGE')){$info.ArgumentList.Add("+$n")}else{$info.ArgumentList.Add($n)}}
        $proc=[Diagnostics.Process]::Start($info)
        $output=$proc.StandardOutput.ReadToEndAsync()
    }
    foreach($n in $names){Wait-Event "\b$n joined the game" 100}
    # Wait for the enhanced client to finish negotiation before its first room view.
    if($native){Start-Sleep -Seconds 4}
    $null=Check-Players 0
    $group=if($Scene -eq 'ConstructionLoad'){$perRoom}else{2}
    for($i=0;$i -lt $names.Count;$i++){Send-Test $names[$i] "join $($Game):$(1+[math]::Floor($i/$group))"}
    # 协商结果由服务端首次渲染页面时记录。主城空闲时没有页面。
    Wait-Event 'SmallGame handshake: accepted' 25
    Start-Sleep -Seconds 2
    $state=Check-Players $names.Count
    if($Scene -eq 'MultiRoom' -and $state -notmatch "\b$($Game):2\b"){throw '缺少第二房间'}
    if($Mode){
        if(!$native){throw '切换模式需客户端确认'}
        Send-Test $names[0] "mode $Mode"
        Start-Sleep -Seconds 1
        if(!(Select-String -LiteralPath "$($clients[0].Directory)/logs/latest.log" -Pattern '模式已切换')){throw '模式未确认'}
    }
    if($TargetProfile){
        Send-Test $names[0] "species $TargetProfile"
        Start-Sleep -Seconds 1
    }
    switch($Scene){
        ConstructionLoad {
            foreach($slot in 1..$LoadRooms){
                if($state -notmatch "\b$($Game):$slot\b"){throw "缺少房间 $slot"}
            }
            foreach($n in $names){Send-Test $n 'ready'}
            foreach($slot in 1..$LoadRooms){Wait-Event "Started $($Game):$slot " $Timeout}
            $text=Recent
            $ends=@()
            $starts=@()
            foreach($slot in 1..$LoadRooms){
                $room="$($Game):$slot"
                Test-Phases $text $room $revision
                $begin=[regex]::Match($text,"Construction $room tick=(\d+) columns=(\d+)")
                $end=[regex]::Match($text,"SceneReady $room tick=(\d+)")
                $starts+=[int]$begin.Groups[1].Value
                $ends+=[int]$end.Groups[1].Value
                "$room columns=$($begin.Groups[2].Value) ticks=$($ends[-1]-$starts[-1])"
            }
            if($LoadRooms -eq 1 -and $ends[0]-$starts[0] -ne 100){throw '单房建场耗时偏离 100 tick'}
            if($LoadRooms -gt 1 -and ($starts|Measure-Object -Maximum).Maximum -ge ($ends|Measure-Object -Minimum).Minimum){throw '多房建场未重叠'}
            $null=Check-Players $LoadSeats
        }
        Recovery {
            Add-Content $io 'SGV1 reconnect' -Encoding ascii
            Wait-Event '(?s)SGV1 left the game.*SGV1 joined the game' 20
            # A zero grace period releases the seat immediately, even in the waiting room.
            $expectedSeats=if($grace -eq 0){1}else{2}
            $null=Check-Players $expectedSeats
            "Recovery grace=$grace seats=$expectedSeats"
        }
        HotReload {
            $null=Get-Reply $ctl @('sg reload') '目录 \d+ 个游戏，加载成功'
            Assert-Running $ctl $version
            $null=Check-Players 2
        }
        {$_ -in 'Opening','Match'} {
            foreach($n in $names){Send-Test $n 'ready'}
            foreach($phase in 'Preview','Hover','Started'){
                Wait-Event " $phase $($Game):1 " 60
                if($phase -eq 'Started' -and ($TargetProfile -or $ExpectedEntity)){
                    if($TargetProfile){Wait-Event "Target profile $($Game):1 $TargetProfile\s" 10}
                    if($ExpectedEntity){
                        Start-Sleep -Seconds 3
                        $null=Check-Players 2
                        $null=Get-Reply $ctl @("execute as $($names[0]) at @s if entity @e[type=minecraft:$ExpectedEntity,distance=..80] run time query gametime") 'The game time is'
                    }
                }
                if($search -and $phase -eq 'Started'){
                    # The seeker waits in spectator mode for the first 700 ticks.
                    Start-Sleep -Seconds 1
                    $null=Check-Players 2
                    $null=Get-Reply $ctl @('execute if entity @a[gamemode=spectator] if entity @a[gamemode=adventure] run time query gametime') 'The game time is'
                    foreach($type in 'vanilla','enhanced'){Wait-Event "View $type hud " 50}
                }
                $gm=if($phase -eq 'Preview'){'spectator'}elseif($phase -eq 'Started'){$MatchMode}else{'adventure'}
                # Started 可能先于下一刻的生存模式切换。每次查询都要收到本轮状态回执。
                if($phase -eq 'Started' -and $gm -eq 'survival'){
                    $checks=($names|ForEach-Object {"if entity @a[name=$_,gamemode=survival]"}) -join ' '
                    $ready=$false
                    for($i=0;$i -lt 8;$i++){
                        $reply=Get-Reply $ctl @("execute $checks run time query gametime",'sg status') '已加载 .* 隔离 \['
                        if($reply -match 'The game time is'){$ready=$true;break}
                    }
                    if(!$ready){throw '开局后测试角色未全部切换至生存模式'}
                    continue
                }
                foreach($n in $names){
                    $null=Get-Reply $ctl @("execute if entity @a[name=$n,gamemode=$gm] run time query gametime") 'The game time is'
                }
            }
            foreach($type in 'vanilla','enhanced'){Wait-Event "View $type hud " 5}
            if($Scene -eq 'Match'){
                Wait-Event " Finish $($Game):1 " $Timeout
                $null=Check-Players 2
                foreach($n in $names){
                    $null=Get-Reply $ctl @("execute if entity @a[name=$n,gamemode=adventure] run time query gametime") 'The game time is'
                }
                foreach($c in $clients){
                    if(!(Select-String -LiteralPath "$($c.Directory)/logs/latest.log" -Pattern '◆ ')){throw '未找到客户端战报'}
                }
            }
            Test-Phases (Recent) "$($Game):1" $revision
        }
    }
}finally{
    if($proc){
        Add-Content $io '* quit' -Encoding ascii
        if(!$proc.WaitForExit(5000)){Add-Content $io 'stop' -Encoding ascii}
        if(!$proc.WaitForExit(5000)){throw '协议角色未退出'}
        $summary=$output.Result
        $protocolOK=(!$proc.ExitCode -and $summary -match '1 ACK' -and $summary -match '1 FULL')
    }
    foreach($c in $clients){
        $p=Get-Process -Id $c.ProcessId -ErrorAction SilentlyContinue
        if($p -and (Get-CimInstance Win32_Process -Filter "ProcessId=$($p.Id)").CommandLine -match '@game.args'){$null=$p.CloseMainWindow()}
    }
    # Wait for disconnect reservations and the final spectator sequence.
    Start-Sleep -Seconds ($grace+20)
    Assert-Running $ctl $version -Idle
    if($proc -and !$protocolOK){throw '增强握手或面板缺失'}
}
"$kind $Scene $version $Game $revision PASS；仅所列自动断言，真人观感未测"|Tee-Object "$base/assertions.txt"

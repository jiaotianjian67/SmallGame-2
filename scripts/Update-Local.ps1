#requires -Version 7.2
# 由 Deliver.ps1 传入已检查的候选。仅限本机原服，保留全部在用 ZIP。
param([string]$Version,[string]$Jar,[hashtable]$Hashes,[hashtable]$Games,[ValidatePattern('^0\.1\.0-rc\.[0-9]+$')][string]$FromVersion)
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$root=(Resolve-Path '.local/server').Path
$mods="$HOME/Desktop/.minecraft/versions/26.1.2-Fabric_0.19.3/mods"
$serverJar="$root/mods/smallgame.jar"
$packs="$root/world/smallgame/packs"
$target=$Hashes["smallgame-$Version.jar"]
. "$PSScriptRoot/FixedServer.ps1"
function Assert-Baseline($file,$current){
    if($current -notmatch '^0\.1\.0-rc\.(\d+)$' -or [int]$Matches[1] -ge [int]($Version.Split('.')[-1])){
        throw '服务器或客户端版本未知、同号不同内容或更高，停止替换'
    }
    if((File-Hash $file) -ne (File-Hash "dist/$current/smallgame-$current.jar")){throw '旧核心与归档不符'}
}
function Update-Desktop {
    $old=@(Get-ChildItem -LiteralPath $mods -File -Filter 'smallgame*.jar')
    if($old.Count -ne 1){throw '增强客户端核心不唯一'}
    $file=$old[0].FullName
    if((File-Hash $file) -eq $target){'增强客户端已是同一构建，跳过';return}
    if($old[0].Name -notmatch '^smallgame-(0\.1\.0-rc\.\d+)\.jar$'){throw '未知客户端 JAR'}
    Assert-Baseline $file $Matches[1]
    if(Get-CimInstance Win32_Process -Filter "Name='javaw.exe' OR Name='java.exe'"|Where-Object {$_.CommandLine -like '*26.1.2-Fabric_0.19.3*'}){
        throw '增强客户端运行中，保留进程，退出后重跑'
    }
    $backup=(New-Item -ItemType Directory "$(Split-Path $mods)/backups/before-$Version-$(Get-Date -Format yyyyMMdd-HHmmss)").FullName
    Copy-Item -LiteralPath $file -Destination $backup
    if((File-Hash "$backup/$($old[0].Name)") -ne (File-Hash $file)){throw '客户端备份失败'}
    $new="$mods/smallgame-$Version.jar"
    Copy-Item -LiteralPath $Jar -Destination "$backup/new.stage"
    if((File-Hash "$backup/new.stage") -ne $target){throw '客户端暂存失败'}
    [IO.File]::Move("$backup/new.stage",$new)
    try { [IO.File]::Move($file,"$backup/old.disabled") }
    catch { [IO.File]::Move($new,"$backup/new.failed");throw }
    if((File-Hash $new) -ne $target){throw '客户端更新校验失败'}
    "增强端仅替换 SmallGame，备份 $backup"
}
if(!$target -or (File-Hash $Jar) -ne $target){throw '候选摘要不符'}
$properties=Get-Content "$root/server.properties" -Raw
foreach($setting in 'server-ip=127.0.0.1','server-port=25585','level-name=world'){
    if($properties -notmatch ('(?m)^'+[regex]::Escape($setting)+'\s*$')){throw '原服配置不符'}
}
# Only opt in to replacement with an explicit, archived baseline and exact disk match.
$nextHashes=$Hashes
$changed=@()
if($FromVersion -and (File-Hash $serverJar) -ne $target){
    Assert-Baseline $serverJar $FromVersion
    $Hashes=@{}
    foreach($line in Get-Content "dist/$FromVersion/SHA256SUMS.txt"){
        if($line -match '^([a-f0-9]{64})\s+\*?(.+)$'){$Hashes[$Matches[2]]=$Matches[1]}
    }
    foreach($name in $Games.Values){
        if($name -notmatch '^[a-z0-9_-]+\.zip$' -or !$Hashes[$name] -or
            (File-Hash "dist/$FromVersion/$name") -ne $Hashes[$name] -or
            (File-Hash "dist/$Version/$name") -ne $nextHashes[$name]){throw '游戏包基线或目标摘要不符'}
        if($Hashes[$name] -ne $nextHashes[$name]){$changed+=$name}
    }
}
Assert-Packs
$ctl=Get-Controller
if((File-Hash $serverJar) -eq $target){
    Assert-Running $ctl $Version
    '原服已是同一构建，跳过停服'
    Update-Desktop
    return
}
if((Get-Content -LiteralPath $ctl.Log -Raw) -notmatch '(?m)- smallgame (0\.1\.0-rc\.\d+)\s*$'){throw '未知运行版本'}
$current=$Matches[1]
Assert-Baseline $serverJar $current
if(Get-ChildItem $root -Force -Recurse -Attributes ReparsePoint){throw '备份源包含链接'}
$stamp=Get-Date -Format yyyyMMdd-HHmmss
$backup="$PWD/.local/backups/before-$Version-$stamp"
$next="playrc$($Version.Split('.')[-1])_$stamp"
$node=(Get-Command node.exe).Source
if(!(Test-Path .local/fixed14.mjs) -or (Test-Path $backup) -or (Test-Path ".local/$next.cmds")){throw '启动器缺失或路径冲突'}
Assert-Running $ctl $current -Idle
$null=Get-Reply $ctl @('save-all flush') 'Saved the game'
Assert-Running $ctl $current -Idle
if((Get-Controller).ServerId -ne $ctl.ServerId){throw '原服进程变化'}
Add-Content -LiteralPath $ctl.Commands -Value 'stop' -Encoding ascii
Wait-Process -Id $ctl.ServerId -Timeout 60
if((Get-Content $ctl.Log -Tail 90|Out-String) -notmatch '(?s)Stopping server.*Saving players.*Saving worlds.*All dimensions are saved'){throw '未确认正常停服'}
Copy-Item -LiteralPath $root -Destination $backup -Recurse -Force
foreach($f in Get-ChildItem $root -Recurse -File -Force){
    if((File-Hash $f.FullName) -ne (File-Hash ($backup+$f.FullName.Substring($root.Length)))){throw '完整备份核验失败'}
}
"完整备份 $backup"
Assert-Packs
Assert-Baseline $serverJar $current
if(netstat -ano -p tcp|Select-String ':25585\s+.*LISTENING'){throw '端口已被占用'}
Copy-Item -LiteralPath $Jar -Destination "$root/mods/smallgame.stage"
if((File-Hash "$root/mods/smallgame.stage") -ne $target){throw '核心暂存失败'}
foreach($name in $changed){
    Copy-Item -LiteralPath "dist/$Version/$name" -Destination "$backup/$name.next"
    if((File-Hash "$backup/$name.next") -ne $nextHashes[$name]){throw '游戏包暂存不符'}
}
Assert-Packs
foreach($name in $changed){
    [IO.File]::Move("$backup/$name.next","$packs/$name",$true)
    "已升级 $name"
}
$Hashes=$nextHashes
Assert-Packs
[IO.File]::Move("$root/mods/smallgame.stage",$serverJar,$true)
$process=Start-Process -FilePath $node -ArgumentList @('.local/fixed14.mjs',$next) -WindowStyle Hidden -PassThru
for($i=0;$i -lt 120;$i++){
    Start-Sleep -Seconds 1
    if($process.HasExited){throw "启动失败，保留现场，备份 $backup"}
    if((Test-Path ".local/$next.log") -and (Select-String -Path ".local/$next.log" -Pattern '已启用 .* 个游戏维度')){break}
}
$ctl=Get-Controller
if((Split-Path $ctl.Log -Leaf) -ne "$next.log" -or (File-Hash $serverJar) -ne $target){throw '运行进程或核心异常'}
Assert-Running $ctl $Version
foreach($file in 'world/smallgame/dimensions.properties','launch.args','mods/fabric-api.jar'){
    if((File-Hash "$root/$file") -ne (File-Hash "$backup/$file")){throw "配置变化 $file"}
}
foreach($file in 'server.properties','world/smallgame-arenas.properties'){
    if(Compare-Object (Get-Content "$root/$file"|Where-Object {$_ -notmatch '^#'}) (Get-Content "$backup/$file"|Where-Object {$_ -notmatch '^#'})){throw "配置变化 $file"}
}
Update-Desktop

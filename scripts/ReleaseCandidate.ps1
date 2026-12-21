#requires -Version 7.2
# 只由主工作区调用。无参数打印计划；-Prepare 生成新交付；-Apply 另含本机更新、实机验收。
[CmdletBinding(DefaultParameterSetName='Plan')]
param(
 [Parameter(ParameterSetName='Build',Mandatory)][switch]$Prepare,
 [Parameter(ParameterSetName='Live',Mandatory)][switch]$Apply,
 [string]$PackSource,[string]$Evidence,[string]$PlazaSource,[string]$MapBaseline,[string]$PrebuiltSource,[string[]]$ChangedMaps,
 [ValidatePattern('^[a-z0-9_-]{1,40}$')][string]$Game,
 [ValidateSet('Lobby','Opening','Match','Recovery','HotReload','Network','MultiRoom','ConstructionLoad','Compatibility')]
 [string[]]$Scene=@('Opening'))
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
Set-Location "$PSScriptRoot/.."
if(!$Prepare -and !$Apply){'PLAN T3 → compat → dist + audit → 远程包 → 仅 -Apply 本机升级及指定实测 → Git 审查';return}
if($Apply -and !$Game){throw '实测需要指定 -Game'}
if((Get-Content build.gradle -Raw) -notmatch "(?m)^version\s*=\s*'(0\.[123]\.0-rc\.[1-9]\d*)'"){throw '非候选版'}
$version=$Matches[1]
$dest="$PWD/dist/$version"
$jar="smallgame-$version.jar"
function Check-Step([string[]]$Steps){
    node scripts/Workflow.mjs @Steps
    if($LASTEXITCODE){throw "检查失败 $Steps"}
}
if((git status --porcelain -- src build.gradle settings.gradle gradle gradlew gradlew.bat)){throw '核心源码或构建配置有未审改动，请先完成审查和本地提交'}
$head=git rev-parse HEAD
if($LASTEXITCODE){throw '无法确认基线'}
$existing=Test-Path $dest
if(!$existing){
    if(!$PackSource -or !$Evidence){throw '首次交付需要已核准的完整 ZIP 目录和含安装与回退、验证记录、指令树的 Markdown 目录'}
    $source=(Resolve-Path -LiteralPath $PackSource).Path
    if($source.StartsWith("$PWD\.local\server",[StringComparison]::OrdinalIgnoreCase)){throw '不能直接分发原服目录'}
    if(!(Get-ChildItem -LiteralPath $source -File -Filter '*.zip')){throw '没有游戏包'}
    foreach($file in '安装与回退.md','验证记录.md','指令树.md'){
        if(!(Test-Path -LiteralPath "$Evidence/$file" -PathType Leaf)){throw "缺少 $file"}
    }
}else{
    if($PackSource -or $Evidence){throw '已有版本只可复验，不可指定替换来源'}
    $source=$dest
}
# 在测试前固定交付输入，避免并行修改后把未验包带入交付。
$stage=(New-Item -ItemType Directory ".local/candidate-$([guid]::NewGuid())").FullName
Get-ChildItem -LiteralPath $source -File -Filter '*.zip'|Copy-Item -Destination $stage
if(Test-Path "$source/map-assets.txt"){
    . "$PSScriptRoot/MapAssets.ps1"
    $assets=@(Get-MapAssets $source)
    Install-MapAssets $assets $stage -Apply
    Copy-Item "$source/map-assets.txt" $stage
    if(@(Get-MapAssets $stage).Count -ne $assets.Count){throw '地图暂存异常'}
}
Check-Step @('T3')
Check-Step @('compat',$stage)
if((git rev-parse HEAD) -ne $head -or (git status --porcelain -- src build.gradle settings.gradle gradle gradlew gradlew.bat)){throw '构建期间源码发生变化'}
if(!$existing){
    Copy-Item -LiteralPath "build/libs/$jar" -Destination $stage
    foreach($file in '安装与回退.md','验证记录.md','指令树.md'){Copy-Item -LiteralPath "$Evidence/$file" -Destination $stage}
    if(!$PlazaSource -and (Test-Path "$source/plaza.txt")){$PlazaSource=$source}
    if($PlazaSource){
        . "$PSScriptRoot/Plaza.ps1"
        $plaza=Read-Plaza $PlazaSource
        foreach($key in $plaza.Keys){
            $to=Join-Path $stage $key
            [void][IO.Directory]::CreateDirectory((Split-Path $to))
            [IO.File]::Copy("$PlazaSource/$key",$to,$false)
        }
        Copy-Item "$PlazaSource/plaza.txt" $stage
        $null=Read-Plaza $stage
        Copy-Item "$stage/world/smallgame/hub-entrances.txt" $stage
    }else{
        Copy-Item -LiteralPath "$PSScriptRoot/winter-entrances.txt" -Destination "$stage/hub-entrances.txt"
    }
    Get-ChildItem -LiteralPath $stage -File|Sort-Object Name|ForEach-Object {
        "$((Get-FileHash -LiteralPath $_.FullName).Hash.ToLowerInvariant())  $($_.Name)"
    }|Set-Content "$stage/SHA256SUMS.txt" -Encoding utf8NoBOM
    $null=New-Item -ItemType Directory dist -Force
    [IO.Directory]::Move($stage,$dest)
}elseif((Get-FileHash "build/libs/$jar").Hash -ne (Get-FileHash "$dest/$jar").Hash){throw '同版 JAR 与干净构建不符，禁止替换'}
Check-Step @('audit')
& "$PSScriptRoot/Deliver.ps1" -PackageOnly:(!$Apply) -MapBaseline $MapBaseline -PrebuiltSource $PrebuiltSource -ChangedMaps $ChangedMaps
if($Apply){
    foreach($name in $Scene){& "$PSScriptRoot/LiveTest.ps1" -Scene $name -Game $Game -Run}
}else{'UNTESTED 本次未部署、未实测'}
node scripts/GitCheck.mjs check
if($LASTEXITCODE){throw '提交前检查失败'}
"交付 $version $head。核对证据、实际差异、未测项和回退后再提交、推送及创建或更新 Draft PR。"

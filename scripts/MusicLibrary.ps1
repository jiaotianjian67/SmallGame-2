# 本机资源包目录写入工具。仅处理用户已提供的 Ogg Vorbis 文件，不联网，不修改源文件。
param(
 [Parameter(Mandatory)][string]$Source,
 [Parameter(Mandatory)][string]$ResourcePacks
)
$ErrorActionPreference="Stop"
$root=Get-Item -LiteralPath $Source
$dest=Get-Item -LiteralPath $ResourcePacks
foreach($folder in $root,$dest){
 if(!$folder.PSIsContainer -or $folder.Attributes -band [IO.FileAttributes]::ReparsePoint){throw "需要普通目录"}
}
$target=Join-Path $dest.FullName "SmallGame-Tracks"
if((Test-Path $target) -and (!(Test-Path -LiteralPath "$target/.sg-library") -or ((Get-Item -Force -LiteralPath $target).Attributes -band [IO.FileAttributes]::ReparsePoint))){throw "保留已有目录"}
$index=[ordered]@{}
$labels=[ordered]@{}
$entries=@()
$total=0
foreach($group in "hall","ready","play","event"){
 $dir=Join-Path $root.FullName $group
 if(!(Test-Path -LiteralPath $dir)){continue}
 if((Get-Item -LiteralPath $dir).Attributes -band [IO.FileAttributes]::ReparsePoint){throw "拒绝链接"}
 foreach($scene in Get-ChildItem -LiteralPath $dir -Directory){
  if($scene.Name -cnotmatch "^[a-z][a-z0-9_]{0,23}$" -or $scene.Attributes -band [IO.FileAttributes]::ReparsePoint){throw "场景名或目录无效"}
  foreach($file in Get-ChildItem -LiteralPath $scene.FullName -File -Filter "*.ogg"){
   if($file.Attributes -band [IO.FileAttributes]::ReparsePoint -or $file.Name -cnotmatch '^([1-5])-(.{1,32})\.ogg$'){throw "曲名格式为 1-名称.ogg 至 5-名称.ogg"}
   $slot=$Matches[1];$title=$Matches[2]
   $total+=$file.Length
   if($file.Length -gt 32MB -or $total -gt 256MB -or $entries.Count -ge 256){throw "曲库超过预算"}
   $relative="music/$group/$($scene.Name)/$slot"
   $key=$relative.Replace('/','.')
   if($index.Contains($key)){throw "重复曲位 $key"}
   $codec=& ffprobe -v error -select_streams a:0 -show_entries stream=codec_name -of default=nw=1:nk=1 $file.FullName
   if($LASTEXITCODE -ne 0 -or $codec -ne 'vorbis'){throw "需要 Vorbis 音频 $title"}
   $index[$key]=@{replace=$true;sounds=@(@{name="smallgame:$relative";stream=$true})}
   $labels["smallgame.$key"]=$title
   $entries+=@{file=$file;relative=$relative;hash=(Get-FileHash -LiteralPath $file.FullName).Hash}
  }
 }
}
if(!$entries.Count){throw "尚无曲目，原曲库不变"}
$uid=[guid]::NewGuid().ToString("N")
$temp=Join-Path $dest.FullName ".sg-stage-$uid"
$assets="$temp/assets/smallgame"
New-Item -ItemType Directory -Path "$assets/lang" -Force|Out-Null
foreach($e in $entries){
 $to="$assets/sounds/$($e.relative).ogg"
 New-Item -ItemType Directory -Path (Split-Path -Parent $to) -Force|Out-Null
 Copy-Item -LiteralPath $e.file.FullName -Destination $to
 if((Get-FileHash -LiteralPath $to).Hash -ne $e.hash){throw "复制期间曲目变化"}
}
$index|ConvertTo-Json -Depth 6 -Compress|Set-Content -Encoding utf8 "$assets/sounds.json"
foreach($language in "zh_cn","en_us"){$labels|ConvertTo-Json -Compress|Set-Content -Encoding utf8 "$assets/lang/$language.json"}
'{"pack":{"min_format":[84,0],"max_format":[84,0],"description":"SmallGame · 自定义曲库"}}'|Set-Content -Encoding utf8 "$temp/pack.mcmeta"
$uid|Set-Content "$temp/.sg-library"
$old=Join-Path $dest.FullName ".sg-before-$uid"
if(Test-Path -LiteralPath $target){Rename-Item -LiteralPath $target -NewName ".sg-before-$uid"}
try{Rename-Item -LiteralPath $temp -NewName "SmallGame-Tracks"}
catch{if(Test-Path -LiteralPath $old){Rename-Item -LiteralPath $old -NewName "SmallGame-Tracks"};throw}
"曲库 $($entries.Count) 首，$total 字节。启用 SmallGame-Tracks 或 F3+T 重载。"

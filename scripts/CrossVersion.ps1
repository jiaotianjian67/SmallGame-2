#requires -Version 7.0
[CmdletBinding(DefaultParameterSetName='Prepare')]
param(
    [Parameter(Mandatory,ParameterSetName='Prepare')][string]$Output,
    [Parameter(Mandatory,ParameterSetName='Prepare')][string]$Cache,
    [Parameter(Mandatory,ParameterSetName='Verify')][string]$CheckServer
)
$ErrorActionPreference = 'Stop'
$locked = @{
    viafabric = @{
        Name = 'ViaFabric-0.4.22+207-26.x.jar'
        Hash = 'F2B52A4E4420914F147D869A4E89A56722A45866A9B898EC509F6C072339EB85'
    }
    viabackwards = @{
        Name = 'ViaBackwards-5.13.2.jar'
        Hash = '160582B694CEB3353BCAEC726BAB11570C52B5349E5DEC457F2CE8263C00DC85'
    }
}

if ($PSCmdlet.ParameterSetName -eq 'Prepare') {
    if (Test-Path -LiteralPath $Output) { throw '请指定尚不存在的输出目录' }
    $payload = @{}
    foreach ($mod in $locked.Values) {
        $bytes = [IO.File]::ReadAllBytes((Resolve-Path -LiteralPath (Join-Path $Cache $mod.Name)).Path)
        $stream = [IO.MemoryStream]::new($bytes)
        try {
            if ((Get-FileHash -InputStream $stream -Algorithm SHA256).Hash -ne $mod.Hash) {
                throw "SHA256 不符 $($mod.Name)"
            }
        } finally { $stream.Dispose() }
        $payload[$mod.Name] = $bytes
    }
    $CheckServer = (New-Item -ItemType Directory -Path $Output).FullName
    $mods = (New-Item -ItemType Directory -Path (Join-Path $CheckServer mods)).FullName
    foreach ($name in $payload.Keys) {
        [IO.File]::WriteAllBytes((Join-Path $mods $name), $payload[$name])
    }
}

# 读取 Fabric 元数据，重命名的顶层 JAR 也参与检查。
$seen = @{}
foreach ($jar in Get-ChildItem -LiteralPath (Join-Path $CheckServer mods) -File -Filter '*.jar') {
    $zip = [IO.Compression.ZipFile]::OpenRead($jar.FullName)
    try {
        $entry = $zip.GetEntry('fabric.mod.json')
        if (!$entry) { continue }
        $reader = [IO.StreamReader]::new($entry.Open())
        try { $id = ($reader.ReadToEnd() | ConvertFrom-Json -AsHashtable).id }
        finally { $reader.Dispose() }
    } finally { $zip.Dispose() }
    if ($id -in 'viaversion','viafabricplus') { throw "重复协议转换或客户端组件 $jar" }
    if (!$id -or !$locked.ContainsKey($id)) { continue }
    if ($seen[$id] -or (Get-FileHash -LiteralPath $jar.FullName).Hash -ne $locked[$id].Hash) {
        throw "组件重复或摘要不符 $jar"
    }
    $seen[$id] = $true
}
foreach ($id in $locked.Keys) {
    if (!$seen[$id]) { throw "缺少 $id" }
}
'ViaFabric + ViaBackwards 校验通过'

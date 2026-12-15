# Run gradlew paths assemble first. Only uses the isolated loopback server and local build.
[CmdletBinding()]
param(
    [ValidateSet('Vanilla','Enhanced','Both')][string]$Mode = 'Both',
    [ValidateRange(1,65535)][int]$Port = 25585,
    [ValidateRange(1,3)][int]$Scale = 2,
    [switch]$PrepareOnly
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot\..").Path
$launcher = "$env:APPDATA\.minecraft\runtime\java-runtime-epsilon\bin\java.exe"
if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\java.exe")) {
    $release = Get-Content "$env:JAVA_HOME\release" -ErrorAction SilentlyContinue
    if ($release -match '^JAVA_VERSION="25') { $launcher = "$env:JAVA_HOME\bin\java.exe" }
}
if (!(Test-Path $launcher)) { throw "Java 25 required" }
$loom = "$HOME\.gradle\caches\fabric-loom"
$mc = "$loom\26.1.2"
$meta = Get-Content "$mc\mojang_minecraft_info.json" -Raw | ConvertFrom-Json
$runtime = (Get-Content "$root\.local\client.cp" -Raw).Trim() -split ';'
function Resolve-ClientLibrary([string]$Name) {
    $found = @($runtime | Where-Object { [IO.Path]::GetFileName($_) -eq $Name })
    if ($found.Count -ne 1 -or !(Test-Path $found[0])) { throw "Check Gradle paths task for $Name" }
    return $found[0]
}
$assetIndex = "26.1.2-$($meta.assetIndex.id)"
if (!(Test-Path "$loom\assets\indexes\$assetIndex.json")) { throw 'Missing local game assets' }
$client = "$mc\minecraft-client.jar"
if ((Get-FileHash -Algorithm SHA1 -LiteralPath $client).Hash -ne $meta.downloads.client.sha1) {
    throw 'Mojang client digest mismatch'
}
$libraries = @($client)
foreach ($art in $meta.libraries.downloads.artifact) {
    if ($art.path -match 'natives-(windows-(arm64|x86)|linux|macos)|native-(epoll|kqueue)-|java-objc') { continue }
    $library = Resolve-ClientLibrary (Split-Path $art.path -Leaf)
    if ((Get-FileHash -Algorithm SHA1 -LiteralPath $library).Hash -ne $art.sha1) {
        throw "Game library digest mismatch $library"
    }
    $libraries += $library
}

function Start-IsolatedClient([string]$Name) {
    $folder = Join-Path "$root\.local\clients" "$Name-$(Get-Date -Format yyyyMMdd-HHmmssfff)"
    New-Item -Path $folder -ItemType Directory -Force | Out-Null
    $classpath = $libraries
    $main = $meta.mainClass
    if ($Name -eq 'SGEnhanced') {
        $main = 'net.fabricmc.loader.impl.launch.knot.KnotClient'
        $classpath += @($runtime | Where-Object {
            [IO.Path]::GetFileName($_) -match '^(fabric-loader-0\.19\.3|asm(-analysis|-commons|-tree|-util)?-[0-9].*|sponge-mixin-.*|mixinextras-fabric-.*)\.jar$'
        })
        $mods = New-Item -ItemType Directory -Path "$folder\mods"
        Copy-Item -LiteralPath (Resolve-ClientLibrary 'fabric-api-0.154.0+26.1.2.jar') -Destination $mods.FullName
        $jar = @(Get-ChildItem "$root\build\libs" -Filter '*.jar' -File | Where-Object { $_.Name -notmatch '-(sources|javadoc)\.jar$' })
        if ($jar.Count -ne 1) { throw 'Expected one runtime JAR in build/libs' }
        Copy-Item -LiteralPath $jar[0].FullName -Destination $mods.FullName
    }
    @(
        'version:4790','lang:zh_cn','renderDistance:3','simulationDistance:5','maxFps:30',
        'enableVsync:false','graphicsMode:0','particles:2','mipmapLevels:0','bobView:false',
        'soundCategory_master:0.0','onboardAccessibility:false','skipMultiplayerWarning:true',
        'pauseOnLostFocus:false','tutorialStep:none','joinedFirstServer:true',"guiScale:$Scale"
    ) | Set-Content -Encoding ascii "$folder\options.txt"
    $arguments = @(
        '-Xms256m','-Xmx1152m','-XX:ActiveProcessorCount=3','-XX:+UseG1GC','--enable-native-access=ALL-UNNAMED',
        '-Dfile.encoding=UTF-8','-Djdk.net.unixdomain.tmpdir=./no-uds-on-windows','-cp',($classpath -join ';'),$main,
        '--gameDir',$folder,'--assetsDir',"$loom\assets",'--assetIndex',$assetIndex,
        '--version','26.1.2','--username',$Name,'--accessToken','0',
        '--width','900','--height','540','--quickPlayMultiplayer',"127.0.0.1:$Port"
    )
    $argfile = @($arguments | ForEach-Object { '"' + $_.Replace('\','/') + '"' })
    [IO.File]::WriteAllLines("$folder\game.args",[string[]]$argfile,[Text.UTF8Encoding]::new($false))
    if ($PrepareOnly) { Write-Output "Prepared $folder"; return }
    $process = Start-Process -WindowStyle Hidden -FilePath $launcher -ArgumentList '@game.args' -WorkingDirectory $folder -PassThru -RedirectStandardOutput "$folder\stdout.log" -RedirectStandardError "$folder\stderr.log"
    [pscustomobject]@{Name=$Name;ProcessId=$process.Id;Directory=$folder}
}
if ($Mode -ne 'Enhanced') { Start-IsolatedClient 'SGVanilla' }
if ($Mode -eq 'Both' -and !$PrepareOnly) { Start-Sleep -Seconds 10 }
if ($Mode -ne 'Vanilla') { Start-IsolatedClient 'SGEnhanced' }

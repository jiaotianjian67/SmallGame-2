# PowerShell 7. Local disposable Fabric test server only.
param([switch]$Empty,[switch]$AcceptEula,[string]$Jar)
$ErrorActionPreference='Stop'
$project = Split-Path $PSScriptRoot -Parent
$run = Join-Path $project '.local/server'
$java = "$env:APPDATA/.minecraft/runtime/java-runtime-epsilon/bin/java.exe"
if ($env:JAVA_HOME) { $java = Join-Path $env:JAVA_HOME 'bin/java.exe' }
$loom = "$HOME/.gradle/caches/fabric-loom/26.1.2"
$paths = (Get-Content -Raw -LiteralPath (Join-Path $project '.local/server.cp')).Trim().Split(';')
$api = @($paths | Where-Object { [IO.Path]::GetFileName($_) -eq 'fabric-api-0.154.0+26.1.2.jar' })
if ($api.Count -ne 1) { throw 'Run gradlew paths with the pinned Fabric dependencies first.' }
$bundle = [IO.Compression.ZipFile]::OpenRead("$loom/minecraft-server.jar")
try {
    $reader = [IO.StreamReader]::new($bundle.GetEntry('META-INF/libraries.list').Open())
    $libs = $reader.ReadToEnd().Trim().Split([char]10) | ForEach-Object { [IO.Path]::GetFileName($_.Trim()) }
    $reader.Dispose()
} finally { $bundle.Dispose() }
$classpath = @($paths | Where-Object {
    $name = [IO.Path]::GetFileName($_)
    $name -in $libs -or $name -match '^(fabric-loader-0\.19\.3|asm-.*|sponge-mixin-.*|mixinextras-fabric-.*)\.jar$'
})
$classpath += "$loom/minecraft-extracted_server.jar"
foreach ($path in $classpath) { if (!(Test-Path -LiteralPath $path)) { throw "Missing $path" } }
if (!$Empty) {
    if (!$Jar) {
        $files = @(Get-ChildItem (Join-Path $project 'build/libs') -Filter 'smallgame-*.jar' -File | Where-Object Name -NotMatch '-(sources|javadoc)\.jar$')
        if ($files.Count -ne 1) { throw 'Specify -Jar <path> or run gradlew clean build.' }
        $Jar = $files[0].FullName
    }
    $Jar = (Resolve-Path -LiteralPath $Jar).Path
}
New-Item -ItemType Directory -Force -Path "$run/mods" | Out-Null
Push-Location $run
try {
    if ($AcceptEula) { Set-Content eula.txt 'eula=true' -Encoding ascii }
    if (!(Test-Path eula.txt) -or !(Select-String -Path eula.txt -Pattern '^eula=true$' -Quiet)) {
        throw 'Read https://aka.ms/MinecraftEULA first. Use -AcceptEula only if you agree.'
    }
    Copy-Item -LiteralPath $api[0] -Destination 'mods/fabric-api.jar' -Force
    if ($Empty) {
        if (Test-Path 'mods/smallgame.jar') { throw 'Empty check requires a clean test directory.' }
    } else {
        Copy-Item -LiteralPath $Jar -Destination 'mods/smallgame.jar' -Force
        Write-Host "SmallGame SHA-256 $((Get-FileHash mods/smallgame.jar).Hash)"
    }
    $world = if ($Empty) { 'empty-check' } else { 'world' }
    Set-Content server.properties -Encoding ascii -Value @"
server-ip=127.0.0.1
server-port=25585
online-mode=false
enforce-secure-profile=false
enable-query=false
enable-rcon=false
level-name=$world
level-type=minecraft:flat
generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains","structure_overrides":[]}
generate-structures=false
difficulty=peaceful
view-distance=3
simulation-distance=3
spawn-protection=0
pause-when-empty-seconds=-1
max-players=12
"@
    $cp = ($classpath -join ';').Replace('\','/')
    Set-Content 'launch.args' -Encoding utf8NoBOM -Value @"
-Xms192M
-Xmx800M
-XX:ActiveProcessorCount=3
-Dfile.encoding=UTF-8
-Djava.awt.headless=true
-Djdk.net.unixdomain.tmpdir=./no-uds-on-windows
-cp
"$cp"
net.fabricmc.loader.impl.launch.knot.KnotServer
nogui
"@
    & $java '@launch.args'
    if ($LASTEXITCODE) { throw "Server exited $LASTEXITCODE" }
    # Vanilla can return zero after logging a fatal startup error.
    if (!(Select-String -Path 'logs/latest.log' -Pattern 'Server thread/INFO\]: Done \(' -Quiet) -or
        (Select-String -Path 'logs/latest.log' -SimpleMatch 'Encountered an unexpected exception' -Quiet)) {
        throw 'Server failed to start or crashed. Check .local/server/logs/latest.log.'
    }
} finally { Pop-Location }

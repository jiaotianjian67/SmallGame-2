param(
    [Parameter(Mandatory)][string]$Core,
    [Parameter(Mandatory)][string]$Dependencies,
    [Parameter(Mandatory)][string]$Jdk,
    [string]$PackageDir='releases/1.0.0/candidate-04'
)
$ErrorActionPreference='Stop'
$jar=(Resolve-Path $Core).Path
$libs=((Get-Content $Dependencies -Raw).Trim() -split ';' | Where-Object {
    $_ -match '\.jar$' -and (Split-Path $_ -Leaf) -notmatch '^smallgame-'
}) -join ';'
$jdkPath=(Resolve-Path $Jdk).Path
Push-Location (Join-Path $PSScriptRoot '..')
try{
    $zip=Join-Path $PackageDir 'blockrain.zip'
    $hash=(Get-FileHash $zip).Hash.ToLowerInvariant()
    if((Get-Content (Join-Path $PackageDir SHA256SUMS.txt) -Raw).Trim() -cne "$hash  blockrain.zip"){throw 'ZIP SHA mismatch'}
    if((Split-Path $PackageDir -Leaf) -in 'candidate-02','candidate-03'){
        function Read-BlockRainArchive([string]$path){
            $archive=[IO.Compression.ZipFile]::OpenRead((Resolve-Path $path).Path)
            try{
                $result=@{}
                if($archive.Entries.Count -ne 4){throw 'Expected four files'}
                foreach($entry in $archive.Entries){
                    $reader=[IO.StreamReader]::new($entry.Open())
                    try{$result[$entry.FullName]=ConvertFrom-Json $reader.ReadToEnd() -AsHashtable}
                    finally{$reader.Dispose()}
                }
                foreach($name in 'manifest.json','arena.json','rules.json','views.json'){
                    if(!$result.ContainsKey($name)){throw "Missing $name"}
                }
                return $result
            }finally{$archive.Dispose()}
        }
        if((Split-Path $PackageDir -Leaf) -eq 'candidate-03'){
            $old=Read-BlockRainArchive 'releases/1.0.0/candidate-02/blockrain.zip'
            $new=Read-BlockRainArchive $zip
            $old['arena.json'].radiusSteps=$new['arena.json'].radiusSteps
            $old['rules.json'].zones.stages[0].percent=3
            $old['rules.json'].zones.stages[1].percent=4
        }else{
            $old=Read-BlockRainArchive 'releases/1.0.0/candidate-01/blockrain.zip'
            $new=Read-BlockRainArchive $zip
            $zones=$new['rules.json'].zones
            if($zones.ContainsKey('material') -or ($zones.materials.material -join ',') -cne 'anvil,pointed_dripstone' -or
               ($zones.materials.weight -join ',') -ne '95,5'){throw 'Wrong material selection'}
            $old['rules.json'].zones.Remove('material')
            $zones.Remove('materials')
            $m=$new['manifest.json']
            if($m.icon -cne 'minecraft:anvil' -or $m.requires -cnotcontains 'effects:zone_materials'){throw 'Missing icon or capability'}
            $m.icon=$old['manifest.json'].icon
            $m.requires=@($m.requires | Where-Object {$_ -cne 'effects:zone_materials'})
        }
        foreach($key in $old.Keys){
            if((ConvertTo-Json $old[$key] -Depth 20 -Compress) -cne (ConvertTo-Json $new[$key] -Depth 20 -Compress)){
                throw "Unexpected gameplay change in $key"
            }
        }
        Write-Output 'PASS expected archive delta'
    }
    $classes=Join-Path $PSScriptRoot ('classes-'+[guid]::NewGuid().ToString('N'))
    try{
        & "$jdkPath/bin/javac.exe" -proc:none -encoding UTF-8 -cp "$jar;$libs" -d $classes tests/Check.java
        if($LASTEXITCODE){throw 'compile failed'}
        & "$jdkPath/bin/java.exe" -ea -cp "$classes;$jar;$libs" io.github.jiaotianjian67.smallgame.Check $zip
        if($LASTEXITCODE){throw 'test failed'}
    }finally{
        if((Test-Path $classes) -and (Resolve-Path $classes).Path -eq $classes){
            Remove-Item -LiteralPath $classes -Recurse -Force
        }
    }
}finally{Pop-Location}

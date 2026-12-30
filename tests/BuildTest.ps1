# Test the production release gate with synthetic settings outside the app sources.
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
. "$root/protect.ps1"
function Assert-Rejected([scriptblock]$Action,[string]$Expected) {
    try{& $Action | Out-Null}
    catch {
        if($_.Exception.Message -match $Expected){return}
        throw 'Unexpected build guard failure'
    }
    throw 'Build guard should have refused these inputs'
}
$base=Join-Path $root "build/tests/fixture-$([guid]::NewGuid().ToString('N'))"
$assets=Join-Path $base 'private/assets'
New-Item -ItemType Directory -Path $assets -Force | Out-Null
Push-Location $base
try{
    $personal="id=12"+[char]10+"hash="+('b'*32)
    [IO.File]::WriteAllText("$assets/telegram.properties",$personal)
    # Even with both legacy files present, no public configuration may be packaged.
    [IO.File]::WriteAllText("$assets/release-telegram.properties",$personal)
    foreach($manual in @($true,$false)){
        $public=Get-ClientBuild $false $manual '1.1.0'
        if($public.Bundle -or $public.File -cne 'build/github-1.1.0/assets/nvghTV.apk' -or $public.Version -cne '1.1.0'){
            throw 'Unexpected public build settings'
        }
    }
    Assert-Rejected {Get-ClientBuild $true $true '1.1.0'} 'Incompatible'
    $friends=Get-ClientBuild $true $false '1.1.0'
    if(!$friends.Bundle -or $friends.File -cne 'private/friends/nvghTV-1.1.0-friends.apk' -or $friends.Version -cne '1.1.0-friends'){
        throw 'Unexpected friends build settings'
    }
    $key=New-ClientEnvelope $base
    if(!$key -or !(Test-Path -LiteralPath 'client.bin')){throw 'Missing test envelope'}
    Copy-Item -LiteralPath "$root/verify-source.ps1" -Destination $base
    [IO.File]::WriteAllText("$base/README.md","# nvghTV")
    Assert-Rejected {& "$base/verify-source.ps1"} 'AI-assisted development'
    Write-Output 'OK: public build excludes parameters, private output isolated, conflicting options and missing AI credit blocked'
}finally{
    Pop-Location
    foreach($name in 'private/assets/telegram.properties','private/assets/release-telegram.properties','client.bin','verify-source.ps1','README.md'){
        $path=Join-Path $base $name
        if(Test-Path -LiteralPath $path){Remove-Item -LiteralPath $path}
    }
    foreach($dir in $assets,"$base/private",$base){[IO.Directory]::Delete($dir)}
}

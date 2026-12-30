function Read-ClientSettings([string]$Path) {
    if(!(Test-Path -LiteralPath $Path -PathType Leaf)){throw "Telegram application settings missing: $Path"}
    $settings=@{}
    foreach($line in [IO.File]::ReadAllLines((Resolve-Path -LiteralPath $Path))) {
        if($line -cmatch '^(id|hash)=(.+)$'){$settings[$Matches[1]]=$Matches[2].Trim()}
    }
    if($settings.id -notmatch '^[1-9][0-9]{0,9}$' -or [long]$settings.id -gt 2147483647 -or $settings.hash -notmatch '^[0-9a-f]{32}$'){
        throw 'Invalid Telegram application settings'
    }
    return $settings
}

# Only an explicitly requested local build can package configuration.
function Get-ClientBuild([bool]$Personal,[bool]$Manual,[string]$Version) {
    if($Personal -and $Manual){throw 'Incompatible build options'}
    if($Version -cnotmatch '^\d+\.\d+\.\d+$'){throw 'Invalid version'}
    if($Personal){
        return @{ Bundle=$true; Version="$Version-friends"; File="private/friends/nvghTV-$Version-friends.apk" }
    }
    return @{ Bundle=$false; Version=$Version; File="build/github-$Version/assets/nvghTV.apk" }
}

function New-ClientEnvelope([string]$Directory) {
    $conf=Read-ClientSettings 'private/assets/telegram.properties'
    $key=[byte[]]::new(32)
    $nonce=[byte[]]::new(12)
    [Security.Cryptography.RandomNumberGenerator]::Fill($key)
    [Security.Cryptography.RandomNumberGenerator]::Fill($nonce)
    $raw=[Text.Encoding]::ASCII.GetBytes($conf.id+[char]10+$conf.hash)
    $ct=[byte[]]::new($raw.Length)
    $tag=[byte[]]::new(16)
    $aad=[Text.Encoding]::ASCII.GetBytes('tv.nvgh/build/v1')
    $aes=[Security.Cryptography.AesGcm]::new($key)
    try{
        $aes.Encrypt($nonce,$raw,$ct,$tag,$aad)
        [IO.File]::WriteAllBytes("$Directory/client.bin",[byte[]]($nonce+$ct+$tag))
        return [Convert]::ToBase64String($key)
    }finally{
        $aes.Dispose()
        [Array]::Clear($raw,0,$raw.Length)
        [Array]::Clear($key,0,$key.Length)
    }
}

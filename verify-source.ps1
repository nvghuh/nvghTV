#requires -Version 7.2
param([string]$Archive)
$ErrorActionPreference='Stop'
$root=$PSScriptRoot
$attribution='**Разработано с помощью ИИ (AI-assisted development).** Проект создан Nervigerhund с использованием ChatGPT для написания кода, проектирования интерфейса и подготовки документации.'
$readme=[IO.File]::ReadAllLines("$root/README.md")
if($readme -cnotcontains $attribution){throw 'Restore the AI-assisted development credit in README.md.'}

# Only files needed to build, test and document the app may enter the source ZIP.
$files=@('.gitignore','README.md','nvghTV-player.png','settings.gradle','build.gradle',
         'build.ps1','test.ps1','fetch-tdlib.ps1','protect.ps1','zxing.ps1','verify-source.ps1',
         'proguard-rules.pro','src/main/AndroidManifest.xml')
foreach($part in 'src/main/java','src/main/res','tests'){
    foreach($item in Get-ChildItem -LiteralPath "$root/$part" -Recurse -File -Force){
        $path=[IO.Path]::GetRelativePath($root,$item.FullName).Replace('\','/')
        if($path -cne 'tests/BuildTest.ps1' -and $path -cnotmatch '^(?:(?:src/main/java|tests)/[\w/]+\.java|src/main/res/(?:drawable[-\w]*/\w+\.png|raw/notices\.txt))$'){
            throw "Unexpected source file in $part"
        }
        $files+=$path
    }
}
if(Test-Path -LiteralPath "$root/src/main/assets"){throw 'Do not bundle assets from the source tree.'}
$privateValues=@()
foreach($name in 'telegram','release-telegram'){
    $path="$root/private/assets/$name.properties"
    if(Test-Path -LiteralPath $path){
        foreach($line in [IO.File]::ReadAllLines($path)){
            if($line -match '^(?:id|hash)=(.+)$' -and $Matches[1].Trim().Length -ge 6){$privateValues+=$Matches[1].Trim()}
        }
    }
}
foreach($file in $files){
    $item=Get-Item -LiteralPath "$root/$file" -Force
    if($item.Attributes -band [IO.FileAttributes]::ReparsePoint){throw "Linked source: $file"}
    $body=[Text.Encoding]::UTF8.GetString([IO.File]::ReadAllBytes($item.FullName))
    foreach($value in $privateValues){
        if($body.Contains($value,[StringComparison]::OrdinalIgnoreCase)){throw "Private Telegram setting in $file"}
    }
    if($file.EndsWith('.png')){continue}
    if($body -match '(?i)\b[0-9a-f]{32}\b|-----BEGIN [A-Z ]*PRIVATE KEY-----|github_pat_[a-z0-9_]{20,}|gh[pousr]_[0-9a-z]{24,}|tg://login\?token=[\w_-]{16,}|NVGH_WRAP_KEY\s*=\s*"[A-Za-z0-9+/]{40,}'){
        throw "Possible secret in $file"
    }
}
if((Test-Path -LiteralPath "$root/.git") -and (Get-Command git -ErrorAction SilentlyContinue)){
    $tracked=git -C $root ls-files
    if($LASTEXITCODE){throw 'Could not verify Git index'}
    if($tracked -match '(?i)(^|/)(private|build|captures)/|(^|/)\.env($|\.)|\.(apk|jks|keystore|p12|pfx|pass|pem|key|properties|bin|aab|zip)$'){
        throw 'Review private or generated files in the Git index'
    }
}
Write-Host "OK: README attribution and $($files.Count) public source files checked"
if($Archive){
    $out=[IO.Path]::GetFullPath($Archive)
    $stream=[IO.File]::Open($out,[IO.FileMode]::CreateNew,[IO.FileAccess]::Write)
    try{
        $zip=[IO.Compression.ZipArchive]::new($stream,[IO.Compression.ZipArchiveMode]::Create)
        try{
            foreach($file in $files){
                [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,"$root/$file",$file)
            }
        }finally{$zip.Dispose()}
    }finally{$stream.Dispose()}
    Write-Host "Source archive: $out"
}

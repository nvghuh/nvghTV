# Resolve the same pinned Java/Android artifact for javac, R8 and the offline tests.
function Get-QRCodeLibrary {
    $expected='9BE8C1E5D2D2A155DA6F64D3071128BB54D2C7725913079A3F7CA530BC9BAEDC'
    $file='core-3.5.0.jar'
    $cached="$PSScriptRoot/build/$file"
    $locations=@($cached)
    if($env:STUDIO_HOME){$locations+="$env:STUDIO_HOME/plugins/android/lib/$file"}
    $locations+=@("$env:ProgramFiles/Android/Android Studio/plugins/android/lib/$file")
    $locations+=(Get-ChildItem "$HOME/.gradle/caches/modules-2/files-2.1/com.google.zxing/core/3.5.0" -Filter $file -Recurse -ErrorAction SilentlyContinue).FullName
    foreach($path in $locations) {
        if($path -and (Test-Path -LiteralPath $path) -and (Get-FileHash -LiteralPath $path).Hash -eq $expected) {
            return (Resolve-Path -LiteralPath $path).Path
        }
    }
    New-Item -ItemType Directory -Force "$PSScriptRoot/build" | Out-Null
    Invoke-WebRequest "https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.0/$file" -OutFile $cached
    if((Get-FileHash $cached).Hash -ne $expected){throw 'ZXing SHA-256 mismatch'}
    return $cached
}

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$hashes = @{
    'arm64-v8a' = 'F692FB945726E11D62E6B5C8A4645CD89F505297DD0D36EE6655DCD285CBAA1C'
    'armeabi-v7a' = '9A3F8CC19037AC294DCEA611D4DF7AEAD8B4CFA3DE740B0CEC801389DF77AB86'
}
foreach ($arch in $hashes.Keys) {
    $dest = "src/main/jniLibs/$arch"
    $name = "tdlib-jni-android-$arch.tar.zst"
    New-Item -ItemType Directory -Force -Path $dest,build | Out-Null
    if (!(Test-Path "build/$name")) {
        Invoke-WebRequest -Uri "https://github.com/td-kmp/td-pack/releases/download/v1.8.71/$name" -OutFile "build/$name"
    }
    if ((Get-FileHash "build/$name" -Algorithm SHA256).Hash -ne $hashes[$arch]) { throw "Invalid TDLib archive: $name" }
    tar -xf "build/$name" -C $dest --strip-components 2 ./lib/libtdjsonjava.so
    if ($LASTEXITCODE) { throw "Failed to unpack $name" }
}

#requires -Version 7.2
param([switch]$Release, [Alias("Friends")][switch]$Personal, [switch]$Manual)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
& "$PSScriptRoot/verify-source.ps1"
. "$PSScriptRoot/zxing.ps1"
. "$PSScriptRoot/protect.ps1"
$zxing=Get-QRCodeLibrary
$sdk=if ($env:ANDROID_HOME){$env:ANDROID_HOME}else{"$HOME\AppData\Local\Android\Sdk"}
$bt="$sdk\build-tools\36.0.0"
$jar="$sdk\platforms\android-36\android.jar"
function Invoke-BuildTool($tool) {
    & $tool @args
    if($LASTEXITCODE){throw "$tool failed"}
}
if (!(Test-Path 'src/main/jniLibs/arm64-v8a/libtdjsonjava.so') -or !(Test-Path 'src/main/jniLibs/armeabi-v7a/libtdjsonjava.so')) {
    & "$PSScriptRoot\fetch-tdlib.ps1"
}
$out="build\run-$(Get-Date -Format yyyyMMddHHmmssfff)"
New-Item -ItemType Directory -Force "$out\classes","$out\dex","$out\generated" | Out-Null
$gradle=Get-Content build.gradle -Raw
$versionCode=[regex]::Match($gradle,'versionCode\s+(\d+)').Groups[1].Value
$version=[regex]::Match($gradle,"versionName\s+'([0-9.]+)'").Groups[1].Value
$mode=Get-ClientBuild $Personal.IsPresent $Manual.IsPresent $version
$version=$mode.Version
Invoke-BuildTool "$bt\aapt2.exe" compile --dir src/main/res -o "$out\res.zip"
(Get-Content src/main/AndroidManifest.xml -Raw).Replace('<manifest ', '<manifest package="tv.nvgh" ') | Set-Content "$out\AndroidManifest.xml" -Encoding utf8
$assetArgs=@()
$wrap=''
if ($mode.Bundle) {
    $assets=(New-Item -ItemType Directory "$out/assets").FullName
    $wrap=New-ClientEnvelope $assets
    if(!$wrap){throw 'Missing private configuration'}
    $assetArgs=@('-A',$assets)
}
$generated="package tv.nvgh; final class BuildConfig { static final String NVGH_WRAP_KEY = `"$wrap`"; }"
Set-Content -Path "$out/generated/BuildConfig.java" -Value $generated -Encoding utf8
Invoke-BuildTool "$bt\aapt2.exe" link -I $jar --manifest "$out\AndroidManifest.xml" --min-sdk-version 23 --target-sdk-version 35 --version-code $versionCode --version-name $version --java "$out\generated" @assetArgs -o "$out\base.apk" "$out\res.zip"
$src=(Get-ChildItem src/main/java,"$out\generated" -Recurse -Filter *.java).FullName
Invoke-BuildTool javac -encoding UTF-8 --release 8 -classpath "$jar;$zxing" -d "$out\classes" @src
Invoke-BuildTool jar cf "$out\code.jar" -C "$out\classes" .
Invoke-BuildTool java -cp "$bt/lib/d8.jar" com.android.tools.r8.R8 --release --lib $jar --min-api 23 --pg-conf proguard-rules.pro --pg-map-output "$out/mapping.txt" --output "$out/dex" "$out/code.jar" $zxing
foreach($arch in 'arm64-v8a','armeabi-v7a') {
    New-Item -ItemType Directory -Force "$out\lib\$arch" | Out-Null
    Copy-Item "src\main\jniLibs\$arch\libtdjsonjava.so" "$out\lib\$arch"
}
Invoke-BuildTool jar uf "$out\base.apk" -C "$out\dex" classes.dex -C $out lib
Invoke-BuildTool "$bt\zipalign.exe" -f -P 16 4 "$out\base.apk" "$out\aligned.apk"
$apk = if($Release){ $mode.File } elseif($mode.Bundle){ 'private/friends/nvghTV-debug.apk' } else { 'nvghTV-debug.apk' }
if ($Release) {
    $d='private/signing'
    Invoke-BuildTool "$bt\apksigner.bat" sign --v4-signing-enabled false --ks "$d/legacy.p12" --ks-pass "file:$d/key.pass" --next-signer --ks "$d/release.p12" --ks-pass "file:$d/key.pass" --lineage "$d/lineage" --rotation-min-sdk-version 28 --out "$out\signed.apk" "$out\aligned.apk"
} else {
    Invoke-BuildTool "$bt\apksigner.bat" sign --v4-signing-enabled false --ks "$HOME\.android\debug.keystore" --ks-pass pass:android --out "$out\signed.apk" "$out\aligned.apk"
}
Invoke-BuildTool "$bt\apksigner.bat" verify --verbose "$out\signed.apk"
$contents = & jar tf "$out\signed.apk"
$packaged=@($contents | Where-Object {$_ -match '^assets/.+'})
if ($LASTEXITCODE -or ($wrap -and ($packaged.Count -ne 1 -or $packaged[0] -ne 'assets/client.bin')) -or (!$wrap -and $packaged.Count)) {throw 'Unexpected assets in build'}
if($mode.Bundle -ne [bool]$wrap -or ($mode.Bundle -and !$apk.StartsWith('private/'))){throw 'Invalid output channel'}
if($Release -or $mode.Bundle){New-Item -ItemType Directory -Force (Split-Path -Parent $apk) | Out-Null}
Copy-Item "$out\signed.apk" $apk -Force
if($Release -and !$mode.Bundle){
    $digest=(Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant()
    [IO.File]::WriteAllText((Resolve-Path $apk).Path+'.sha256',"$digest  nvghTV.apk`n",[Text.Encoding]::ASCII)
}
& "$bt\aapt.exe" dump badging $apk | Select-String 'package:|native-code|leanback-launchable|sdkVersion'
Get-FileHash $apk | Format-List Hash,Path

param([switch]$Release, [switch]$Personal)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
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
Invoke-BuildTool "$bt\aapt2.exe" compile --dir src/main/res -o "$out\res.zip"
(Get-Content src/main/AndroidManifest.xml -Raw).Replace('<manifest ', '<manifest package="tv.nvgh" ') | Set-Content "$out\AndroidManifest.xml" -Encoding utf8
$assetArgs=@()
if ($Personal) {
    New-Item -ItemType Directory "$out\assets" | Out-Null
    Copy-Item private/assets/telegram.properties "$out\assets\telegram.properties"
    $assetArgs=@('-A',"$out\assets")
}
Invoke-BuildTool "$bt\aapt2.exe" link -I $jar --manifest "$out\AndroidManifest.xml" --min-sdk-version 23 --target-sdk-version 35 --version-code $versionCode --version-name $version --java "$out\generated" @assetArgs -o "$out\base.apk" "$out\res.zip"
$src=(Get-ChildItem src/main/java,"$out\generated" -Recurse -Filter *.java).FullName
Invoke-BuildTool javac -encoding UTF-8 --release 8 -classpath $jar -d "$out\classes" @src
Invoke-BuildTool jar cf "$out\code.jar" -C "$out\classes" .
Invoke-BuildTool "$bt\d8.bat" --lib $jar --min-api 23 --output "$out\dex" "$out\code.jar"
foreach($arch in 'arm64-v8a','armeabi-v7a') {
    New-Item -ItemType Directory -Force "$out\lib\$arch" | Out-Null
    Copy-Item "src\main\jniLibs\$arch\libtdjsonjava.so" "$out\lib\$arch"
}
Invoke-BuildTool jar uf "$out\base.apk" -C "$out\dex" classes.dex -C $out lib
Invoke-BuildTool "$bt\zipalign.exe" -f -P 16 4 "$out\base.apk" "$out\aligned.apk"
$apk = if ($Personal) { "nvghTV-personal.apk" } elseif ($Release) { "nvghTV.apk" } else { "nvghTV-debug.apk" }
if ($Release) {
    $d='private/signing'
    Invoke-BuildTool "$bt\apksigner.bat" sign --v4-signing-enabled false --ks "$d/legacy.p12" --ks-pass "file:$d/key.pass" --next-signer --ks "$d/release.p12" --ks-pass "file:$d/key.pass" --lineage "$d/lineage" --rotation-min-sdk-version 28 --out "$out\signed.apk" "$out\aligned.apk"
} else {
    Invoke-BuildTool "$bt\apksigner.bat" sign --v4-signing-enabled false --ks "$HOME\.android\debug.keystore" --ks-pass pass:android --out "$out\signed.apk" "$out\aligned.apk"
}
Invoke-BuildTool "$bt\apksigner.bat" verify --verbose "$out\signed.apk"
$contents = & jar tf "$out\signed.apk"
if ($LASTEXITCODE -or (!$Personal -and ($contents -match '^assets/'))) { throw 'Unexpected public assets' }
Copy-Item "$out\signed.apk" $apk -Force
& "$bt\aapt.exe" dump badging $apk | Select-String 'package:|native-code|leanback-launchable|sdkVersion'
Get-FileHash $apk | Format-List Hash,Path



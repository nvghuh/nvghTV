$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
& "$PSScriptRoot/verify-source.ps1"
& "$PSScriptRoot/tests/BuildTest.ps1"
. "$PSScriptRoot/zxing.ps1"
$zxing=Get-QRCodeLibrary
$json=(Get-ChildItem "$HOME\.gradle\caches\modules-2\files-2.1\org.json\json" -Filter json-20250517.jar -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1).FullName
if(!$json){
    New-Item -ItemType Directory -Force build | Out-Null
    $json="build\json-20250517.jar"
    if(!(Test-Path $json)){Invoke-WebRequest -Uri 'https://repo.maven.apache.org/maven2/org/json/json/20250517/json-20250517.jar' -OutFile $json}
}
if((Get-FileHash $json).Hash -ne '3EA61B2A06E31EDF1C91134FE9106B0EBB16628BE169F3DB75BC7A2B06B45796'){throw 'Invalid org.json artifact'}
$src = 'Stream', 'StreamFile', 'Playback', 'Folder', 'ChatList', 'ChatTitles', 'Video', 'VideoFeed',
       'ImageSampling', 'TdUpdates', 'Release', 'LoginFlow', 'LoginCode', 'ApiConfig', 'Palette' |
    ForEach-Object { "src/main/java/tv/nvgh/$_.java" }
javac -encoding UTF-8 -cp "$json;$zxing" -d build/tests tests/MediaDataSource.java tests/ReadTest.java tests/FolderTest.java tests/ReleaseTest.java tests/AccessTest.java tests/PerformanceTest.java @src
if($LASTEXITCODE){throw 'Test compilation failed'}
java -ea -cp "build/tests;$json" tv.nvgh.ReadTest
if($LASTEXITCODE){throw 'Test failed'}
java -ea -cp "build/tests;$json" tv.nvgh.FolderTest
if($LASTEXITCODE){throw 'Folder test failed'}
java -ea -cp "build/tests;$json" tv.nvgh.ReleaseTest
if($LASTEXITCODE){throw 'Update test failed'}
java -ea -cp "build/tests;$json;$zxing" tv.nvgh.AccessTest
if($LASTEXITCODE){throw 'Access and themes test failed'}
java -ea -cp "build/tests;$json" tv.nvgh.PerformanceTest
if($LASTEXITCODE){throw 'Performance regression test failed'}

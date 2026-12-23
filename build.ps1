$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
$build = Join-Path $root "build"
New-Item -ItemType Directory -Force -Path $build, "$build\gen", "$build\classes", "$build\dex" | Out-Null
Remove-Item "$build\classes\*" -Recurse -Force -ErrorAction SilentlyContinue
Remove-Item "$build\gen\*" -Recurse -Force -ErrorAction SilentlyContinue
$bt = "C:\Users\JYC\AppData\Local\Android\build-tools\android-14"
$platform = "C:\Users\JYC\AppData\Local\Android\platforms\android-33\android.jar"
$javac = Join-Path $env:JAVA_HOME "bin\javac.exe"
$jar = Join-Path $env:JAVA_HOME "bin\jar.exe"

& "$bt\aapt2.exe" compile --dir "$root\res" -o "$build\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }
& "$bt\aapt2.exe" link -I $platform --manifest "$root\AndroidManifest.xml" --java "$build\gen" -o "$build\base.apk" "$build\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

$sources = @()
$sources += Get-ChildItem "$root\src" -Recurse -Filter "*.java" | ForEach-Object FullName
$sources += Get-ChildItem "$build\gen" -Recurse -Filter "*.java" | ForEach-Object FullName
$sources | Set-Content "$build\sources.txt" -Encoding utf8

& $javac -encoding UTF-8 -source 1.8 -target 1.8 -Xlint:-options -classpath $platform -d "$build\classes" "@$build\sources.txt"
if ($LASTEXITCODE -ne 0) { throw "javac failed" }
& $jar cf "$build\classes.jar" -C "$build\classes" .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
& "$bt\d8.bat" --min-api 26 --lib $platform --output "$build\dex" "$build\classes.jar"
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Copy-Item "$build\base.apk" "$build\withdex.apk" -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$build\withdex.apk", 'Update')
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$build\dex\classes.dex", "classes.dex", 'Optimal') | Out-Null
$zip.Dispose()

& "$bt\zipalign.exe" -f 4 "$build\withdex.apk" "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

$ks = "$build\appcontrol.jks"
if (-not (Test-Path $ks)) {
    & "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -keystore $ks -alias appcontrol -keyalg RSA -keysize 2048 -validity 10000 -storepass android -keypass android -dname "CN=JYC,OU=App,O=JYC,L=Chongqing,ST=Chongqing,C=CN"
    if ($LASTEXITCODE -ne 0) { throw "keytool failed" }
}
$out = Join-Path $root "BackgroundControl-v1.1.apk"
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android --out $out "$build\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }
& "$bt\apksigner.bat" verify --verbose $out | Select-Object -First 6
Get-Item $out | Select-Object FullName, Length
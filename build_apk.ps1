param(
    [string]$VersionName = "1.0.0",
    [int]$VersionCode = 1
)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $root
$env:JAVA_HOME = "C:\Program Files\Java\jdk-23"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
$sdk = "C:\Users\RTX\AppData\Local\Android\Sdk"
$bt = Join-Path $sdk "build-tools\35.0.1"
$jdk = "C:\Program Files\Java\jdk-23\bin"
$platform = Join-Path $sdk "platforms\android-34\android.jar"
$build = Join-Path $root "build\run-$VersionName"
foreach ($d in @("gen","classes","dex")) { New-Item -ItemType Directory -Force (Join-Path $build $d) | Out-Null }
New-Item -ItemType Directory -Force "dist" | Out-Null
Write-Host "[1/6] aapt2 compile"
& "$bt\aapt2.exe" compile --dir app/src/main/res -o "$build/res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }
Write-Host "[2/6] aapt2 link"
& "$bt\aapt2.exe" link -o "$build/base.apk" -I $platform --manifest app/src/main/AndroidManifest.xml --java "$build/gen" --auto-add-overlay -A app/src/main/assets --version-code $VersionCode --version-name $VersionName "$build/res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }
Write-Host "[3/6] javac"
$sources = @(Get-ChildItem app/src/main/java -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$sources += @(Get-ChildItem "$build/gen" -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& "$jdk\javac.exe" -encoding UTF-8 -source 11 -target 11 -classpath $platform -d "$build/classes" $sources
if ($LASTEXITCODE -ne 0) { throw "javac failed" }
Write-Host "[4/6] d8"
$classes = Get-ChildItem "$build/classes" -Recurse -Filter *.class | ForEach-Object { $_.FullName }
$list = "$build/classes_list.txt"
if (Test-Path $list) { Remove-Item $list -Force }
Set-Content -Path $list -Value $classes -Encoding ascii
& "$bt\d8.bat" --release --min-api 26 --lib $platform --output "$build/dex" "@$list"
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }
Write-Host "[5/6] package + zipalign"
Copy-Item "$build/base.apk" "$build/unaligned.apk" -Force
Push-Location "$build/dex"; & "$jdk\jar.exe" uf "$build/unaligned.apk" classes.dex; Pop-Location
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
& "$bt\zipalign.exe" -f -p 4 "$build/unaligned.apk" "$build/aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }
Write-Host "[6/6] sign"
$ks = Join-Path $root "build\blockpop.keystore"
if (!(Test-Path $ks)) {
  & "$jdk\keytool.exe" -genkeypair -keystore $ks -storepass blockpop -keypass blockpop -alias blockpop -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=BlockPop, OU=Games, O=BlockPop, L=Local, C=US" | Out-Null
}
& "$bt\apksigner.bat" sign --ks $ks --ks-key-alias blockpop --ks-pass pass:blockpop --key-pass pass:blockpop --out "dist/BlockPop-$VersionName.apk" "$build/aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }
Write-Host "APK: dist/BlockPop-$VersionName.apk"

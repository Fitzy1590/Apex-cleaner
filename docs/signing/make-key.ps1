# Makes Apex Cleaner's private signing key on your own PC. Nothing is uploaded.
$ErrorActionPreference = 'Stop'
$dir = Join-Path $env:USERPROFILE 'ApexCleanerKey'
$key = Join-Path $dir 'apex.p12'
if (Test-Path $key) { throw "A key already exists at $key. It was not replaced." }

$tool = (Get-Command keytool -ErrorAction SilentlyContinue).Source
if (-not $tool) {
    $tool = Get-ChildItem "$env:ProgramFiles\Eclipse Adoptium\*\bin\keytool.exe", "$env:ProgramFiles\Android\Android Studio\jbr\bin\keytool.exe" -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty FullName
}
if (-not $tool) { throw 'Java is missing. Run: winget install EclipseAdoptium.Temurin.17.JDK  then run this again.' }

New-Item -ItemType Directory -Force $dir | Out-Null
$bytes = New-Object byte[] 24
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:APEXPW = [Convert]::ToBase64String($bytes)
& $tool -genkeypair -storetype PKCS12 -keystore $key -alias apex -keyalg RSA -keysize 4096 -validity 10000 -dname 'CN=Apex Cleaner' -storepass:env APEXPW
if ($LASTEXITCODE -ne 0) { throw 'keytool failed.' }
Set-Content (Join-Path $dir 'password.txt') $env:APEXPW -NoNewline

Set-Clipboard ([Convert]::ToBase64String([IO.File]::ReadAllBytes($key)))
Read-Host 'Copied. Paste it into the GitHub secret APEX_KEYSTORE_B64, save, then press Enter'
Set-Clipboard $env:APEXPW
Read-Host 'Copied. Paste it into the GitHub secret APEX_KEYSTORE_PASSWORD, save, then press Enter'
Set-Clipboard ' '
Remove-Item Env:APEXPW
Write-Host "Done. Back up the folder $dir somewhere private. If it is lost, the app must be reinstalled again."

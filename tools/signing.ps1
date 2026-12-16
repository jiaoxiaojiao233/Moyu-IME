$ErrorActionPreference='Stop'
$folder=Join-Path $HOME '.android/moyu'
[IO.Directory]::CreateDirectory($folder) | Out-Null
$store=Join-Path $folder 'moyu.p12'
$props=Join-Path $folder 'signing.properties'
if ((Test-Path -LiteralPath $store) -or (Test-Path -LiteralPath $props)) { throw 'Existing signing files. Do not overwrite.' }
$user=[System.Security.Principal.WindowsIdentity]::GetCurrent().Name
& icacls.exe $folder /inheritance:r /grant:r "$user`:(OI)(CI)F" | Out-Null
if($LASTEXITCODE){throw 'Cannot secure signing directory'}
$bytes=New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:MOYU_PASS=[Convert]::ToBase64String($bytes)
try {
    & "$env:JAVA_HOME/bin/keytool.exe" -genkeypair -storetype PKCS12 -keystore $store -storepass:env MOYU_PASS -keypass:env MOYU_PASS -alias moyu -keyalg RSA -keysize 3072 -validity 12000 -dname 'CN=Moyu Android Release'
    if($LASTEXITCODE){throw 'Key generation failed'}
    [IO.File]::WriteAllText($props, "password=$env:MOYU_PASS", [Text.Encoding]::ASCII)
} finally { Remove-Item Env:MOYU_PASS -ErrorAction SilentlyContinue }

param([switch]$Release, [switch]$Check)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$taskJdk = Get-ChildItem -LiteralPath '.tooling/jdk' -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
if ($taskJdk) { $env:JAVA_HOME = $taskJdk.FullName }
if (-not $env:JAVA_HOME) { throw 'Install JDK 17 and set JAVA_HOME, or use Android Studio.' }
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.tooling/gradle-home'
$env:ANDROID_USER_HOME = Join-Path $PSScriptRoot '.tooling/android-user'
if ($Release -and -not (Test-Path -LiteralPath 'signing/local.properties')) {
    New-Item -ItemType Directory -Force -Path 'signing' | Out-Null
    $taskPasswordBytes = New-Object byte[] 32
    [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($taskPasswordBytes)
    $env:MYDAY_KEY_PASSWORD = [Convert]::ToBase64String($taskPasswordBytes)
    try {
        & "$env:JAVA_HOME/bin/keytool.exe" -genkeypair -noprompt -keystore 'signing/my-day.jks' -storetype JKS -alias 'my-day' -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=My Day Personal App' -storepass:env MYDAY_KEY_PASSWORD -keypass:env MYDAY_KEY_PASSWORD
        if ($LASTEXITCODE -ne 0) { throw 'Signing key generation failed.' }
        "storePassword=$env:MYDAY_KEY_PASSWORD`nkeyPassword=$env:MYDAY_KEY_PASSWORD" | Set-Content -LiteralPath 'signing/local.properties' -Encoding ascii
    } finally { Remove-Item Env:MYDAY_KEY_PASSWORD }
}
$taskGradle = if (Test-Path -LiteralPath './gradlew.bat') { './gradlew.bat' } else { './.tooling/gradle-8.13/bin/gradle.bat' }
$taskTargets = @(':app:assembleDebug')
if ($Release) { $taskTargets = @(':app:assembleRelease') }
if ($Check) { $taskTargets += @(':app:testDebugUnitTest', ':app:lintDebug') }
& $taskGradle @taskTargets --console=plain
exit $LASTEXITCODE

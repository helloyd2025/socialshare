#Requires -Version 7.0
param([switch]$InfrastructureOnly,[switch]$SkipBuild)
$ErrorActionPreference = 'Stop'
$workspace = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $workspace
$localDir = Join-Path $workspace '.local'
New-Item -ItemType Directory -Path $localDir -Force | Out-Null
$settingsPath = Join-Path $localDir 'server.env'
if (!(Test-Path -LiteralPath $settingsPath)) {
    $dbPassword = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
    $jwtKey = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(48))
    $encryptionKey = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
    @("LOCAL_DB_PASSWORD=$dbPassword",'DB_HOST=jdbc:postgresql://127.0.0.1:5432/socialshare_dev','DB_USER=socialshare_dev',"DB_PASSWORD=$dbPassword","JWT_SECRET=$jwtKey","SYS_ENCRYPT_KEY=$encryptionKey",'GEMINI_API_KEY=local-unconfigured','DATA4LIB_KEY=local-unconfigured') | Set-Content -LiteralPath $settingsPath -Encoding utf8
}
foreach ($line in Get-Content -LiteralPath $settingsPath) {
    if ($line -match '^([A-Z0-9_]+)=(.*)$') { [Environment]::SetEnvironmentVariable($Matches[1],$Matches[2],'Process') }
}
& docker compose -f compose.local.yaml up -d --wait
if ($LASTEXITCODE -ne 0) { throw 'Docker infrastructure did not become healthy.' }
if (!$InfrastructureOnly) {
    $env:SPRING_JPA_SHOW_SQL='false'
    if (!$SkipBuild) {
        & .\gradlew.bat bootJar
        if ($LASTEXITCODE -ne 0) { throw 'Backend build failed.' }
    }
    $jar = Get-ChildItem -LiteralPath (Join-Path $workspace 'build/libs') -Filter '*.jar' | Where-Object { $_.Name -notlike '*-plain.jar' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
    if (!$jar) { throw 'Build the backend jar before using -SkipBuild.' }
    & java -jar $jar.FullName --server.address=127.0.0.1
    if ($LASTEXITCODE -ne 0) { throw 'Backend exited with a failure.' }
}

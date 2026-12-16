param(
    [string]$Browser = '',
    [string]$Frontend = '',
    [int]$BackendPort = 18089
)
$ErrorActionPreference = 'Stop'
# Configuration-only fixture runner. Never stop or reuse a pre-existing named container.
$existing = & docker ps -aq --filter 'name=^/jelly-s1-01-verify$'
if ($LASTEXITCODE -ne 0) { throw 'Cannot inspect Docker' }
if ($existing) { throw 'Fixture name is already in use; refusing to modify it' }
$fixtureIdentity = [guid]::NewGuid().ToString()
$fixturePassword = [guid]::NewGuid().ToString('N')
$fixtureDatabase = 'jelly_fixture_' + [guid]::NewGuid().ToString('N')
$createdId = $null
$names = @('DB_URL','DB_USER','DB_PASSWORD','JELLY_SMOKE_CONTAINER','JELLY_SMOKE_FIXTURE_ID',
    'JELLY_SMOKE_PORT','JELLY_SMOKE_BROWSER','JELLY_SMOKE_FRONTEND')
$previous = @{}
foreach ($name in $names) { $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
Push-Location $PSScriptRoot/../..
try {
    $createdId = & docker run --rm --name jelly-s1-01-verify --label "com.jellyai.fixture-id=$fixtureIdentity" `
        --tmpfs /var/lib/postgresql/data:rw,size=256m -e PGDATA=/var/lib/postgresql/data `
        -e "POSTGRES_PASSWORD=$fixturePassword" -e "POSTGRES_DB=$fixtureDatabase" `
        -p 127.0.0.1:55439:5432 -d postgres:17.7
    if ($LASTEXITCODE -ne 0) { $createdId = $null; throw 'Fixture creation failed' }
    $ready = $false
    for ($attempt = 0; $attempt -lt 80; $attempt++) {
        & docker exec $createdId pg_isready -U postgres -d $fixtureDatabase *> $null
        if ($LASTEXITCODE -eq 0) { $ready = $true; break }
        Start-Sleep -Milliseconds 250
    }
    if (!$ready) { throw 'Fixture startup timed out' }
    $env:DB_URL = "jdbc:postgresql://127.0.0.1:55439/$fixtureDatabase"
    $env:DB_USER = 'postgres'
    $env:DB_PASSWORD = $fixturePassword
    $env:JELLY_SMOKE_CONTAINER = 'jelly-s1-01-verify'
    $env:JELLY_SMOKE_FIXTURE_ID = $fixtureIdentity
    $env:JELLY_SMOKE_PORT = [string]$BackendPort
    $env:JELLY_SMOKE_BROWSER = $Browser
    $env:JELLY_SMOKE_FRONTEND = $Frontend
    node src/test/s1-01-smoke.mjs
    if ($LASTEXITCODE -ne 0) { throw 'S1-01 smoke failed' }
} finally {
    if ($createdId) {
        & docker unpause $createdId *> $null
        & docker stop $createdId *> $null
    }
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process') }
    $fixturePassword = $null
    Pop-Location
}

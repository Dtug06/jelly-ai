param([string]$Tests = 'S104PostgresTest')
$ErrorActionPreference = 'Stop'
# Each fixture initializer verifies an empty database. Finish cleanup before
# starting the next class, even when Maven receives a suite selector.
if ($Tests.Contains(',')) {
    $classes = $Tests.Split(',').Trim()
    foreach ($class in $classes) {
        if ($class -notmatch '^[A-Za-z_][A-Za-z0-9_.]*(#[A-Za-z0-9_+]+)?$') {
            throw 'Expected comma-separated test classes or method selectors'
        }
    }
    foreach ($class in $classes) {
        Write-Output "Isolated fixture $class"
        & $PSCommandPath -Tests $class
    }
    return
}
# Configuration-only fixture runner. Never stop or reuse a pre-existing named container.
$fixtureSuite = if ($Tests -match '(^|.)S102PostgresTest(#|$)') { 's1-02' } else { 's1-03' }
$fixtureName = "jelly-$fixtureSuite-verify"
$existing = & docker ps -aq --filter "name=^/$fixtureName$"
if ($LASTEXITCODE -ne 0) { throw 'Cannot inspect Docker' }
if ($existing) { throw 'Fixture name is already in use; refusing to modify it' }
$fixtureIdentity = [guid]::NewGuid().ToString()
$fixturePassword = [guid]::NewGuid().ToString('N')
$fixtureDatabase = 'jelly_fixture_' + [guid]::NewGuid().ToString('N')
$createdId = $null
$names = @('JELLY_TEST_DB_URL','JELLY_TEST_DB_USER','JELLY_TEST_DB_PASSWORD','JELLY_TEST_CONTAINER','JELLY_TEST_FIXTURE_ID')
$previous = @{}
foreach ($name in $names) { $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
Push-Location $PSScriptRoot/../..
try {
    $createdId = & docker run --rm --pull never --name $fixtureName --label "com.jellyai.fixture-id=$fixtureIdentity" `
        --tmpfs /var/lib/postgresql/data:rw,size=256m -e PGDATA=/var/lib/postgresql/data `
        -e "POSTGRES_PASSWORD=$fixturePassword" -e "POSTGRES_DB=$fixtureDatabase" `
        -p 127.0.0.1:55441:5432 -d postgres:17.7
    if ($LASTEXITCODE -ne 0) { $createdId = $null; throw 'Fixture creation failed' }
    $ready = $false
    for ($attempt = 0; $attempt -lt 80; $attempt++) {
        & docker exec $createdId pg_isready -h 127.0.0.1 -U postgres -d $fixtureDatabase *> $null
        if ($LASTEXITCODE -eq 0) { $ready = $true; break }
        Start-Sleep -Milliseconds 250
    }
    if (!$ready) { throw 'Fixture startup timed out' }
    $env:JELLY_TEST_DB_URL = "jdbc:postgresql://127.0.0.1:55441/$fixtureDatabase"
    $env:JELLY_TEST_DB_USER = 'postgres'
    $env:JELLY_TEST_DB_PASSWORD = $fixturePassword
    $env:JELLY_TEST_CONTAINER = $fixtureName
    $env:JELLY_TEST_FIXTURE_ID = $fixtureIdentity
    node "src/test/$fixtureSuite-fixture-check.mjs"
    if ($LASTEXITCODE -ne 0) { throw 'Unsafe S1-03 fixture' }
    .\mvnw.cmd -o -q "-Dtest=$Tests" test
    if ($LASTEXITCODE -ne 0) { throw 'S1-03 fixture tests failed' }
} finally {
    if ($createdId) {
        & docker unpause $createdId *> $null
        & docker stop $createdId *> $null
    }
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process') }
    $fixturePassword = $null
    Pop-Location
}

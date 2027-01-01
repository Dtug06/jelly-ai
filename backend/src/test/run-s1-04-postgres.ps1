param([string]$Tests = 'S104PostgresTest', [switch]$EphemeralPort, [switch]$OwnerPreview)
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
        # The original PolicyConsentTest child independently pins its verified loopback port.
        & $PSCommandPath -Tests $class -EphemeralPort:($EphemeralPort -and $class -ne 'PolicyConsentTest')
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
    $binding = if ($EphemeralPort) { '127.0.0.1::5432' } else { '127.0.0.1:55441:5432' }
    $createdId = & docker run --rm --pull never --name $fixtureName --label "com.jellyai.fixture-id=$fixtureIdentity" `
        --tmpfs /var/lib/postgresql/data:rw,size=256m -e PGDATA=/var/lib/postgresql/data `
        -e "POSTGRES_PASSWORD=$fixturePassword" -e "POSTGRES_DB=$fixtureDatabase" `
        -p $binding -d postgres:17.7
    if ($LASTEXITCODE -ne 0) { $createdId = $null; throw 'Fixture creation failed' }
    $ready = $false
    for ($attempt = 0; $attempt -lt 80; $attempt++) {
        & docker exec $createdId pg_isready -h 127.0.0.1 -U postgres -d $fixtureDatabase *> $null
        if ($LASTEXITCODE -eq 0) { $ready = $true; break }
        Start-Sleep -Milliseconds 250
    }
    if (!$ready) { throw 'Fixture startup timed out' }
    $mapped = @(& docker port $createdId 5432/tcp)
    if ($LASTEXITCODE -ne 0 -or $mapped.Count -ne 1 -or $mapped[0] -notmatch '^127\.0\.0\.1:([0-9]{1,5})$') {
        throw 'Unexpected fixture binding'
    }
    $port = [int]$Matches[1]
    if ($port -lt 1 -or $port -gt 65535 -or (!$EphemeralPort -and $port -ne 55441)) { throw 'Unexpected fixture port' }
    $env:JELLY_TEST_DB_URL = "jdbc:postgresql://127.0.0.1:$port/$fixtureDatabase"
    $env:JELLY_TEST_DB_USER = 'postgres'
    $env:JELLY_TEST_DB_PASSWORD = $fixturePassword
    $env:JELLY_TEST_CONTAINER = $fixtureName
    $env:JELLY_TEST_FIXTURE_ID = $fixtureIdentity
    node "src/test/$fixtureSuite-fixture-check.mjs"
    if ($LASTEXITCODE -ne 0) { throw 'Unsafe S1-03 fixture' }
    if($Tests -in 'S4SmokeS1','S4SmokeS2','S4SmokeS3'){
        if($env:JELLY_SMOKE_BROWSER -ne 'S4Guarded'){throw 'Use the guarded smoke launcher'}
        $file=@{S4SmokeS1='s1-04';S4SmokeS2='s2-06';S4SmokeS3='s3'}[$Tests]
        node "src/test/$file-smoke.mjs"
        if($LASTEXITCODE){throw 'Guarded smoke failed'}
        return
    }
    if ($Tests -eq 'S4AuthHttp') {
        .\mvnw.cmd -o -q -DskipTests package
        if ($LASTEXITCODE) { throw 'Offline packaging failed' }
        if ($OwnerPreview) {
            node src/test/s4-auth-http.mjs $createdId --owner-preview
        } else {
            node src/test/s4-auth-http.mjs $createdId
        }
        if ($LASTEXITCODE) { throw 'S4 HTTP verification failed' }
        return
    }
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

param([switch]$MemoryControls,[string]$Browser='C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe',[switch]$S3)
$ErrorActionPreference='Stop'
if(!(Test-Path -LiteralPath $Browser -PathType Leaf)){throw 'Dedicated Edge executable unavailable'}
$existing=& docker ps -aq --filter 'name=^/jelly-s1-03-verify$'
if($LASTEXITCODE -ne 0 -or $existing){throw 'Fresh S1-03 fixture name unavailable; refusing existing container'}
$identity=[guid]::NewGuid().ToString();$fixturePassword=[guid]::NewGuid().ToString('N');$database='jelly_fixture_'+[guid]::NewGuid().ToString('N');$createdId=$null
$names=@('JELLY_TEST_DB_URL','JELLY_TEST_DB_USER','JELLY_TEST_DB_PASSWORD','JELLY_TEST_CONTAINER','JELLY_TEST_FIXTURE_ID','JELLY_SMOKE_BROWSER');$previous=@{}
foreach($name in $names){$previous[$name]=[Environment]::GetEnvironmentVariable($name,'Process')}
Push-Location $PSScriptRoot/../..
try{
 $createdId=& docker run --rm --pull never --name jelly-s1-03-verify --label "com.jellyai.fixture-id=$identity" --tmpfs /var/lib/postgresql/data:rw,size=256m -e PGDATA=/var/lib/postgresql/data -e "POSTGRES_PASSWORD=$fixturePassword" -e "POSTGRES_DB=$database" -p 127.0.0.1:55441:5432 -d postgres:17.7
 if($LASTEXITCODE -ne 0){$createdId=$null;throw 'Fixture creation failed'}
 $ready=$false;for($i=0;$i -lt 80;$i++){& docker exec $createdId pg_isready -h 127.0.0.1 -U postgres -d $database *> $null;if($LASTEXITCODE -eq 0){$ready=$true;break};Start-Sleep -Milliseconds 250};if(!$ready){throw 'Fixture startup timeout'}
 $env:JELLY_TEST_DB_URL="jdbc:postgresql://127.0.0.1:55441/$database";$env:JELLY_TEST_DB_USER='postgres';$env:JELLY_TEST_DB_PASSWORD=$fixturePassword;$env:JELLY_TEST_CONTAINER='jelly-s1-03-verify';$env:JELLY_TEST_FIXTURE_ID=$identity;$env:JELLY_SMOKE_BROWSER=$Browser
 if($S3){node src/test/s3-smoke.mjs}elseif($MemoryControls){node src/test/s2-06-smoke.mjs}else{node src/test/s1-04-smoke.mjs}
 if($LASTEXITCODE -ne 0){throw 'S1-04 normal-entry fixture failed'}
}finally{
 if($createdId){& docker unpause $createdId *> $null;& docker stop $createdId *> $null}
 foreach($name in $names){[Environment]::SetEnvironmentVariable($name,$previous[$name],'Process')};$fixturePassword=$null;Pop-Location
}

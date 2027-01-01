param([switch]$Settings,[switch]$Observer,[switch]$Restore,[switch]$Regression,[switch]$Units,[string]$FromClass,[switch]$Receipt,[switch]$Privacy)
$ErrorActionPreference = 'Stop'
$cache = 'C:\Users\Admin\.m2'
$java = 'C:\Users\Admin\.jdks\ms-21.0.10'
$maven = "$cache\wrapper\dists\apache-maven-3.9.16\0daed3be3ebd1c706f0e69e8b07c6b73f5cc4ea3dfce72a8d0ec2e849ca2ddb0"
if (!(Test-Path "$maven\bin\mvn.cmd") -or (Test-Path "$cache\settings.xml")) { throw 'Unexpected Maven configuration' }
$scratch = [IO.Directory]::CreateTempSubdirectory('s4-auth-').FullName
$dockerBin = Split-Path (Get-Command docker.exe).Source
$nodeBin = Split-Path (Get-Command node.exe).Source
$launch = [Diagnostics.ProcessStartInfo]::new()
$launch.FileName = (Get-Process -Id $PID).Path
$launch.WorkingDirectory = (Get-Location).Path
$launch.UseShellExecute = $false
$launch.Environment.Clear()
$childConfig = @{
  SystemRoot='C:\Windows'; WINDIR='C:\Windows'; SystemDrive='C:'
  TEMP=$scratch; TMP=$scratch; USERPROFILE=$scratch; HOME=$scratch
  COMSPEC='C:\Windows\System32\cmd.exe'; PATHEXT='.EXE;.CMD;.BAT'
  PATH="$java\bin;$dockerBin;$nodeBin;C:\Windows\System32;C:\Windows;C:\Windows\System32\WindowsPowerShell\v1.0"
  JAVA_HOME=$java; MAVEN_USER_HOME=$cache; MAVEN_OPTS="-Dmaven.repo.local=$cache\repository"
  DOCKER_HOST='npipe:////./pipe/dockerDesktopLinuxEngine'; DOCKER_CONFIG=$scratch
}
foreach ($key in $childConfig.Keys) { $launch.Environment[$key]=$childConfig[$key] }
if ($launch.Environment.Count -ne $childConfig.Count) { throw 'Unexpected child environment' }
$launch.Arguments = '-NoProfile -NonInteractive -File backend/src/test/run-s1-04-postgres.ps1 -Tests S4RestartOnceTest,S3RecoveryTest,S3SettlementTest,S3HoldTest,S3ProofTest -EphemeralPort'
if($Settings){$launch.Arguments=$launch.Arguments.Replace('S4RestartOnceTest,S3RecoveryTest,S3SettlementTest,S3HoldTest,S3ProofTest','S4SettingsTest')}
if($Observer){$launch.Arguments=$launch.Arguments.Replace('S4RestartOnceTest,S3RecoveryTest,S3SettlementTest,S3HoldTest,S3ProofTest','AnswerObserverTest')}
if($Restore){$launch.Arguments=$launch.Arguments.Replace('S4RestartOnceTest,S3RecoveryTest,S3SettlementTest,S3HoldTest,S3ProofTest','S4RestoreTest')}
if($Receipt){$launch.Arguments=$launch.Arguments.Replace('S4RestartOnceTest,S3RecoveryTest,S3SettlementTest,S3HoldTest,S3ProofTest','S4ReceiptTest')}
if($Privacy){$launch.Arguments=$launch.Arguments.Replace('S4RestartOnceTest,S3RecoveryTest,S3SettlementTest,S3HoldTest,S3ProofTest','PrivacyRestoreTest,S4RestoreTest,S4SettingsTest,S3LoopPrivacyTest')}
if($Regression -or $Units){
  $classes=Get-ChildItem backend/src/test/java -Recurse -Filter '*Test.java' | Where-Object BaseName -ne 'S104FixtureBridgeTest'
  $pg=$classes|Where-Object{Select-String -Path $_.FullName -Pattern 'JELLY_TEST_DB_URL|fixtureThrough|EnabledIfEnvironmentVariable|S3AdmissionTest|S104PostgresTest' -Quiet}
  if($Regression){
    if($FromClass){
      $first=[array]::IndexOf($pg.BaseName,$FromClass)
      if($first -lt 0){throw 'Unknown regression selector'}
      $pg=@($pg|Select-Object -Skip $first)
    }
    $launch.Arguments=$launch.Arguments.Replace('S4RestartOnceTest,S3RecoveryTest,S3SettlementTest,S3HoldTest,S3ProofTest',($pg.BaseName -join ','))
  }else{
    $launch.WorkingDirectory=(Resolve-Path backend).Path
    $names=($classes|Where-Object BaseName -NotIn $pg.BaseName).BaseName -join ','
    if($names -notmatch '^[A-Za-z0-9_,]+$'){throw 'Unexpected selector'}
    $launch.Arguments='-NoProfile -NonInteractive -Command "./mvnw.cmd -o -q ''-Dtest='+$names+''' test; exit $LASTEXITCODE"'
  }
}
$child = [Diagnostics.Process]::Start($launch)
$child.WaitForExit()
exit $child.ExitCode

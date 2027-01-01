param([switch]$Security, [switch]$Http, [switch]$OwnerPreview,[ValidateSet('S1','S2','S3')][string]$Smoke)
if($Smoke){
 if($Security -or $Http -or $OwnerPreview){throw 'Select one fixture mode'}
 foreach($port in 18091,18123){
    $probe=[Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,$port)
    try{$probe.Start()}finally{$probe.Stop()}
 }
 $Http=$true
}
if ($OwnerPreview -and ($Security -or $Http)) { throw 'Use a single fixture mode' }
if ($OwnerPreview) { $Http=$true }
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
$settings = @{
  SystemRoot='C:\Windows'; WINDIR='C:\Windows'; SystemDrive='C:'
  TEMP=$scratch; TMP=$scratch; USERPROFILE=$scratch; HOME=$scratch
  COMSPEC='C:\Windows\System32\cmd.exe'; PATHEXT='.EXE;.CMD;.BAT'
  PATH="$java\bin;$dockerBin;$nodeBin;C:\Windows\System32;C:\Windows;C:\Windows\System32\WindowsPowerShell\v1.0"
  JAVA_HOME=$java; MAVEN_USER_HOME=$cache; MAVEN_OPTS="-Dmaven.repo.local=$cache\repository"
  DOCKER_HOST='npipe:////./pipe/dockerDesktopLinuxEngine'; DOCKER_CONFIG=$scratch
}
foreach ($key in $settings.Keys) { $launch.Environment[$key]=$settings[$key] }
if ($launch.Environment.Count -ne $settings.Count) { throw 'Unexpected child environment' }
$launch.Arguments = '-NoProfile -NonInteractive -File backend/src/test/run-s1-04-postgres.ps1 -Tests S102PostgresTest -EphemeralPort'
if ($Http) {
$edgeKeys = 'SystemRoot,WINDIR,SystemDrive,ProgramData,ALLUSERSPROFILE,ProgramFiles,ProgramFiles(x86),ProgramW6432,CommonProgramFiles,CommonProgramFiles(x86),CommonProgramW6432,USERPROFILE,LOCALAPPDATA,APPDATA,HOMEDRIVE,HOMEPATH,USERNAME,USERDOMAIN,TEMP,TMP,PROCESSOR_ARCHITECTURE,NUMBER_OF_PROCESSORS,COMSPEC'
foreach ($key in $edgeKeys.Split(',')) {
    $value = [Environment]::GetEnvironmentVariable($key, 'Process')
    if ($value) { $launch.Environment["S4_EDGE_$key"] = $value }
}
$launch.Arguments = $launch.Arguments.Replace('S102PostgresTest', 'S4AuthHttp') }
if ($OwnerPreview) { $launch.Arguments += ' -OwnerPreview' }
if($Smoke){
 $launch.Arguments=$launch.Arguments.Replace('S4AuthHttp -EphemeralPort',"S4Smoke$Smoke")
 $launch.Environment['JELLY_SMOKE_BROWSER']='S4Guarded'
}
if ($Security) {
  $launch.WorkingDirectory = (Resolve-Path backend).Path
  $launch.Arguments = '-NoProfile -NonInteractive -Command "./mvnw.cmd -o -q -Dtest=SecurityConfigurationTest test; exit $LASTEXITCODE"'
}
$child = [Diagnostics.Process]::Start($launch)
$child.WaitForExit()
exit $child.ExitCode

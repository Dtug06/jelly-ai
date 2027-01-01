param([switch]$Fallback,[switch]$ProfileLight,[switch]$Coverage)
$ErrorActionPreference = 'Stop'
if (Get-ChildItem frontend -Force -Filter '.env*' | Where-Object Name -ne '.env.example') { throw 'Unexpected frontend environment' }
if (Test-Path frontend/.npmrc) { throw 'Unexpected npm config' }
$scratch = [IO.Directory]::CreateTempSubdirectory('s4-offline-').FullName
$node = (Get-Command node.exe).Source
$bin = Split-Path $node
$start = [Diagnostics.ProcessStartInfo]::new()
$start.UseShellExecute = $false
$start.Environment.Clear()
$start.WorkingDirectory = (Get-Location).Path
$config = @{SystemRoot='C:\Windows'; WINDIR='C:\Windows'; TEMP=$scratch; TMP=$scratch; USERPROFILE=$scratch; HOME=$scratch; PATH="$bin;C:\Windows\System32"; COMSPEC='C:\Windows\System32\cmd.exe'; PATHEXT='.EXE;.CMD;.BAT'; JELLY_S4_OFFLINE_FIXTURE='1'}
foreach ($key in $config.Keys) { $start.Environment[$key]=$config[$key] }
if ($start.Environment.Count -ne $config.Count) { throw 'Unexpected environment' }
$start.Environment.Clear()
foreach ($key in $config.Keys) { $start.Environment[$key]=$config[$key] }
$start.FileName=$node
$edgeKeys = 'SystemRoot,WINDIR,SystemDrive,ProgramData,ALLUSERSPROFILE,ProgramFiles,ProgramFiles(x86),ProgramW6432,CommonProgramFiles,CommonProgramFiles(x86),CommonProgramW6432,USERPROFILE,LOCALAPPDATA,APPDATA,HOMEDRIVE,HOMEPATH,USERNAME,USERDOMAIN,TEMP,TMP,PROCESSOR_ARCHITECTURE,NUMBER_OF_PROCESSORS,COMSPEC'
foreach ($key in $edgeKeys.Split(',')) {
    $value = [Environment]::GetEnvironmentVariable($key, 'Process')
    if ($value) { $start.Environment["S4_EDGE_$key"] = $value }
}
$start.Arguments="--test backend/src/test/s4-cold.test.mjs"
if ($Fallback) { $start.Arguments = 'backend/src/test/s4-cold.test.mjs --fallback' }
if ($ProfileLight) { $start.Arguments = 'backend/src/test/s4-cold.test.mjs --profile-light' }
if ($Coverage) { $start.Arguments = 'backend/src/test/s4-cold.test.mjs --coverage' }
$process=[Diagnostics.Process]::Start($start)
$process.WaitForExit()
exit $process.ExitCode


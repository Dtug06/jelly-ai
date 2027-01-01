param([switch]$ReuseBuild, [switch]$BuildOnly,[switch]$Lint,[switch]$Client,[switch]$Legacy,
  [ValidateSet('atlas_final_boundary','atlas_stream_gap','atlas_settings_conflict','atlas_payload_revocation','atlas_rich_answer','atlas_session_restore','atlas_account_midnight','atlas_attempt_replay','atlas_local_search','atlas_scene_resume')][string]$Case='atlas_account_midnight')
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
if (!$ReuseBuild) {
$start.FileName=$config.COMSPEC
$start.Arguments='/d /c npm.cmd --prefix frontend run build'
if($Lint){$start.Arguments='/d /c npm.cmd --prefix frontend run lint'}
if($Client){
  $start.Environment['PATH']+=';'+(Split-Path (Get-Command git.exe).Source)
  $start.FileName=$node
  $start.Arguments='--test backend/src/test/conversation-client.test.mjs backend/src/test/fixture-safety.test.mjs backend/src/test/s1-03-fixture-safety.test.mjs backend/src/test/s3-publication.test.mjs backend/src/test/identity-resource.test.mjs'
}
$start.Environment['npm_config_offline']='true'
$start.Environment['npm_config_update_notifier']='false'
$start.Environment['npm_config_userconfig']="$scratch\user.ini"
$start.Environment['npm_config_globalconfig']="$scratch\global.ini"
$process=[Diagnostics.Process]::Start($start)
$process.WaitForExit()
if ($process.ExitCode) { throw 'Build failed' }
if ($BuildOnly -or $Lint -or $Client) { return }
}
$start.Environment.Clear()
foreach ($key in $config.Keys) { $start.Environment[$key]=$config[$key] }
$start.FileName=$node
$edgeKeys = 'SystemRoot,WINDIR,SystemDrive,ProgramData,ALLUSERSPROFILE,ProgramFiles,ProgramFiles(x86),ProgramW6432,CommonProgramFiles,CommonProgramFiles(x86),CommonProgramW6432,USERPROFILE,LOCALAPPDATA,APPDATA,HOMEDRIVE,HOMEPATH,USERNAME,USERDOMAIN,TEMP,TMP,PROCESSOR_ARCHITECTURE,NUMBER_OF_PROCESSORS,COMSPEC'
foreach ($key in $edgeKeys.Split(',')) {
    $value = [Environment]::GetEnvironmentVariable($key, 'Process')
    if ($value) { $start.Environment["S4_EDGE_$key"] = $value }
}
$target=if($Case -in "atlas_settings_conflict","atlas_stream_gap","atlas_final_boundary"){"s4-profile"}else{"s4-u3-browser"}
$start.Arguments="--test --test-name-pattern=$Case backend/src/test/$target.test.mjs"
if($Legacy){$start.Arguments="--test backend/src/test/s4-legacy.test.mjs"}
$process=[Diagnostics.Process]::Start($start)
$process.WaitForExit()
exit $process.ExitCode

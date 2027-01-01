$ErrorActionPreference='Stop'
$java='C:\Users\Admin\.jdks\ms-21.0.10\bin'
$scratch=[IO.Directory]::CreateTempSubdirectory('s4-synthetic-vault-').FullName
function Invoke-CustodyStage([string]$binary,[string[]]$parameters){
  $launch=[Diagnostics.ProcessStartInfo]::new()
  $launch.UseShellExecute=$false
  $launch.FileName=Join-Path $java $binary
  $launch.Environment.Clear()
  $launch.Environment['SystemRoot']='C:\Windows'
  $launch.Environment['TEMP']=$scratch
  $launch.Environment['TMP']=$scratch
  foreach($parameter in $parameters){$launch.ArgumentList.Add($parameter)}
  $child=[Diagnostics.Process]::Start($launch)
  $child.WaitForExit()
  if($child.ExitCode){exit $child.ExitCode}
}
Invoke-CustodyStage 'javac.exe' @('-proc:none','-d',$scratch,'backend/src/main/java/com/jellyai/account/OfflineSnapshot.java','backend/src/offline/SnapshotRotation.java','backend/src/offline/SnapshotRotationTest.java')
Invoke-CustodyStage 'java.exe' @('-ea','-cp',$scratch,'SnapshotRotationTest',$scratch)

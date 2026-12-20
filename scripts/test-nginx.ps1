$ErrorActionPreference='Stop'
Push-Location "$PSScriptRoot/.."
try {
 $root=(Resolve-Path frontend/dist).Path.Replace('\','/')
 $nginx=(Resolve-Path .local/nginx-1.28.0).Path
 $server=(Get-Content frontend/nginx.conf -Raw).Replace('listen 80;', 'listen 127.0.0.1:8180;').Replace('/usr/share/nginx/html',$root).Replace('api:8082','127.0.0.1:8081')
 "events {} http { include mime.types; $server }" | Set-Content "$nginx/conf/m6.conf" -Encoding ascii
 Push-Location $nginx
 try {
  .\nginx.exe -t -c conf/m6.conf
  if($LASTEXITCODE){throw 'nginx config'}
  $process=Start-Process -FilePath "$nginx/nginx.exe" -ArgumentList '-c','conf/m6.conf' -WindowStyle Hidden -PassThru
  Start-Sleep 2
  if($process.HasExited){throw 'nginx failed to start'}
 } finally {Pop-Location}
 try {
  Invoke-RestMethod http://127.0.0.1:8180/api/v1/health | ConvertTo-Json
  Push-Location frontend
  try {node demo.mjs --compose-test; if($LASTEXITCODE){throw 'proxy test'}} finally {Pop-Location}
 } finally {
  Push-Location $nginx
  try { .\nginx.exe -c conf/m6.conf -s quit } finally {Pop-Location}
 }
} finally {Pop-Location}

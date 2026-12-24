param([switch]$TestServer)
$ErrorActionPreference='Stop'
Push-Location "$PSScriptRoot/.."
try {
    $jdk=Get-ChildItem .local -Filter 'jdk21*' -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($jdk) { $env:JAVA_HOME=$jdk.FullName }
    if (!$env:JAVA_HOME) { throw 'Set JAVA_HOME to a Java 21 JDK' }
    if(Test-Path .local/password){$env:DB_PASSWORD=Get-Content .local/password}
    if(!$env:DB_PASSWORD){throw 'Set DB_PASSWORD first'}
    $env:DB_NAME='flowforge'
    $port=8082
    if($TestServer){$env:DB_NAME='flowforge_test';$port=8081}
    $jar='backend/target/flowforge-0.1.0.jar'
    if(!(Test-Path $jar)){throw 'Run mvnw.cmd package in backend first'}
    New-Item -ItemType Directory -Force .local | Out-Null
    $run=".local/server-$port.jar"
    Copy-Item $jar $run
    & "$env:JAVA_HOME/bin/java.exe" -jar $run "--server.port=$port"
} finally { Pop-Location }

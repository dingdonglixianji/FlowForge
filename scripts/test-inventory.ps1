$ErrorActionPreference='Stop'
Push-Location "$PSScriptRoot/.."
try {
    $jdk=Get-ChildItem .local -Filter 'jdk21*' -Directory -ErrorAction SilentlyContinue | Select-Object -First 1
    if($jdk){$env:JAVA_HOME=$jdk.FullName}
    if(Test-Path .local/password){$env:DB_PASSWORD=Get-Content .local/password}
    if(!$env:DB_PASSWORD){throw 'Set DB_PASSWORD for the test database first'}
    $env:DB_NAME='flowforge_test'
    $options=@('-B','-Dtest=InventoryTest','test')
    if(Test-Path .local/settings.xml){$options+=@('-s','../.local/settings.xml')}
    Set-Location backend
    & .\mvnw.cmd @options
    if($LASTEXITCODE){throw 'Inventory integration tests failed'}
} finally { Pop-Location }

$ErrorActionPreference='Stop'
$dir=(Resolve-Path "$PSScriptRoot/../.local").Path
$mysql=(Get-ChildItem "$dir/mysql-8.4.*-winx64/bin/mysqld.exe" | Select-Object -First 1).FullName
if(!$mysql){throw 'Extract MySQL 8.4 winx64 ZIP under .local first'}
$data="$dir/data"
$options=@('--no-defaults',"--datadir=$data",'--port=3307','--bind-address=127.0.0.1','--mysqlx=OFF')
if(!(Test-Path $data)){
    if(Test-Path "$dir/password"){throw 'Existing credentials found'}
    $root=[guid]::NewGuid().ToString('N')
    $pw=[guid]::NewGuid().ToString('N')
    Set-Content "$dir/password" $pw -Encoding ascii
    Set-Content "$dir/root-password" $root -Encoding ascii
    @"
ALTER USER 'root'@'localhost' IDENTIFIED BY '$root';
CREATE DATABASE flowforge CHARACTER SET utf8mb4;
CREATE DATABASE flowforge_test CHARACTER SET utf8mb4;
CREATE USER 'flowforge'@'localhost' IDENTIFIED BY '$pw';
GRANT ALL ON flowforge.* TO 'flowforge'@'localhost';
GRANT ALL ON flowforge_test.* TO 'flowforge'@'localhost';
"@ | Set-Content "$dir/init.sql" -Encoding ascii
    & $mysql @options --initialize-insecure --console
    if($LASTEXITCODE){throw 'Initialize failed'}
    $options+="--init-file=$dir/init.sql"
}
& $mysql @options --console

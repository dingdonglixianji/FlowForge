param([Parameter(Mandatory)][long]$Tenant)
$ErrorActionPreference='Stop'
Push-Location "$PSScriptRoot/.."
$previous=$env:MYSQL_PWD
try {
 $env:MYSQL_PWD=Get-Content .local/password
 $mysql=(Resolve-Path .local/mysql-*/bin/mysql.exe).Path
 $source=Get-Content backend/src/main/java/cn/flowforge/workflow/Workspace.java -Raw
 $old=(Get-Content scripts/dashboard-before.sql -Raw).Trim().Replace('?',"$Tenant")
 $new=[regex]::Match($source,'(?s)with recursive days.*?order by d').Value.Replace('?',"$Tenant")
 if (!$new){throw 'Missing dashboard SQL'}
 $sql=@("set time_zone='+00:00';","start transaction read only;","select version(),$Tenant as tenant,count(*) as movements from stock_movements where tenant_id=$Tenant;","$old;","$new;")
 for($i=0;$i -lt 6;$i++){
   $pair=if($i%2){@($new,$old)}else{@($old,$new)}
   foreach($q in $pair){
     $name=if($q -eq $old){'before'}else{'after'}
     $sql+="select '$name' as variant,$i as round_no;"
     $sql+="explain analyze $q;"
   }
 }
 $sql+="commit;"
 $sql | & $mysql --no-defaults -h 127.0.0.1 -P3307 -uflowforge -B -r flowforge_test
 if($LASTEXITCODE){throw 'EXPLAIN failed'}
} finally {$env:MYSQL_PWD=$previous;Pop-Location}

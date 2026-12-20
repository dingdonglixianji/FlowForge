param([int]$WaitSeconds=300)
$ErrorActionPreference='Stop'
Push-Location "$PSScriptRoot/.."
try {
    $desktop = Join-Path $env:ProgramFiles 'Docker/Docker/resources/bin/docker.exe'
    $docker = if (Test-Path $desktop) { $desktop } else { (Get-Command docker.exe).Source }
    $project = 'flowforgecheck' + [guid]::NewGuid().ToString('N').Substring(0,10)
    $dir = New-Item -ItemType Directory -Path ".local/$project" -Force
    $envFile = Join-Path $dir.FullName '.env'
    "DB_PASSWORD=$([guid]::NewGuid().ToString('N'))","MYSQL_ROOT_PASSWORD=$([guid]::NewGuid().ToString('N'))" | Set-Content $envFile -Encoding ascii
    $argsBase = @('compose','--env-file',$envFile,'-p',$project,'-f','deploy/compose.yaml')
    function Invoke-FlowCompose {
        & $docker @argsBase @args
        if ($LASTEXITCODE) { throw "Compose failed ($LASTEXITCODE)" }
    }
    function Get-FlowSnapshot {
        $query = @"
SELECT tenant_id,warehouse_id,product_id,qty FROM stock_balances ORDER BY tenant_id,warehouse_id,product_id;
SELECT id,tenant_id,delta,balance_after,actor,purchase_item_id,sales_item_id FROM stock_movements ORDER BY id;
SELECT id,tenant_id,order_no,status,amount FROM purchase_orders ORDER BY id;
SELECT id,tenant_id,order_no,status,amount FROM sales_orders ORDER BY id;
SELECT id,tenant_id,order_id,round_no,status FROM approval_runs ORDER BY id;
SELECT id,tenant_id,actor,action,resource,trace_id FROM audit_logs ORDER BY id;
SELECT COUNT(*),SUM(delta), (SELECT SUM(qty) FROM stock_balances),
 (SELECT COUNT(*) FROM purchase_orders WHERE status='RECEIVED'),
 (SELECT COUNT(*) FROM sales_orders WHERE status='SHIPPED'),
 (SELECT COUNT(*) FROM approval_runs WHERE status='APPROVED'),
 (SELECT COUNT(*) FROM stock_balances WHERE qty=14),
 (SELECT COUNT(*) FROM stock_balances WHERE qty=1)
FROM stock_movements;
"@
        $rows = $query | & $docker @argsBase exec -T mysql sh -c 'MYSQL_PWD=$MYSQL_PASSWORD mysql -u flowforge -N -B flowforge'
        if ($LASTEXITCODE -or $rows[-1] -ne "3`t15`t15`t2`t1`t2`t1`t1") { throw 'Unexpected inventory or order state' }
        return $rows
    }
    function Get-FlowIdentity {
        $ids = @{}
        foreach ($service in 'mysql','api','web') {
            $id = Invoke-FlowCompose ps -q $service
            if (!$id) { throw "Missing $service" }
            $ids[$service]=$id
        }
        $ids.volume = & $docker inspect --format '{{range .Mounts}}{{.Name}}{{end}}' $ids.mysql
        if ($LASTEXITCODE -or $ids.volume -ne "${project}_mysql") { throw 'Unexpected volume' }
        return $ids
    }
    function Test-FlowHealth {
        $health = Invoke-RestMethod http://127.0.0.1:8180/api/v1/health -TimeoutSec 10
        if (!$health.api -or !$health.database) { throw 'API or database unhealthy' }
    }
    Write-Host "Project $project. Local evidence $dir"
    Invoke-FlowCompose config --quiet
    $endpoint = & $docker context inspect --format '{{.Endpoints.docker.Host}}'
    if ($LASTEXITCODE -or $endpoint -notlike 'npipe://*' -or ($env:DOCKER_HOST -and $env:DOCKER_HOST -notlike 'npipe://*')) { throw 'Select a local Docker Desktop context' }
    $server = & $docker info --format '{{.OSType}}'
    if ($LASTEXITCODE -or $server -ne 'linux') { throw 'Start the Docker Desktop Linux engine first' }
    if (Get-NetTCPConnection -LocalPort 8180 -State Listen -ErrorAction SilentlyContinue) { throw 'Local port 8180 is busy' }
    Invoke-FlowCompose up -d --build --wait --wait-timeout $WaitSeconds
    Test-FlowHealth
    Push-Location frontend
    try {
        if (!(Test-Path node_modules/playwright)) {
            npm.cmd ci
            if ($LASTEXITCODE) { throw 'npm ci failed' }
        }
        node demo.mjs --compose-test | Tee-Object -FilePath "$dir/chrome.txt"
        if ($LASTEXITCODE) { throw 'Chrome E2E failed' }
    } finally { Pop-Location }
    $first = Get-FlowIdentity
    $before = Get-FlowSnapshot
    $before | Set-Content "$dir/before.tsv"
    Invoke-FlowCompose up -d --force-recreate --wait --wait-timeout $WaitSeconds
    Test-FlowHealth
    $second = Get-FlowIdentity
    $after = Get-FlowSnapshot
    $after | Set-Content "$dir/after.tsv"
    foreach ($key in 'mysql','api','web') {
        if ($first[$key] -eq $second[$key]) { throw "$key was not replaced" }
    }
    if ($first.volume -ne $second.volume -or ($before -join "`n") -cne ($after -join "`n")) { throw 'Persistence mismatch' }
    @{project=$project;before=$first;after=$second;verifiedAt=(Get-Date -Format o);rows=$after.Count} |
        ConvertTo-Json | Tee-Object -FilePath "$dir/verified.json"
    Write-Host "Verified. Stack left on http://127.0.0.1:8180. Stop without deleting the volume:"
    Write-Host "docker compose --env-file .local/$project/.env -p $project -f deploy/compose.yaml down"
} finally { Pop-Location }

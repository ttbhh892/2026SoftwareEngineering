# Called by test-mysql.ps1 against its freshly created, isolated campus_http database.
param(
    [Parameter(Mandatory=$true)][string]$MySqlHome,
    [Parameter(Mandatory=$true)][string]$JavaHome,
    [Parameter(Mandatory=$true)][string]$RunRoot,
    [int]$DatabasePort = 13384,
    [int]$Port = 18081
)
$ErrorActionPreference = 'Stop'
if ($PSVersionTable.PSVersion.Major -lt 7) { throw 'HTTP smoke checks require PowerShell 7.' }
if ($env:CORE_DB_URL -notlike "jdbc:mysql://127.0.0.1:$DatabasePort/campus_http?*") {
    throw 'Run this script through test-mysql.ps1 -HttpSmoke against its isolated database.'
}
if ([System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port -contains $Port) {
    throw "Port $Port is occupied; no existing application will be reused."
}
$jar = Join-Path (Split-Path $PSScriptRoot -Parent) 'backend/target/campus-animal-core-0.1.0-SNAPSHOT.jar'
$client = Join-Path $MySqlHome 'bin/mysql.exe'
$baseUrl = "http://127.0.0.1:$Port/api/v1"
$observations = [System.Collections.Generic.List[object]]::new()
function Start-TestApplication([string]$phase) {
    $process = Start-Process -FilePath (Join-Path $JavaHome 'bin/java.exe') -ArgumentList @(
        '-jar', "`"$jar`"", "--server.port=$Port", '--server.address=127.0.0.1',
        '--management.health.redis.enabled=false', '--management.health.rabbit.enabled=false'
    ) -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $RunRoot "http-$phase-stdout.log") -RedirectStandardError (Join-Path $RunRoot "http-$phase-stderr.log")
    try {
        for ($attempt=0; $attempt -lt 45; $attempt++) {
            if ($process.HasExited) { throw "Application exited; inspect $RunRoot" }
            try {
                $response = Invoke-WebRequest "$baseUrl/animals" -SkipHttpErrorCheck -TimeoutSec 2
                if ($response.StatusCode -eq 200) { return $process }
            } catch { }
            Start-Sleep -Seconds 1
        }
        throw "Application did not become ready; inspect $RunRoot"
    } catch {
        if (-not $process.HasExited) { Stop-Process -Id $process.Id; $process.WaitForExit() }
        throw
    }
}
function Check-Response([string]$path, [int]$expected, [string]$phase) {
    $response = Invoke-WebRequest "$baseUrl$path" -SkipHttpErrorCheck -TimeoutSec 10 -Headers @{'X-Request-Id'='animal-http-smoke'}
    if ($response.StatusCode -ne $expected) { throw "Expected $expected for $path, got $($response.StatusCode)" }
    $body = $response.Content | ConvertFrom-Json
    if ($response.Content -match 'precise-location-canary|reporterId|reviewerId|geofence|areaId') { throw "Private field exposed at $path" }
    if ($expected -ge 400 -and (-not $body.code -or $body.requestId -ne 'animal-http-smoke')) { throw 'Invalid error envelope' }
    $observations.Add([ordered]@{phase=$phase; path=$path; status=$response.StatusCode; body=$body})
    return $body
}
$appProcess = $null
try {
    $appProcess = Start-TestApplication 'before-restart'
    $empty = Check-Response '/animals' 200 'empty-database'
    if ($empty.total -ne 0 -or $empty.items.Count -ne 0) { throw 'Expected empty fresh database' }
    $fixture = @"
INSERT INTO activity_areas(id,public_name,geofence_ciphertext,privacy_level) VALUES(7000,'Campus North','precise-location-canary',2);
INSERT INTO animals(id,area_id,display_name,species,appearance,status,created_at,updated_at) VALUES
(101,7000,'Snow','CAT','White short fur','NORMAL','2026-01-01 01:02:03.123','2026-01-01 01:02:03.123'),
(102,7000,'Archived','DOG','Brown fur','ARCHIVED','2026-01-01 01:02:03.123','2026-01-01 01:02:03.123'),
(103,7000,'Deceased','OTHER','Grey fur','DECEASED','2026-01-01 01:02:03.123','2026-01-01 01:02:03.123');
"@
    & $client --no-defaults --host=127.0.0.1 "--port=$DatabasePort" --user=root --database=campus_http --execute=$fixture
    if ($LASTEXITCODE -ne 0) { throw 'Fixture insertion failed' }
    $list = Check-Response '/animals?size=1&sort=createdAt,asc' 200 'before-restart'
    if ($list.total -ne 1 -or $list.items.Count -ne 1 -or $list.items[0].id -ne 101 -or $list.page -ne 0 -or $list.size -ne 1) { throw 'Invalid visible list or pagination' }
    $detail = Check-Response '/animals/101' 200 'before-restart'
    $fields = ($detail.PSObject.Properties.Name | Sort-Object) -join ','
    if ($fields -ne 'appearance,areaName,displayName,id,species,status') { throw "Unexpected public fields: $fields" }
    foreach ($id in @(102,103,999)) { $null = Check-Response "/animals/$id" 404 'before-restart' }
    foreach ($status in @('ARCHIVED','DECEASED')) {
        $filtered = Check-Response "/animals?status=$status" 200 'before-restart'
        if ($filtered.total -ne 0 -or $filtered.items.Count -ne 0) { throw 'Status filter bypasses visibility' }
    }
    $null = Check-Response '/animals?size=101' 400 'before-restart'
    $null = Check-Response '/animals?sort=id,desc' 400 'before-restart'
    Stop-Process -Id $appProcess.Id
    $appProcess.WaitForExit()
    $appProcess = Start-TestApplication 'after-restart'
    $persisted = Check-Response '/animals/101' 200 'after-restart'
    if (($persisted | ConvertTo-Json -Compress) -ne ($detail | ConvertTo-Json -Compress)) { throw 'Persisted detail changed after restart' }
    $listAfterRestart = Check-Response '/animals' 200 'after-restart'
    if ($listAfterRestart.total -ne 1 -or $listAfterRestart.items[0].id -ne 101) { throw 'Visible data changed after restart' }
    $resultFile = Join-Path $RunRoot 'http-results.json'
    $observations | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $resultFile -Encoding utf8
    Write-Output "HTTP smoke passed: $($observations.Count) requests, including persistence after application restart. Evidence: $resultFile"
} finally {
    if ($null -ne $appProcess -and -not $appProcess.HasExited) { Stop-Process -Id $appProcess.Id; $appProcess.WaitForExit() }
}

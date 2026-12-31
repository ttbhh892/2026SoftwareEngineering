param(
    [Parameter(Mandatory=$true)][string]$MySqlHome,
    [Parameter(Mandatory=$true)][string]$JavaHome,
    [int]$Port = 13384,
    [switch]$HttpSmoke,
    [int]$HttpPort = 18081
)
$ErrorActionPreference = 'Stop'
$mysqlBase = (Resolve-Path -LiteralPath $MySqlHome).Path
$javaBase = (Resolve-Path -LiteralPath $JavaHome).Path
$mysqlExe = Join-Path $mysqlBase 'bin/mysqld.exe'
$mysqlClient = Join-Path $mysqlBase 'bin/mysql.exe'
$mysqlAdmin = Join-Path $mysqlBase 'bin/mysqladmin.exe'
if ((& $mysqlExe --version) -notmatch 'Ver 8\.4\.') { throw 'This test runner requires MySQL 8.4.' }
if ([System.Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port -contains $Port) {
    throw "Port $Port is occupied; no existing database will be reused."
}
$runRoot = Join-Path ([System.IO.Path]::GetTempPath()) ('campus-animal-tests-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $runRoot | Out-Null
$mysqlData = Join-Path $runRoot 'data'
$log = Join-Path $runRoot 'verify.log'
Write-Output "Isolated test files: $runRoot"
& $mysqlExe --no-defaults --initialize-insecure "--basedir=$mysqlBase" "--datadir=$mysqlData" --console *> (Join-Path $runRoot 'initialize.log')
if ($LASTEXITCODE -ne 0) { throw "MySQL initialization failed; inspect $runRoot" }
$testDbProcess = Start-Process -FilePath $mysqlExe -ArgumentList @(
    '--no-defaults', "--basedir=`"$mysqlBase`"", "--datadir=`"$mysqlData`"", "--port=$Port",
    '--bind-address=127.0.0.1', '--mysqlx=0', '--skip-log-bin', '--default-time-zone=+00:00', '--console'
) -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $runRoot 'mysql-stdout.log') -RedirectStandardError (Join-Path $runRoot 'mysql-stderr.log')
$exitCode = 1
try {
    $ready = $false
    for ($attempt=0; $attempt -lt 25; $attempt++) {
        Start-Sleep -Seconds 1
        & $mysqlClient --no-defaults --host=127.0.0.1 "--port=$Port" --user=root --connect-timeout=1 --execute='SELECT 1' 2>$null | Out-Null
        if ($LASTEXITCODE -eq 0) { $ready = $true; break }
    }
    if (-not $ready) { throw "MySQL did not become ready; inspect $runRoot" }
    & $mysqlClient --no-defaults --host=127.0.0.1 "--port=$Port" --user=root --execute="CREATE DATABASE campus_test CHARACTER SET utf8mb4; CREATE DATABASE campus_migration CHARACTER SET utf8mb4; CREATE USER 'campus_test'@'localhost' IDENTIFIED BY 'animal-test-only'; GRANT ALL ON campus_test.* TO 'campus_test'@'localhost'; GRANT ALL ON campus_migration.* TO 'campus_test'@'localhost';"
    if ($LASTEXITCODE -ne 0) { throw 'Test database setup failed' }
    $env:JAVA_HOME = $javaBase
    $env:Path = (Join-Path $javaBase 'bin') + ';' + $env:Path
    $env:CAMPUS_TEST_DB_URL = "jdbc:mysql://127.0.0.1:$Port/campus_test?serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false"
    $env:CAMPUS_MIGRATION_DB_URL = "jdbc:mysql://127.0.0.1:$Port/campus_migration?serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false"
    $env:CAMPUS_TEST_DB_USER = 'campus_test'
    $env:CAMPUS_TEST_DB_PASSWORD = 'animal-test-only'
    Push-Location (Split-Path $PSScriptRoot -Parent)
    try {
        & .\mvnw.cmd --batch-mode --no-transfer-progress verify *> $log
        $exitCode = $LASTEXITCODE
    } finally { Pop-Location }
    Select-String -Path $log -Pattern 'Tests run:|BUILD SUCCESS|BUILD FAILURE|\[ERROR\]   [A-Za-z]+Tests\.' | ForEach-Object { $_.Line }
    Write-Output "Full test log: $log"
    if ($exitCode -eq 0 -and $HttpSmoke) {
        & $mysqlClient --no-defaults --host=127.0.0.1 "--port=$Port" --user=root --execute="CREATE DATABASE campus_http CHARACTER SET utf8mb4; GRANT ALL ON campus_http.* TO 'campus_test'@'localhost';"
        if ($LASTEXITCODE -ne 0) { throw 'HTTP test database setup failed' }
        $env:CORE_DB_URL = "jdbc:mysql://127.0.0.1:$Port/campus_http?serverTimezone=UTC&allowPublicKeyRetrieval=true&useSSL=false"
        $env:CORE_DB_USER = 'campus_test'
        $env:CORE_DB_PASSWORD = 'animal-test-only'
        & (Join-Path $PSScriptRoot 'test-animal-http.ps1') -MySqlHome $mysqlBase -JavaHome $javaBase -DatabasePort $Port -Port $HttpPort -RunRoot $runRoot
    }
} finally {
    if ($ready) {
        & $mysqlAdmin --no-defaults --host=127.0.0.1 "--port=$Port" --user=root shutdown 2>$null
    } elseif (-not $testDbProcess.HasExited) {
        Stop-Process -Id $testDbProcess.Id
    }
}
exit $exitCode

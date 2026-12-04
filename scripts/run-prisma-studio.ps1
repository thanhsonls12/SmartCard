[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$backend = Join-Path $root 'backend'
$stateDir = Join-Path $root '.cache\launcher'
$logDir = Join-Path $root ('logs\run-prisma-studio-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
$studioPort = 5555
$studioUrl = "http://localhost:$studioPort"
$studioProbeUrl = "http://127.0.0.1:$studioPort"
$composeFile = Join-Path $root 'compose.yml'
$envFile = Join-Path $backend '.env'
New-Item -ItemType Directory -Force -Path $stateDir | Out-Null
. (Join-Path $PSScriptRoot 'managed-process.ps1')

function Test-Listening([int]$Port) {
    return [bool](Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue)
}

function Assert-StudioListener([System.Diagnostics.Process]$Process) {
    $listeners = @(Get-NetTCPConnection -LocalPort $studioPort -State Listen -ErrorAction SilentlyContinue)
    if ($listeners.Count -eq 0) { return $false }
    foreach ($listener in $listeners) {
        if ($listener.OwningProcess -ne $Process.Id -or $listener.LocalAddress -notin @('127.0.0.1', '::1')) {
            throw "Port $studioPort is not owned exclusively by the managed loopback-only Prisma Studio."
        }
    }
    return $true
}

$lockPath = Join-Path $stateDir 'prisma-studio.lock'
try {
    $lock = [IO.File]::Open($lockPath, 'OpenOrCreate', 'ReadWrite', 'None')
} catch [IO.IOException] {
    throw 'Another Prisma Studio launch is in progress. Retry after it finishes.'
}
try {
    if (-not (Test-Path -LiteralPath $envFile -PathType Leaf)) {
        throw 'Missing backend/.env. Configure it from backend/.env.example first.'
    }
    $existing = Get-ManagedProcess -Role 'prisma-studio'
    if ($existing) {
        if (-not (Assert-StudioListener $existing)) { throw 'Managed Prisma Studio is active but is not listening. Retry when ready.' }
    } elseif (Test-Listening $studioPort) {
        throw "Port $studioPort is occupied by an unmanaged process. No process was adopted, stopped, or replaced."
    }

    $node = (Get-Command node.exe -ErrorAction Stop).Source
    $entry = Join-Path $backend 'node_modules\prisma\build\index.js'
    if (-not (Test-Path -LiteralPath $entry -PathType Leaf)) {
        throw 'Prisma CLI is missing; install the Backend dependencies first.'
    }
    Push-Location $backend
    try {
        @'
import 'dotenv/config';
let valid = false;
try {
  const url = new URL(process.env.DATABASE_URL ?? '');
  valid = ['postgresql:', 'postgres:'].includes(url.protocol)
    && ['localhost', '127.0.0.1', '[::1]'].includes(url.hostname)
    && url.port === '15434' && url.pathname === '/labaccess';
} catch {}
if (!valid) {
  console.error('DATABASE_URL must select local PostgreSQL labaccess on port 15434. No credentials were printed.');
  process.exitCode = 1;
}
'@ | & $node --input-type=module
        if ($LASTEXITCODE -ne 0) { throw 'Local database configuration check failed; Studio was not started.' }
    } finally { Pop-Location }

    $docker = (Get-Command docker.exe -ErrorAction Stop).Source
    $running = (& $docker compose -f $composeFile ps --status running --quiet postgres | Out-String).Trim()
    if ($LASTEXITCODE -ne 0) { throw 'Docker Compose is unavailable. Start Docker Desktop and retry.' }
    if (-not $running) {
        if (Test-Listening 15434) { throw 'Port 15434 is occupied but the Compose PostgreSQL service is not running.' }
        & $docker compose -f $composeFile up -d --wait --wait-timeout 180 postgres
        if ($LASTEXITCODE -ne 0) { throw 'PostgreSQL did not become healthy; Prisma Studio was not started.' }
    }
    $databaseUser = (& $docker compose -f $composeFile exec -T postgres printenv POSTGRES_USER | Out-String).Trim()
    if ($LASTEXITCODE -ne 0 -or -not $databaseUser) { throw 'Cannot determine the configured PostgreSQL user.' }
    $ready = $false
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        & $docker compose -f $composeFile exec -T postgres pg_isready -q -U $databaseUser -d labaccess
        if ($LASTEXITCODE -eq 0) { $ready = $true; break }
        Start-Sleep -Milliseconds 500
    }
    if (-not $ready) { throw 'PostgreSQL did not become ready; Prisma Studio was not started.' }
    $databaseName = (& $docker compose -f $composeFile exec -T postgres psql -U $databaseUser -d labaccess -tAc 'SELECT current_database()' | Out-String).Trim()
    if ($LASTEXITCODE -ne 0 -or $databaseName -ne 'labaccess' -or -not (Test-Listening 15434)) {
        throw 'PostgreSQL did not confirm database labaccess on port 15434; Studio was not started.'
    }

    if ($existing) {
        $null = Invoke-WebRequest -Uri $studioProbeUrl -UseBasicParsing -TimeoutSec 5
        Start-Process $studioUrl
        Write-Host "[OK]   Reusing Prisma Studio PID $($existing.Id) at $studioUrl"
        exit 0
    }

    New-Item -ItemType Directory -Force -Path $logDir | Out-Null
    $stdout = Join-Path $logDir 'studio.out.log'
    $stderr = Join-Path $logDir 'studio.err.log'
    $process = Start-Process -FilePath $node `
        -ArgumentList @('"' + $entry + '"', 'studio', '--port', "$studioPort", '--browser', 'none') `
        -WorkingDirectory $backend -PassThru -WindowStyle Hidden `
        -RedirectStandardOutput $stdout -RedirectStandardError $stderr
    Register-ManagedProcess -Role 'prisma-studio' -Process $process
    $ready = $false
    try {
        for ($attempt = 0; $attempt -lt 120; $attempt++) {
            $process.Refresh()
            if ($process.HasExited) { throw "Prisma Studio exited during startup. See $stderr" }
            if (Assert-StudioListener $process) {
                try {
                    $response = Invoke-WebRequest -Uri $studioProbeUrl -UseBasicParsing -TimeoutSec 2
                    if ($response.StatusCode -eq 200) { $ready = $true; break }
                } catch { }
            }
            Start-Sleep -Milliseconds 500
        }
        if (-not $ready) { throw "Prisma Studio did not become ready. See $stderr" }
    } catch {
        Stop-ManagedProcess -Role 'prisma-studio'
        throw
    }
    Start-Process $studioUrl
    Write-Host '[OK]   PostgreSQL database: labaccess (127.0.0.1:15434)'
    Write-Host "[OK]   Prisma Studio PID $($process.Id): $studioUrl"
    Write-Host '[INFO] Local development/demo only. Studio has database write access; do not expose it through a proxy or tunnel.'
} finally {
    $lock.Dispose()
}

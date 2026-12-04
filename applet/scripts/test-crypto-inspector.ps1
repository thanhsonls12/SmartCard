[CmdletBinding()]
param([string]$JavaHome = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$run = Join-Path $root ('applet/build/crypto-run-' + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
New-Item -ItemType Directory -Path $run | Out-Null
$classpathFile = Join-Path $root 'desktop/target/crypto-classpath.txt'
$ErrorActionPreference = 'Continue'
& mvn.cmd -q -f (Join-Path $root 'desktop/pom.xml') test-compile dependency:build-classpath "-Dmdep.outputFile=$classpathFile" 2>&1 | ForEach-Object { Write-Host "      $_" }
$compileExit = $LASTEXITCODE
$ErrorActionPreference = 'Stop'
if ($compileExit -ne 0) { throw "Desktop test compile failed with exit code $compileExit" }
$classpath = (Join-Path $root 'desktop/target/test-classes') + ';' + (Join-Path $root 'desktop/target/classes') + ';' + [IO.File]::ReadAllText($classpathFile).Trim()
$java = Join-Path $JavaHome 'bin/java.exe'
$utf8 = New-Object System.Text.UTF8Encoding($false)
$previousOutputEncoding = [Console]::OutputEncoding
[Console]::OutputEncoding = $utf8
$manifest = [ordered]@{ startedAt = (Get-Date).ToString('o'); pass = $false; runnerExit = $null; evidence = $run }
try {
    $ErrorActionPreference = 'Continue'
    & $java '--enable-native-access=ALL-UNNAMED' '-Dstdout.encoding=UTF-8' '-Dstderr.encoding=UTF-8' -cp $classpath vn.labaccess.desktop.CryptoInspectorVerify $root $run 2>&1 | Tee-Object -FilePath (Join-Path $run 'runtime.log')
    $runnerExit = $LASTEXITCODE
    $manifest.runnerExit = $runnerExit
    if ($runnerExit -ne 0) { throw "Crypto Inspector runtime verification failed with exit code $runnerExit" }
    $manifest.pass = $true
} finally {
    [Console]::OutputEncoding = $previousOutputEncoding
    $manifest.finishedAt = (Get-Date).ToString('o')
    $manifest | ConvertTo-Json -Depth 5 | Set-Content (Join-Path $run 'manifest.json') -Encoding utf8
    Write-Host "Crypto Inspector evidence: $run"
}

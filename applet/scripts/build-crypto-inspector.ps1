[CmdletBinding()]
param(
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$JcHomeTools = $env:JC_HOME_TOOLS
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$build = Join-Path $root 'build/crypto-inspector'
$source = Join-Path $build 'src'
$classes = Join-Path $build 'classes'
$output = Join-Path $build 'deliverables'
foreach ($tool in @((Join-Path $JavaHome 'bin/javac.exe'), (Join-Path $JcHomeTools 'bin/converter.bat'))) {
    if (-not (Test-Path $tool)) { throw "Missing tool: $tool" }
}
if (Test-Path $build) { Remove-Item -LiteralPath $build -Recurse -Force }
New-Item -ItemType Directory -Force -Path $source, $classes, $output | Out-Null
Copy-Item -Path (Join-Path $root 'src/*') -Destination $source -Recurse -Force
Copy-Item -Path (Join-Path $root 'demo-src/vn') -Destination $source -Recurse -Force
$utf8 = New-Object System.Text.UTF8Encoding($false)
foreach ($entry in @('enrollment/Personalization', 'photo/PhotoStore')) {
    $file = Join-Path $source "vn/labaccess/card/$entry.java"
    $text = [IO.File]::ReadAllText($file)
    $name = Split-Path $entry -Leaf
    $injection = [IO.File]::ReadAllText((Join-Path $root "demo-src/injections/$name.java.inc"))
    $index = $text.LastIndexOf('}')
    [IO.File]::WriteAllText($file, $text.Substring(0, $index) + $injection + "}`n", $utf8)
}
function Replace-Required {
    param([string]$Text, [string]$Anchor, [string]$Replacement, [string]$Label)
    if (-not $Text.Contains($Anchor)) { throw "Anchor not found for demo patch: $Label" }
    return $Text.Replace($Anchor, $Replacement)
}
$file = Join-Path $source 'vn/labaccess/card/LabAccessApplet.java'
$text = [IO.File]::ReadAllText($file)
$text = Replace-Required -Text $text -Anchor '    private final PinStore pins;' -Label 'inspector field' -Replacement @'
    private final vn.labaccess.card.profile.CryptoInspectorHandler inspector;
    private final PinStore pins;
'@
$text = Replace-Required -Text $text -Anchor '        this.pins = pins;' -Label 'inspector construction' -Replacement @'
        this.inspector = new vn.labaccess.card.profile.CryptoInspectorHandler(state, pins, personalization, photos);
        this.pins = pins;
'@
$text = Replace-Required -Text $text -Anchor '            requireApplicationCla(buffer);' -Label 'inspector dispatch' -Replacement @'
            requireApplicationCla(buffer);
            if (ins >= (byte) 0x43 && ins <= (byte) 0x46) {
                inspector.handle(apdu, buffer, ins);
                return;
            }
'@
[IO.File]::WriteAllText($file, $text, $utf8)
function Invoke-Native {
    param([scriptblock]$Action)
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $output = & $Action 2>&1
        $code = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $previous
    }
    $output | ForEach-Object { Write-Host "      $_" }
    return $code
}

$sources = @(Get-ChildItem $source -Recurse -Filter '*.java' -File | ForEach-Object { $_.FullName })
$javacExit = Invoke-Native { & (Join-Path $JavaHome 'bin/javac.exe') -g -d $classes -source 10 -target 10 `
    -Xlint:-options -cp (Join-Path $JcHomeTools 'lib/api_classic-3.2.0.jar') @sources }
if ($javacExit -ne 0) { throw "Inspector javac failed with exit code $javacExit" }
$config = Get-Content (Join-Path $root 'configurations/labaccess.json') -Raw | ConvertFrom-Json
$config.inputConfig.outputDir = $output
foreach ($package in $config.inputConfig.inputPackages) {
    $package.baseDir = $classes
    $package.outputDir = $output
}
$configPath = Join-Path $build 'converter.json'
[IO.File]::WriteAllText($configPath, ($config | ConvertTo-Json -Depth 12), $utf8)
$converterExit = Invoke-Native { & (Join-Path $JcHomeTools 'bin/converter.bat') -config $configPath }
if ($converterExit -ne 0) { throw "Inspector converter failed with exit code $converterExit" }
$cap = Join-Path $output 'card/javacard/card.cap'
if (-not (Test-Path $cap)) { throw 'Missing inspector CAP' }
$verifyExit = Invoke-Native { & (Join-Path $JcHomeTools 'bin/verifycap.bat') $cap }
if ($verifyExit -ne 0) { throw "Inspector verifycap failed with exit code $verifyExit" }
Write-Host "CRYPTO INSPECTOR DEMO ONLY: $cap"
Get-FileHash $cap -Algorithm SHA256

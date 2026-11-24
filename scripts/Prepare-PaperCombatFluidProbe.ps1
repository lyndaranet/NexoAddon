param(
    [Parameter(Mandatory=$true)][string]$PaperJar,
    [Parameter(Mandatory=$true)][string]$AcceptedEulaFile,
    [Parameter(Mandatory=$true)][string]$Maven,
    [Parameter(Mandatory=$true)][string]$RunDirectory,
    [ValidateRange(1024,65535)][int]$ServerPort = 29193
)
$ErrorActionPreference = 'Stop'
$taskRoot = Split-Path $PSScriptRoot -Parent
$taskRun = [IO.Path]::GetFullPath($RunDirectory)
if ($taskRun.Contains('!')) { throw 'Paperclip rejects ! in paths; choose a RunDirectory outside that path.' }
if (Test-Path -LiteralPath $taskRun) { throw 'Use a fresh, isolated RunDirectory.' }
if ((Get-Content -LiteralPath $AcceptedEulaFile -Raw) -notmatch '(?m)^eula=true\s*$') { throw 'Supply an existing accepted EULA file.' }
New-Item -ItemType Directory -Path "$taskRun/stage", "$taskRun/server/plugins" | Out-Null
Push-Location -LiteralPath $taskRoot
try {
    & $Maven -o -B compile dependency:build-classpath "-Dmdep.outputFile=$taskRun/classpath.txt"
    if ($LASTEXITCODE -ne 0) { throw 'Compile/classpath failed.' }
    $taskClasspath = (Get-Content -LiteralPath "$taskRun/classpath.txt" -Raw).Trim()
    # Include the existing equipment, potion, resistance and cooldown helpers. Only the probe is enabled.
    Copy-Item -LiteralPath "$taskRoot/target/classes/zone" -Destination "$taskRun/stage" -Recurse
    $taskFoliaJar = $taskClasspath -split ';' | Where-Object { $_ -match '[\\/]FoliaLib[\\/].*\.jar$' } | Select-Object -First 1
    if (!$taskFoliaJar) { throw 'FoliaLib dependency missing from classpath.' }
    Push-Location -LiteralPath "$taskRun/stage"
    try { & jar xf $taskFoliaJar com/tcoded/folialib } finally { Pop-Location }
    if ($LASTEXITCODE -ne 0) { throw 'FoliaLib extraction failed.' }
    $taskBlockDataJar = $taskClasspath -split ';' | Where-Object { $_ -match '[\\/]custom-block-data[\\/].*\.jar$' } | Select-Object -First 1
    if (!$taskBlockDataJar) { throw 'CustomBlockData dependency missing.' }
    Push-Location -LiteralPath "$taskRun/stage"
    try { & jar xf $taskBlockDataJar com/jeff_media/customblockdata } finally { Pop-Location }
    # Bundled mechanic signatures reference Nexo classes. Supply classes without enabling Nexo.
    $taskNexoJar = $taskClasspath -split ';' | Where-Object { $_ -match '[\\/]com[\\/]nexomc[\\/]nexo[\\/].*\.jar$' } | Select-Object -First 1
    if (!$taskNexoJar) { throw 'Nexo dependency missing from classpath.' }
    Push-Location -LiteralPath "$taskRun/stage"
    try { & jar xf $taskNexoJar com/nexomc/nexo } finally { Pop-Location }
    if ($LASTEXITCODE -ne 0) { throw 'Nexo class extraction failed.' }
    & javac --release 21 -encoding UTF-8 -cp "$taskRoot/target/classes;$taskClasspath" -d "$taskRun/stage" "$taskRoot/src/integration/java/zone/vao/nexoAddon/items/mechanics/PaperCombatFluidProbe.java"
    if ($LASTEXITCODE -ne 0) { throw 'Probe compilation failed.' }
    @'
name: PaperCombatFluidProbe
version: 1.0
main: zone.vao.nexoAddon.items.mechanics.PaperCombatFluidProbe
api-version: '26.1'
'@ | Set-Content -LiteralPath "$taskRun/stage/plugin.yml" -Encoding utf8
    & jar cf "$taskRun/server/plugins/probe.jar" -C "$taskRun/stage" .
    if ($LASTEXITCODE -ne 0) { throw 'Probe packaging failed.' }
    Copy-Item -LiteralPath $PaperJar -Destination "$taskRun/server/paper.jar"
    Copy-Item -LiteralPath $AcceptedEulaFile -Destination "$taskRun/server/eula.txt"
    @"
server-ip=127.0.0.1
server-port=$ServerPort
online-mode=false
level-type=minecraft:flat
generate-structures=false
spawn-protection=0
view-distance=2
simulation-distance=2
max-players=1
enable-query=false
enable-rcon=false
"@ | Set-Content -LiteralPath "$taskRun/server/server.properties" -Encoding ascii
    Write-Output "Prepared isolated probe: $taskRun/server (java '-Dterminal.jline=false' '-Dterminal.ansi=false' -Xmx1G -jar paper.jar --nogui); inspect PASS or FAILED."
} finally { Pop-Location }


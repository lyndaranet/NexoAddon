param(
    [Parameter(Mandatory=$true)][string]$PaperJar,
    [Parameter(Mandatory=$true)][string]$AcceptedEulaFile,
    [Parameter(Mandatory=$true)][string]$Maven,
    [Parameter(Mandatory=$true)][string]$RunDirectory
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
    & javac --release 21 -encoding UTF-8 -cp "$taskRoot/target/classes;$taskClasspath" -d "$taskRun/stage" "$taskRoot/src/integration/java/zone/vao/nexoAddon/items/mechanics/PaperPassiveProbe.java"
    if ($LASTEXITCODE -ne 0) { throw 'Probe compilation failed.' }
    # Include the shared condition/application helpers as well as the passive source tracker.
    Copy-Item -LiteralPath "$taskRoot/target/classes/zone" -Destination "$taskRun/stage" -Recurse -Force
    @'
name: PaperPassiveProbe
version: 1.0
main: zone.vao.nexoAddon.items.mechanics.PaperPassiveProbe
api-version: '26.1'
'@ | Set-Content -LiteralPath "$taskRun/stage/plugin.yml" -Encoding utf8
    & jar cf "$taskRun/server/plugins/probe.jar" -C "$taskRun/stage" .
    if ($LASTEXITCODE -ne 0) { throw 'Probe packaging failed.' }
    Copy-Item -LiteralPath $PaperJar -Destination "$taskRun/server/paper.jar"
    Copy-Item -LiteralPath $AcceptedEulaFile -Destination "$taskRun/server/eula.txt"
    @'
server-ip=127.0.0.1
server-port=29184
online-mode=false
level-type=minecraft:flat
generate-structures=false
spawn-protection=0
view-distance=2
simulation-distance=2
max-players=1
enable-query=false
enable-rcon=false
'@ | Set-Content -LiteralPath "$taskRun/server/server.properties" -Encoding ascii
    Write-Output "Prepared isolated probe: $taskRun/server (java -Xmx1G -jar paper.jar --nogui); inspect PASS or FAILED."
} finally { Pop-Location }

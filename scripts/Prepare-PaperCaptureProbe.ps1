param(
    [Parameter(Mandatory=$true)][string]$PaperJar,
    [Parameter(Mandatory=$true)][string]$AcceptedEulaFile,
    [Parameter(Mandatory=$true)][string]$Maven,
    [string]$RunDirectory,
    [string]$ModelEngineJar,
    [string]$Blueprint
)
$ErrorActionPreference = 'Stop'
$taskRoot = Split-Path $PSScriptRoot -Parent
Set-Location -LiteralPath $taskRoot
$taskRun = if ($RunDirectory) { [System.IO.Path]::GetFullPath($RunDirectory) } else { Join-Path $taskRoot 'run/mob-capture-probe' }
if ($taskRun.Contains('!')) { throw 'Paperclip rejects ! in paths; specify -RunDirectory outside that path.' }
if (Test-Path -LiteralPath $taskRun) { throw 'Probe directory exists. Use a fresh workspace or archive the prior run first.' }
if ((Get-Content -LiteralPath $AcceptedEulaFile -Raw) -notmatch '(?m)^eula=true\s*$') { throw 'Supply an existing accepted EULA file.' }
if (($ModelEngineJar -and !$Blueprint) -or ($Blueprint -and !$ModelEngineJar)) { throw 'Supply ModelEngineJar and Blueprint together.' }
New-Item -ItemType Directory -Path $taskRun | Out-Null
& $Maven -o -B compile dependency:build-classpath "-Dmdep.outputFile=$taskRun/classpath.txt"
if ($LASTEXITCODE -ne 0) { throw 'Module/dependency build failed' }
$taskClasspath = (Get-Content -LiteralPath "$taskRun/classpath.txt" -Raw).Trim()
$taskStage = Join-Path $taskRun 'stage'
New-Item -ItemType Directory -Path $taskStage | Out-Null
& javac --release 21 -encoding UTF-8 -cp "$taskRoot/target/classes;$taskClasspath" -d $taskStage "$taskRoot/src/integration/java/zone/vao/nexoAddon/capture/PaperCaptureProbe.java"
if ($LASTEXITCODE -ne 0) { throw 'Probe compilation failed' }
$taskPackage = Join-Path $taskStage 'zone/vao/nexoAddon/capture'
foreach ($taskName in @('CaptureStore','CaptureService','CapturePayload','ModelEngineCapture')) {
    Get-ChildItem -LiteralPath "$taskRoot/target/classes/zone/vao/nexoAddon/capture" -Filter "$taskName*.class" |
        Copy-Item -Destination $taskPackage
}
$taskH2 = ($taskClasspath -split ';' | Where-Object { $_ -match 'h2-2\.3\.232\.jar$' } | Select-Object -First 1)
if (!$taskH2) { throw 'H2 test dependency missing' }
Push-Location -LiteralPath $taskStage
try { & jar xf $taskH2 } finally { Pop-Location }
@'
name: PaperCaptureProbe
version: 1.0
main: zone.vao.nexoAddon.capture.PaperCaptureProbe
api-version: '26.1'
softdepend: [ModelEngine]
'@ | Set-Content -LiteralPath "$taskStage/plugin.yml" -Encoding utf8
& jar cf "$taskRun/probe.jar" -C $taskStage .
foreach ($taskRole in @('a','b')) {
    $taskServer = Join-Path $taskRun $taskRole
    New-Item -ItemType Directory -Path "$taskServer/plugins" | Out-Null
    Copy-Item -LiteralPath $PaperJar -Destination "$taskServer/paper.jar"
    Copy-Item -LiteralPath $AcceptedEulaFile -Destination "$taskServer/eula.txt"
    Copy-Item -LiteralPath "$taskRun/probe.jar" -Destination "$taskServer/plugins/probe.jar"
    $taskPort = if ($taskRole -eq 'a') { 29181 } else { 29182 }
    @"
server-ip=127.0.0.1
server-port=$taskPort
online-mode=false
level-type=minecraft:flat
generate-structures=false
spawn-protection=0
view-distance=2
simulation-distance=2
max-players=1
enable-query=false
enable-rcon=false
"@ | Set-Content -LiteralPath "$taskServer/server.properties" -Encoding ascii
    if ($ModelEngineJar) {
        Copy-Item -LiteralPath $ModelEngineJar -Destination "$taskServer/plugins/ModelEngine.jar"
        New-Item -ItemType Directory -Path "$taskServer/plugins/ModelEngine/blueprints" -Force | Out-Null
        Copy-Item -LiteralPath $Blueprint -Destination "$taskServer/plugins/ModelEngine/blueprints/"
    }
}
Write-Output "Prepared $taskRun. Start each Paper process in its a or b directory with -Dprobe.role=a|b and -Dprobe.shared=$taskRun. Optional: -Dprobe.model=<blueprint filename without extension>. Inspect PASS or *.failed, then stop both servers. This is an isolated H2/Paper probe; DBM/HuskSync/Nexo/protection staging remains separate."

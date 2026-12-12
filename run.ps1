param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^[0-9]{4,20}$')]
    [string]$StudentId,
    [string]$ResultsDirectory = 'results',
    [switch]$Offline
)

$ErrorActionPreference = 'Stop'
$javaHome = $env:JAVA_HOME
if ($javaHome) {
    $java = Join-Path $javaHome 'bin/java.exe'
    $javac = Join-Path $javaHome 'bin/javac.exe'
} else {
    $java = (Get-Command java -CommandType Application).Source
    $javac = (Get-Command javac -CommandType Application).Source
}

Push-Location -LiteralPath $PSScriptRoot
try {
    $destination = $ResultsDirectory
    if (-not [IO.Path]::IsPathRooted($destination)) {
        $destination = Join-Path $PSScriptRoot $destination
    }
    $destination = [IO.Path]::GetFullPath($destination)
    Write-Host ('Run started {0}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss zzz'))
    $maven = Get-Command mvn -CommandType Application -ErrorAction SilentlyContinue
    if (-not $Offline -and $maven) {
        & $maven.Source -q compile exec:java ('-Dexec.args={0} "{1}"' -f $StudentId, $destination)
        if ($LASTEXITCODE -ne 0) { throw "Maven execution failed ($LASTEXITCODE)." }
    } else {
        $classes = Join-Path $PSScriptRoot 'target/classes'
        $jar = Join-Path $PSScriptRoot 'vendor/repository/org/cloudbus/cloudsim/cloudsim/3.0.3/cloudsim-3.0.3.jar'
        $files = @(Get-ChildItem -LiteralPath 'src/main/java' -Recurse -Filter '*.java' | ForEach-Object FullName)
        New-Item -ItemType Directory -Force -Path $classes | Out-Null
        & $javac --release 17 -encoding UTF-8 -classpath $jar -d $classes $files
        if ($LASTEXITCODE -ne 0) { throw "Java compilation failed ($LASTEXITCODE)." }
        & $java -cp "$classes;$jar" org.cloudbus.cloudsim.examples.Exe2Cloud $StudentId $destination
        if ($LASTEXITCODE -ne 0) { throw "Simulation failed ($LASTEXITCODE)." }
    }
    Write-Host ('Run finished {0}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss zzz'))
} finally {
    Pop-Location
}

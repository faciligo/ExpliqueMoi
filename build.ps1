<#
  Compile l'APK dans Docker (aucune installation d'Android Studio nécessaire).
  Usage :  .\build.ps1            -> APK de debug dans .\out\
           .\build.ps1 test       -> lance les tests unitaires
#>
param([string]$Task = "assembleDebug")

$ErrorActionPreference = "Stop"
$root = $PSScriptRoot

docker build -f "$root\Dockerfile.build" -t expliquemoi-build "$root"
if ($LASTEXITCODE -ne 0) { throw "Construction de l'image échouée" }

docker run --rm `
  -v "${root}:/project" `
  -v "expliquemoi-gradle-cache:/gradle-cache" `
  expliquemoi-build gradle --no-daemon $Task
if ($LASTEXITCODE -ne 0) { throw "Gradle a échoué" }

if ($Task -eq "assembleDebug") {
    New-Item -ItemType Directory -Force -Path "$root\out" | Out-Null
    Copy-Item "$root\app\build\outputs\apk\debug\app-debug.apk" "$root\out\ExpliqueMoi-debug.apk" -Force
    Write-Host "APK prêt : $root\out\ExpliqueMoi-debug.apk"
}

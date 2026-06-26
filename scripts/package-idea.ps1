$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$pluginRoot = Join-Path $root "idea"
Push-Location $pluginRoot
try {
    $gradleWrapper = Join-Path $pluginRoot "gradlew.bat"
    if (Test-Path $gradleWrapper) {
        & $gradleWrapper buildPlugin
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle wrapper build failed with exit code $LASTEXITCODE."
        }
        return
    }

    $gradleCommand = Get-Command gradle -ErrorAction SilentlyContinue
    if ($null -ne $gradleCommand) {
        gradle buildPlugin
        if ($LASTEXITCODE -ne 0) {
            throw "Gradle build failed with exit code $LASTEXITCODE."
        }
        return
    }

    $wrapperCacheRoot = Join-Path $env:USERPROFILE ".gradle\wrapper\dists"
    $cachedGradle = $null
    if (Test-Path $wrapperCacheRoot) {
        $cachedGradle = Get-ChildItem -Path $wrapperCacheRoot -Filter gradle.bat -Recurse -File -ErrorAction SilentlyContinue |
            Sort-Object -Property @{ Expression = {
                $match = [regex]::Match($_.FullName, "gradle-(\d+(?:\.\d+)*)\\bin\\gradle\.bat$")
                if ($match.Success) {
                    [version]$match.Groups[1].Value
                } else {
                    [version]"0.0"
                }
            }} -Descending |
            Select-Object -First 1
    }

    if ($null -eq $cachedGradle) {
        throw "Gradle is required to package the IDEA plugin. Install Gradle, add gradle to PATH, or add gradlew.bat to $pluginRoot."
    }

    & $cachedGradle.FullName buildPlugin
    if ($LASTEXITCODE -ne 0) {
        throw "Cached Gradle build failed with exit code $LASTEXITCODE."
    }
} finally {
    Pop-Location
}

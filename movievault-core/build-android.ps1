param(
    [string]$NdkHome = $env:ANDROID_NDK_HOME
)

$ErrorActionPreference = "Stop"

if (-not $NdkHome) {
    $ndkRoot = Join-Path $env:LOCALAPPDATA "Android\Sdk\ndk"
    if (Test-Path $ndkRoot) {
        $NdkHome = Get-ChildItem $ndkRoot | Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty FullName
    }
}

if (-not $NdkHome) {
    throw "ANDROID_NDK_HOME is not set and no NDK was found under $env:LOCALAPPDATA\Android\Sdk\ndk"
}

$env:ANDROID_NDK_HOME = $NdkHome
$jniLibs = Join-Path $PSScriptRoot "..\app\src\main\jniLibs"

Push-Location $PSScriptRoot
try {
    cargo ndk -t arm64-v8a -t x86_64 -o $jniLibs build --release
    if ($LASTEXITCODE -ne 0) {
        throw "cargo ndk build failed with exit code $LASTEXITCODE"
    }

    foreach ($abi in @("arm64-v8a", "x86_64")) {
        $abiDir = Join-Path $jniLibs $abi
        $src = Join-Path $abiDir "libmovievault_core.so"
        $dst = Join-Path $abiDir "libuniffi_movievault_core.so"
        if (Test-Path $src) {
            Move-Item -Path $src -Destination $dst -Force
        }
    }
} finally {
    Pop-Location
}

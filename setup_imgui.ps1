$ErrorActionPreference = "Stop"
$Url = "https://github.com/ocornut/imgui/archive/refs/tags/v1.90.4.zip"
$ZipPath = "third_party/imgui.zip"
$Dest = "third_party/imgui_temp"
$FinalDir = "third_party/imgui"

Write-Host "Creating directories..."
if (!(Test-Path "third_party")) { New-Item -ItemType Directory -Path "third_party" | Out-Null }
if (!(Test-Path $FinalDir)) { New-Item -ItemType Directory -Path $FinalDir | Out-Null }
if (!(Test-Path "$FinalDir/backends")) { New-Item -ItemType Directory -Path "$FinalDir/backends" | Out-Null }

Write-Host "Downloading ImGui v1.90.4 using curl..."
# Use curl.exe explicitly to avoid powershell alias issues
& curl.exe -L -o $ZipPath $Url

if (!(Test-Path $ZipPath)) {
    Write-Error "Download failed: File not found."
}

Write-Host "Extracting..."
Expand-Archive -Path $ZipPath -DestinationPath $Dest -Force

$SourceRoot = "$Dest/imgui-1.90.4"

if (!(Test-Path $SourceRoot)) {
    Write-Error "Extraction failed: Source directory not found."
}

Write-Host "Copying Core Files..."
Copy-Item "$SourceRoot/*.h" -Destination $FinalDir
Copy-Item "$SourceRoot/*.cpp" -Destination $FinalDir

Write-Host "Copying Backends (Win32 + OpenGL3)..."
Copy-Item "$SourceRoot/backends/imgui_impl_win32.*" -Destination "$FinalDir/backends"
Copy-Item "$SourceRoot/backends/imgui_impl_opengl3.*" -Destination "$FinalDir/backends"
Copy-Item "$SourceRoot/backends/imgui_impl_opengl3_loader.h" -Destination "$FinalDir/backends"

Write-Host "Cleaning up..."
Remove-Item $ZipPath -Force
Remove-Item $Dest -Recurse -Force

Write-Host "ImGui setup complete."
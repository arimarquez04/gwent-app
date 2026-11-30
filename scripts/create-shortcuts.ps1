<#
.SYNOPSIS
  Crea en el escritorio dos accesos directos: "Gwent MS" (levanta todo y abre el navegador) y "Gwent MS - Cerrar"
  (cierra lo que se levantó). Se corre una sola vez.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\create-shortcuts.ps1
#>
$ErrorActionPreference = 'Stop'
$desktop = [Environment]::GetFolderPath('Desktop')
$shell = New-Object -ComObject WScript.Shell
$powershell = Join-Path $env:WINDIR 'System32\WindowsPowerShell\v1.0\powershell.exe'

foreach ($item in @(
        @{ Name = 'Gwent MS'; Script = 'start.ps1'; Icon = 'imageres.dll,1' },
        @{ Name = 'Gwent MS - Cerrar'; Script = 'stop.ps1'; Icon = 'imageres.dll,93' })) {
    $path = Join-Path $desktop "$($item.Name).lnk"
    $shortcut = $shell.CreateShortcut($path)
    $shortcut.TargetPath = $powershell
    $shortcut.Arguments = "-NoProfile -ExecutionPolicy Bypass -File `"$(Join-Path $PSScriptRoot $item.Script)`" -Pause"
    $shortcut.WorkingDirectory = Split-Path -Parent $PSScriptRoot
    $shortcut.IconLocation = Join-Path $env:WINDIR "System32\$($item.Icon)"
    $shortcut.Save()
    Write-Host "Creado: $path"
}

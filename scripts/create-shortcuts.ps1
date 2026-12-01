<#
.SYNOPSIS
  Crea en el escritorio cuatro accesos directos: "Gwent MS" (levanta todo y abre el navegador), "Gwent MS (red
  local)" (lo mismo, abierto a otras PC de la red: start.ps1 -Lan), "Gwent MS - Cerrar" (cierra lo que se levantó) y
  "Gwent MS - Logs" (logs de todos los servicios en vivo). Se puede volver a correr: pisa los que ya existen.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\create-shortcuts.ps1
#>
$ErrorActionPreference = 'Stop'
$desktop = [Environment]::GetFolderPath('Desktop')
$shell = New-Object -ComObject WScript.Shell
$powershell = Join-Path $env:WINDIR 'System32\WindowsPowerShell\v1.0\powershell.exe'

foreach ($item in @(
        @{ Name = 'Gwent MS'; Script = 'start.ps1'; Icon = 'imageres.dll,1'; Args = '-Pause' },
        @{ Name = 'Gwent MS (red local)'; Script = 'start.ps1'; Icon = 'imageres.dll,1'; Args = '-Lan -Pause' },
        @{ Name = 'Gwent MS - Cerrar'; Script = 'stop.ps1'; Icon = 'imageres.dll,93'; Args = '-Pause' },
        @{ Name = 'Gwent MS - Logs'; Script = 'logs.ps1'; Icon = 'imageres.dll,96'; Args = '' })) {
    $path = Join-Path $desktop "$($item.Name).lnk"
    $shortcut = $shell.CreateShortcut($path)
    $shortcut.TargetPath = $powershell
    $shortcut.Arguments = "-NoProfile -ExecutionPolicy Bypass -File `"$(Join-Path $PSScriptRoot $item.Script)`" $($item.Args)".TrimEnd()
    $shortcut.WorkingDirectory = Split-Path -Parent $PSScriptRoot
    $shortcut.IconLocation = Join-Path $env:WINDIR "System32\$($item.Icon)"
    $shortcut.Save()
    Write-Host "Creado: $path"
}

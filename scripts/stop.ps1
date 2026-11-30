<#
.SYNOPSIS
  Cierra lo que abrió scripts\start.ps1: el frontend y los seis microservicios.

.DESCRIPTION
  Solo cierra los procesos que registró start.ps1 (verifica cada uno: nunca cierra otro programa). Lo que se levantó
  a mano, por ejemplo desde el IDE, queda abierto y se avisa. MySQL queda corriendo salvo que se pida -MySql.

.PARAMETER MySql
  También detiene el servicio MySQL80 (pide permiso de administrador).

.PARAMETER Pause
  Al terminar, espera unos segundos antes de cerrar la ventana (lo usan los accesos directos).
#>
param(
    [switch]$MySql,
    [switch]$Pause
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

Write-Host 'Gwent MS: cerrando...' -ForegroundColor Cyan
$state = Read-RunState

$procesos = @(@{ Name = 'frontend'; Expected = 'vite.js'; Port = 5173 }) +
    ($Services | ForEach-Object { @{ Name = $_.Name; Expected = $_.Jar; Port = $_.Port } })
foreach ($item in $procesos) {
    $process = Get-OwnProcess $state[$item.Name] $item.Expected
    if ($process) {
        Stop-Process -Id $process.ProcessId -Force
        Write-Host "  $($item.Name): cerrado"
    } elseif (Test-Port $item.Port) {
        Write-Host "  $($item.Name): sigue abierto en el puerto $($item.Port), pero no lo abrió start.ps1. Cerralo donde lo levantaste." -ForegroundColor Yellow
    } else {
        Write-Host "  $($item.Name): no estaba abierto"
    }
}
Remove-Item $RunStateFile -ErrorAction SilentlyContinue

if ($MySql) {
    $service = Get-Service -Name $MySqlService -ErrorAction SilentlyContinue
    if ($service -and $service.Status -eq 'Running') {
        Write-Host '  MySQL: deteniéndolo (Windows va a pedir permiso de administrador)...'
        Start-Process -FilePath 'powershell.exe' -Verb RunAs -Wait -WindowStyle Hidden `
            -ArgumentList '-NoProfile', '-Command', "Stop-Service $MySqlService"
        $service.Refresh()
        Write-Host "  MySQL: $($service.Status)"
    }
} else {
    Write-Host '  MySQL: sigue corriendo (para detenerlo: stop.ps1 -MySql)'
}

if ($Pause) { Start-Sleep -Seconds 4 }

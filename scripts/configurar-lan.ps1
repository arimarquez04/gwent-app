<#
.SYNOPSIS
  Prepara esta PC para que se pueda jugar desde otra computadora de la red local (se corre una sola vez).

.DESCRIPTION
  Pide permiso de administrador y hace tres cosas (detalle en docs\plan-acceso-lan.md):
  1. Firewall: crea la regla "Gwent MS - Frontend en la red local" (TCP 5173, solo redes Privadas, solo equipos de
     la misma red) y desactiva las reglas que dejan entrar cualquier conexión a java.exe y node.exe en redes
     Públicas (las creó Windows al aceptar su aviso; quedan anotadas para -Deshacer).
  2. MySQL: agrega bind-address=127.0.0.1 a su my.ini (con copia my.ini.gwent-backup) y lo reinicia, para que solo
     acepte conexiones de esta PC.
  3. Red: pregunta, por cada red marcada como Pública, si es la de casa y se pasa a Privada. La regla del 5173 solo
     vale en redes Privadas.
  Después, para jugar en red: scripts\start.ps1 -Lan.

.PARAMETER Deshacer
  Borra la regla del 5173, vuelve a activar las reglas de java.exe y node.exe que se desactivaron y quita
  bind-address de my.ini. El tipo de red no se toca (se cambia en Configuración > Red e Internet).

.PARAMETER NoCambiarRed
  No pregunta por el tipo de red.

.PARAMETER Pause
  Al terminar, espera Enter antes de cerrar la ventana (se usa al abrirse como administrador en otra ventana).

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\configurar-lan.ps1
  powershell -ExecutionPolicy Bypass -File .\scripts\configurar-lan.ps1 -Deshacer
#>
param(
    [switch]$Deshacer,
    [switch]$NoCambiarRed,
    [switch]$Pause
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

$DisabledRulesFile = Join-Path $RunDir 'lan-reglas-desactivadas.json'
$MyIniMark = '# Gwent MS: MySQL solo acepta conexiones de esta PC (scripts\configurar-lan.ps1)'
$MyIniLines = @('bind-address=127.0.0.1', 'mysqlx-bind-address=127.0.0.1')

function Exit-Script([int]$code) {
    if ($Pause) { Read-Host "`nPresioná Enter para cerrar" | Out-Null }
    exit $code
}

# --- Permiso de administrador: si no lo hay, se vuelve a abrir este script elevado en otra ventana ---
$esAdmin = ([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
    [Security.Principal.WindowsBuiltInRole]::Administrator)
if (-not $esAdmin) {
    Write-Host 'Hace falta permiso de administrador: Windows lo va a pedir y el resto sigue en otra ventana.'
    $argumentos = @('-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "`"$PSCommandPath`"", '-Pause')
    if ($Deshacer) { $argumentos += '-Deshacer' }
    if ($NoCambiarRed) { $argumentos += '-NoCambiarRed' }
    try {
        $proceso = Start-Process -FilePath 'powershell.exe' -Verb RunAs -ArgumentList $argumentos -Wait -PassThru
    } catch {
        Write-Host 'Cancelado: no se dio el permiso de administrador. No se cambió nada.' -ForegroundColor Yellow
        exit 1
    }
    if ($proceso.ExitCode -eq 0) { Write-Host 'Listo (el detalle quedó en la otra ventana).' -ForegroundColor Green }
    else { Write-Host "La otra ventana terminó con error ($($proceso.ExitCode))." -ForegroundColor Red }
    exit $proceso.ExitCode
}

<# Ruta del my.ini que usa el servicio de MySQL (sale de --defaults-file en su línea de comandos). #>
function Get-MyIniPath {
    $svc = Get-CimInstance Win32_Service -Filter "Name='$MySqlService'" -ErrorAction SilentlyContinue
    if (-not $svc) { return $null }
    # Entre comillas (la ruta estándar tiene espacios: "MySQL Server 8.0") o sin comillas hasta el primer espacio.
    if ($svc.PathName -match '--defaults-file="([^"]+)"') { return $Matches[1] }
    if ($svc.PathName -match '--defaults-file=(\S+)') { return $Matches[1] }
    return $null
}

<# Lee y escribe my.ini respetando su codificación (el instalador de MySQL lo guarda en ANSI). #>
function Read-IniFile([string]$path) {
    $reader = New-Object System.IO.StreamReader($path, [Text.Encoding]::Default, $true)
    try { $text = $reader.ReadToEnd(); return @{ Text = $text; Encoding = $reader.CurrentEncoding } }
    finally { $reader.Close() }
}
function Write-IniFile([string]$path, [string]$text, $encoding) {
    [IO.File]::WriteAllText($path, $text, $encoding)
}

function Restart-MySql {
    Write-Host '  MySQL: reiniciando (los servicios de Gwent que estén abiertos se reconectan solos)...'
    Restart-Service -Name $MySqlService -Force
    $deadline = (Get-Date).AddSeconds(30)
    while (-not (Test-Port 3306) -and (Get-Date) -lt $deadline) { Start-Sleep -Milliseconds 500 }
    if (-not (Test-Port 3306)) { throw "MySQL no volvió a arrancar. Revisá my.ini; la copia original está en my.ini.gwent-backup." }
    $escucha = (Get-NetTCPConnection -LocalPort 3306 -State Listen -ErrorAction SilentlyContinue | ForEach-Object { $_.LocalAddress } | Sort-Object -Unique) -join ', '
    Write-Host "  MySQL: escuchando en $escucha"
}

<# Reglas de entrada activas que dejan pasar todo a java.exe o node.exe en redes Públicas. #>
function Get-ReglasAmplias {
    Get-NetFirewallApplicationFilter -All | Where-Object { $_.Program -match '\\(java|node)\.exe$' } |
        Get-NetFirewallRule | Where-Object {
            $_.Direction -eq 'Inbound' -and $_.Action -eq 'Allow' -and $_.Enabled -eq 'True' -and
            ($_.Profile -eq 'Any' -or $_.Profile.ToString() -match 'Public') -and
            (($_ | Get-NetFirewallPortFilter).LocalPort -eq 'Any')
        }
}

try {
    if (-not $Deshacer) {
        Write-Host 'Gwent MS: preparando el acceso desde la red local...' -ForegroundColor Cyan
        Initialize-AppFolders

        # --- 1. Firewall ---
        Remove-NetFirewallRule -Name $LanFirewallRule -ErrorAction SilentlyContinue
        New-NetFirewallRule -Name $LanFirewallRule -DisplayName 'Gwent MS - Frontend en la red local (5173)' `
            -Group 'Gwent MS' -Description 'Creada por scripts\configurar-lan.ps1. Se borra con configurar-lan.ps1 -Deshacer.' `
            -Direction Inbound -Protocol TCP -LocalPort 5173 -Action Allow -Profile Private -RemoteAddress LocalSubnet | Out-Null
        Write-Host '  Firewall: se abrió el puerto 5173 solo para redes Privadas y equipos de la misma red'

        $amplias = @(Get-ReglasAmplias)
        if ($amplias.Count -gt 0) {
            $anteriores = @()
            if (Test-Path $DisabledRulesFile) { $anteriores = @(Get-Content $DisabledRulesFile -Raw | ConvertFrom-Json) }
            $nombres = @($anteriores + ($amplias | ForEach-Object { $_.Name }) | Sort-Object -Unique)
            $amplias | Disable-NetFirewallRule
            ConvertTo-Json @($nombres) | Set-Content -Path $DisabledRulesFile -Encoding UTF8
            foreach ($regla in $amplias) {
                $programa = ($regla | Get-NetFirewallApplicationFilter).Program
                Write-Host "  Firewall: desactivada la regla que dejaba entrar todo a $programa ($(($regla | Get-NetFirewallPortFilter).Protocol), $($regla.Profile))"
            }
        } else {
            Write-Host '  Firewall: no hay reglas que dejen entrar todo a java.exe o node.exe'
        }

        # --- 2. MySQL ---
        $myIni = Get-MyIniPath
        if (-not $myIni -or -not (Test-Path $myIni)) {
            Write-Host "  MySQL: no se encontró el my.ini del servicio $MySqlService; queda como estaba." -ForegroundColor Yellow
        } else {
            $ini = Read-IniFile $myIni
            if ($ini.Text.Contains($MyIniMark)) {
                Write-Host "  MySQL: ya estaba configurado para aceptar solo conexiones locales"
            } elseif ($ini.Text -match '(?m)^\s*(mysqlx[-_])?bind[-_]address\s*=') {
                Write-Host "  MySQL: my.ini ya tiene un bind-address propio; no se toca. Revisalo: $myIni" -ForegroundColor Yellow
            } elseif ($ini.Text -notmatch '(?m)^\[mysqld\]\s*$') {
                Write-Host "  MySQL: my.ini no tiene la sección [mysqld]; no se toca. Revisalo: $myIni" -ForegroundColor Yellow
            } else {
                $backup = "$myIni.gwent-backup"
                if (-not (Test-Path $backup)) { Copy-Item $myIni $backup }
                $nl = if ($ini.Text.Contains("`r`n")) { "`r`n" } else { "`n" }
                $bloque = ($MyIniMark, $MyIniLines[0], $MyIniLines[1]) -join $nl
                # Las líneas nuevas van justo debajo de [mysqld] (solo la primera vez que aparece).
                $seccion = [regex]'(?m)^\[mysqld\][ \t]*(?=\r?$)'
                $texto = $seccion.Replace($ini.Text, { param($m) $m.Value + $nl + $bloque }, 1)
                Write-IniFile $myIni $texto $ini.Encoding
                Write-Host "  MySQL: my.ini acepta solo conexiones locales (copia del original: $backup)"
                Restart-MySql
            }
        }

        # --- 3. Tipo de red ---
        $publicas = @(Get-NetConnectionProfile | Where-Object { $_.NetworkCategory -eq 'Public' })
        if ($NoCambiarRed) {
            if ($publicas) { Write-Host "  Red: sin cambios. Ojo: '$($publicas[0].Name)' es Pública y ahí el 5173 queda cerrado." -ForegroundColor Yellow }
        } else {
            foreach ($red in $publicas) {
                $respuesta = Read-Host "  Red: '$($red.Name)' ($($red.InterfaceAlias)) está marcada como Pública. ¿Es la red de tu casa y la marco como Privada? (s/n)"
                if ($respuesta -match '^(s|si|sí|y)$') {
                    Set-NetConnectionProfile -InterfaceIndex $red.InterfaceIndex -NetworkCategory Private
                    Write-Host "  Red: '$($red.Name)' ahora es Privada"
                } else {
                    Write-Host "  Red: '$($red.Name)' sigue Pública; ahí el 5173 queda cerrado." -ForegroundColor Yellow
                }
            }
            if (-not $publicas) { Write-Host '  Red: ninguna red conectada está marcada como Pública' }
        }

        Write-Host "`nListo. Para jugar desde otra PC: scripts\start.ps1 -Lan (muestra la dirección). Para revertir: configurar-lan.ps1 -Deshacer" -ForegroundColor Green
    } else {
        Write-Host 'Gwent MS: deshaciendo la configuración de red local...' -ForegroundColor Cyan

        if (Get-NetFirewallRule -Name $LanFirewallRule -ErrorAction SilentlyContinue) {
            Remove-NetFirewallRule -Name $LanFirewallRule
            Write-Host '  Firewall: se borró la regla del puerto 5173'
        }
        if (Test-Path $DisabledRulesFile) {
            foreach ($nombre in @(Get-Content $DisabledRulesFile -Raw | ConvertFrom-Json)) {
                $regla = Get-NetFirewallRule -Name $nombre -ErrorAction SilentlyContinue
                if ($regla) {
                    $regla | Enable-NetFirewallRule
                    Write-Host "  Firewall: reactivada la regla de $(($regla | Get-NetFirewallApplicationFilter).Program) ($(($regla | Get-NetFirewallPortFilter).Protocol))"
                }
            }
            Remove-Item $DisabledRulesFile
        }

        $myIni = Get-MyIniPath
        if ($myIni -and (Test-Path $myIni)) {
            $ini = Read-IniFile $myIni
            if ($ini.Text.Contains($MyIniMark)) {
                $lineas = $ini.Text -split '\r?\n'
                $nl = if ($ini.Text.Contains("`r`n")) { "`r`n" } else { "`n" }
                $quedan = New-Object System.Collections.Generic.List[string]
                for ($i = 0; $i -lt $lineas.Count; $i++) {
                    if ($lineas[$i] -eq $MyIniMark) {
                        while ($i + 1 -lt $lineas.Count -and $MyIniLines -contains $lineas[$i + 1].Trim()) { $i++ }
                        continue
                    }
                    $quedan.Add($lineas[$i])
                }
                Write-IniFile $myIni ($quedan -join $nl) $ini.Encoding
                Write-Host '  MySQL: se quitó bind-address de my.ini'
                Restart-MySql
            }
        }
        Write-Host "`nListo. El tipo de red (Pública/Privada) no se cambió: se ajusta en Configuración > Red e Internet." -ForegroundColor Green
    }
    Exit-Script 0
} catch {
    Write-Host "`nError: $($_.Exception.Message)" -ForegroundColor Red
    Exit-Script 1
}

<#
.SYNOPSIS
  Muestra en vivo los logs de todos los servicios (y del MCP) en una sola vista, como "tail -f".

.DESCRIPTION
  Sigue los archivos de %LOCALAPPDATA%\GwentMS\logs (los que escriben los servicios que levanta start.ps1) y muestra
  cada línea nueva apenas se escribe, con el nombre del servicio y un color por servicio. WARN en amarillo, ERROR en rojo.
  Formato compacto:  hora  servicio  nivel  correlationId  usuario  clase: mensaje
  Si un servicio se reinicia (start.ps1 borra su log al arrancar), lo detecta y sigue desde el principio del archivo
  nuevo. Se corta con Ctrl+C.

.PARAMETER Servicio
  Solo estos servicios (nombre corto o completo): -Servicio ingame,bff

.PARAMETER Nivel
  Nivel mínimo: INFO (por defecto), WARN o ERROR.

.PARAMETER Buscar
  Solo las líneas que contengan este texto (expresión regular). Sirve para seguir un pedido por todos los servicios:
  -Buscar 8315da087c11   (su correlationId)   o   -Buscar "P-7\]"   (una partida)

.PARAMETER Historial
  Cuántas líneas anteriores mostrar de cada archivo al empezar (por defecto 10; 0 = solo lo nuevo).

.PARAMETER Completo
  Muestra las líneas tal cual están en el archivo, sin compactar.

.PARAMETER Segundos
  Termina solo después de N segundos (0 = hasta Ctrl+C). Útil para pruebas.

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\logs.ps1
  powershell -ExecutionPolicy Bypass -File .\scripts\logs.ps1 -Nivel WARN
  powershell -ExecutionPolicy Bypass -File .\scripts\logs.ps1 -Servicio ingame,jugador -Buscar "P-12\]"
#>
param(
    [string[]]$Servicio = @(),
    [ValidateSet('TRACE', 'DEBUG', 'INFO', 'WARN', 'ERROR')]
    [string]$Nivel = 'INFO',
    [string]$Buscar = '',
    [int]$Historial = 10,
    [switch]$Completo,
    [int]$Segundos = 0
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

$Orden = @{ TRACE = 0; DEBUG = 1; INFO = 2; WARN = 3; ERROR = 4 }
$NivelMinimo = $Orden[$Nivel]
$Colores = @('Cyan', 'Green', 'Magenta', 'Blue', 'DarkYellow', 'DarkCyan', 'DarkGreen', 'DarkMagenta')

# 2026-11-30T17:33:27.098-03:00  INFO [8315da087c11] [PruebaB#0530] 15428 --- [jugador-service] [http-nio-8082-exec-4] c.a.g.j.JugadorService : mensaje
$Patron = '^\d{4}-\d\d-\d\dT(?<hora>\d\d:\d\d:\d\d\.\d{3})\S*\s+(?<nivel>TRACE|DEBUG|INFO|WARN|ERROR)\s+(?:\[(?<corr>[^\]]*)\]\s+\[(?<user>[^\]]*)\]\s+)?\d+\s+---\s+\[[^\]]*\]\s+\[[^\]]*\]\s+(?<logger>\S+)\s*:\s?(?<msg>.*)$'

function Get-NombreCorto([string]$archivo) {
    return ([IO.Path]::GetFileNameWithoutExtension($archivo)) -replace '-service$', ''
}

function Test-ServicioElegido([string]$nombre) {
    if ($Servicio.Count -eq 0) { return $true }
    foreach ($s in $Servicio) {
        if ($nombre -eq ($s -replace '-service$', '')) { return $true }
    }
    return $false
}

<# Muestra una línea del log. $estado guarda el nivel de la última línea con formato, para las de continuación (stack traces). #>
function Write-Linea($seguido, [string]$linea) {
    $m = [regex]::Match($linea, $Patron)
    if ($m.Success) {
        $seguido.Nivel = $m.Groups['nivel'].Value
    }
    if ($Orden[$seguido.Nivel] -lt $NivelMinimo) { return }
    if ($Buscar -and $linea -notmatch $Buscar) { return }

    $colorNivel = switch ($seguido.Nivel) { 'ERROR' { 'Red' } 'WARN' { 'Yellow' } default { 'Gray' } }
    Write-Host ('{0,-10}' -f $seguido.Nombre) -ForegroundColor $seguido.Color -NoNewline
    if ($Completo -or -not $m.Success) {
        # Línea sin formato (stack trace, arranque de Spring) o modo completo: tal cual, con el color del nivel
        Write-Host " $linea" -ForegroundColor $colorNivel
        return
    }
    $logger = ($m.Groups['logger'].Value -split '\.')[-1]
    $corr = $m.Groups['corr'].Value
    $user = $m.Groups['user'].Value
    Write-Host (' {0} ' -f $m.Groups['hora'].Value) -ForegroundColor DarkGray -NoNewline
    Write-Host ('{0,-5} ' -f $seguido.Nivel) -ForegroundColor $colorNivel -NoNewline
    Write-Host ('{0,-12} {1,-16} ' -f $corr, $user) -ForegroundColor DarkGray -NoNewline
    $colorMsg = if ($seguido.Nivel -eq 'ERROR' -or $seguido.Nivel -eq 'WARN') { $colorNivel } else { 'White' }
    Write-Host ('{0}: {1}' -f $logger, $m.Groups['msg'].Value) -ForegroundColor $colorMsg
}

<#
  Tamaño real del archivo. No sirve el de Get-ChildItem: mientras el servicio lo tiene abierto escribiendo, Windows
  puede informar un tamaño viejo en el listado del directorio.
#>
function Get-Largo([string]$ruta) {
    $fs = [IO.File]::Open($ruta, 'Open', 'Read', 'ReadWrite, Delete')
    try { return $fs.Length } finally { $fs.Dispose() }
}

$script:secuencia = 0L

<#
  Lee lo que se agregó al archivo desde la última vez y lo devuelve como entradas {Clave, Seq, Seguido, Linea}.
  Clave = la fecha y hora del log, para ordenar las líneas de todos los servicios. Una línea sin fecha (stack trace)
  hereda la clave de la anterior del mismo archivo, así queda pegada a ella. Tolera que el servicio lo esté
  escribiendo (FileShare.ReadWrite).
#>
function Read-Nuevo($seguido) {
    if (-not (Test-Path $seguido.Ruta)) { return }
    $fs = [IO.File]::Open($seguido.Ruta, 'Open', 'Read', 'ReadWrite, Delete')
    try {
        if ($fs.Length -lt $seguido.Posicion) {
            # El archivo es más corto que antes: el servicio se reinició (start.ps1 borra el log) o rotó
            Write-Host ('{0,-10} --- archivo nuevo, se sigue desde el principio ---' -f $seguido.Nombre) -ForegroundColor DarkGray
            $seguido.Posicion = 0
            $seguido.Resto = ''
        }
        if ($fs.Length -eq $seguido.Posicion) { return }
        $fs.Seek($seguido.Posicion, 'Begin') | Out-Null
        $buffer = New-Object byte[] ($fs.Length - $seguido.Posicion)
        $leidos = $fs.Read($buffer, 0, $buffer.Length)
        $seguido.Posicion += $leidos
        $texto = $seguido.Resto + [Text.Encoding]::UTF8.GetString($buffer, 0, $leidos)
        $lineas = $texto -split "`r?`n"
        # La última parte puede ser una línea a medio escribir: se guarda para la próxima lectura
        $seguido.Resto = $lineas[-1]
        foreach ($linea in $lineas[0..($lineas.Count - 2)]) {
            if (-not $linea) { continue }
            if ($linea -match '^(\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3})') { $seguido.UltimaClave = $Matches[1] }
            [pscustomobject]@{ Clave = $seguido.UltimaClave; Seq = ++$script:secuencia; Seguido = $seguido; Linea = $linea }
        }
    } finally {
        $fs.Dispose()
    }
}

if (-not (Test-Path $LogDir)) {
    Write-Host "Todavía no hay logs en $LogDir (¿se levantó algo con start.ps1?). Espero a que aparezcan..." -ForegroundColor Yellow
    New-Item -ItemType Directory -Force -Path $LogDir | Out-Null
}

$seguidos = @{}
$colorSiguiente = 0
function Add-Archivos {
    foreach ($archivo in Get-ChildItem $LogDir -Filter '*.log' -File | Sort-Object Name) {
        $nombre = Get-NombreCorto $archivo.Name
        if ($seguidos.ContainsKey($archivo.FullName) -or -not (Test-ServicioElegido $nombre)) { continue }
        $seguido = [pscustomobject]@{
            Ruta = $archivo.FullName; Nombre = $nombre; Posicion = 0L; Resto = ''; Nivel = 'INFO'; UltimaClave = ''
            Color = $Colores[$script:colorSiguiente % $Colores.Count]
        }
        $script:colorSiguiente++
        # Arranca al final del archivo, mostrando solo las últimas $Historial líneas
        $largo = Get-Largo $archivo.FullName
        if ($Historial -gt 0) {
            Get-Content $archivo.FullName -Tail $Historial -Encoding UTF8 | ForEach-Object { Write-Linea $seguido $_ }
        }
        $seguido.Posicion = $largo
        $seguidos[$archivo.FullName] = $seguido
    }
}

$filtros = @("nivel >= $Nivel")
if ($Servicio.Count) { $filtros += "servicios: $($Servicio -join ', ')" }
if ($Buscar) { $filtros += "texto: $Buscar" }
Write-Host "Logs en vivo de $LogDir ($($filtros -join '; ')). Ctrl+C para salir." -ForegroundColor Cyan
Write-Host ('{0,-10} {1,-12} {2,-5} {3,-12} {4,-16} {5}' -f 'servicio', 'hora', 'nivel', 'correlation', 'usuario', 'clase: mensaje') -ForegroundColor DarkGray

Add-Archivos
$fin = if ($Segundos -gt 0) { (Get-Date).AddSeconds($Segundos) } else { [datetime]::MaxValue }
$vueltas = 0
while ((Get-Date) -lt $fin) {
    # Las líneas nuevas de todos los servicios se ordenan por hora antes de mostrarlas: un pedido que pasa por
    # varios servicios se lee en el orden en que ocurrió (dentro de cada vuelta de medio segundo).
    $nuevas = foreach ($seguido in @($seguidos.Values)) {
        try { Read-Nuevo $seguido } catch { }  # archivo bloqueado un instante o borrado: se reintenta en la próxima vuelta
    }
    $nuevas | Sort-Object Clave, Seq | ForEach-Object { Write-Linea $_.Seguido $_.Linea }
    # Cada ~5 s busca logs nuevos (un servicio que arrancó después)
    if ((++$vueltas % 10) -eq 0) { Add-Archivos }
    Start-Sleep -Milliseconds 500
}

<#
.SYNOPSIS
  Levanta Gwent MS completo: MySQL, los seis microservicios y el frontend, y abre el navegador.

.DESCRIPTION
  1. MySQL: inicia el servicio MySQL80 si está detenido (pide permiso de administrador).
     Si la base "gwent" no existe o está vacía, la crea con ingame-service\src\main\resources\seed-data.sql.
  2. Backend: compila cada servicio que cambió desde la última vez (o que nunca se compiló) y lo arranca en segundo
     plano. Los jars se copian a %LOCALAPPDATA%\GwentMS (así se puede volver a compilar con todo corriendo) y los
     logs quedan en %LOCALAPPDATA%\GwentMS\logs.
  3. Frontend: instala las dependencias la primera vez y levanta Vite en http://localhost:5173.
  Lo que ya esté corriendo (por ejemplo, un servicio levantado desde el IDE) se reutiliza.
  Todo lo que levanta este script se cierra con scripts\stop.ps1.

.PARAMETER Rebuild
  Recompila todos los servicios aunque no hayan cambiado.

.PARAMETER ReiniciarBase
  BORRA la base "gwent" (usuarios, mazos, partidas) y la vuelve a crear con seed-data.sql. Pide confirmación.
  Sirve para cargar un catálogo de cartas nuevo. Los servicios tienen que estar cerrados.

.PARAMETER Confirmado
  Con -ReiniciarBase, no pide escribir BORRAR (para correrlo sin consola interactiva).

.PARAMETER NoBrowser
  No abre el navegador.

.PARAMETER Logs
  Al terminar, abre otra ventana con los logs de todos los servicios en vivo (scripts\logs.ps1).

.PARAMETER Pause
  Al terminar con un error, espera Enter antes de cerrar la ventana (lo usan los accesos directos).

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1
  powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1 -Rebuild
  powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1 -ReiniciarBase
#>
param(
    [switch]$Rebuild,
    [switch]$ReiniciarBase,
    [switch]$Confirmado,
    [switch]$NoBrowser,
    [switch]$Logs,
    [switch]$Pause
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

function Stop-WithError([string]$message) {
    Write-Host "`n$message" -ForegroundColor Red
    if ($Pause) { Read-Host 'Presioná Enter para cerrar' | Out-Null }
    exit 1
}

<#
  Fecha del archivo más nuevo del que depende el jar del servicio: su código (src y pom.xml) y los jars de
  gwent-commons instalados en Maven local (un "mvn install" de commons también obliga a recompilar).
  Si es posterior al jar, hay que recompilar.
#>
function Get-SourceTimestamp([string]$folder) {
    $commons = Join-Path $env:USERPROFILE '.m2\repository\com\arimar\gwent'
    $files = @(Get-Item (Join-Path $folder 'pom.xml')) + @(Get-ChildItem (Join-Path $folder 'src') -Recurse -File) +
        @(Get-ChildItem $commons -Recurse -Filter '*.jar' -ErrorAction SilentlyContinue)
    return ($files | Measure-Object -Property LastWriteTime -Maximum).Maximum
}

try {
    Write-Host 'Gwent MS: abriendo...' -ForegroundColor Cyan
    Initialize-AppFolders
    $state = Read-RunState

    # --- 1. MySQL y base de datos ---
    if (-not (Start-MySqlIfNeeded)) {
        Stop-WithError "MySQL no está corriendo. Iniciá el servicio $MySqlService como administrador: Start-Service $MySqlService"
    }
    Write-Host '  MySQL: corriendo'

    $mysql = Get-MySqlExe
    $seed = Join-Path $RepoRoot 'ingame-service\src\main\resources\seed-data.sql'
    if (-not $mysql) {
        Write-Host '  Base: no se encontró mysql.exe; no se puede revisar si la base tiene datos.' -ForegroundColor Yellow
    } else {
        $output = Invoke-MySql $mysql "SELECT (SELECT COUNT(*) FROM information_schema.schemata WHERE schema_name = 'gwent'), (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'gwent' AND table_name = 'gw_carta_catalogo'), (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'gwent' AND table_name = 'gw_user')"
        if ($LASTEXITCODE -ne 0) { Stop-WithError "No se pudo consultar MySQL con el usuario $DbUser`: $output" }
        $parts = ($output.Trim() -split "\s+")
        $hayBase = $parts[0] -eq '1'
        $cartas = 0; $usuarios = 0
        if ($hayBase -and $parts[1] -eq '1') { $cartas = [int](Invoke-MySql $mysql 'SELECT COUNT(*) FROM gwent.gw_carta_catalogo').Trim() }
        if ($hayBase -and $parts[2] -eq '1') { $usuarios = [int](Invoke-MySql $mysql 'SELECT COUNT(*) FROM gwent.gw_user').Trim() }

        $cargar = $false
        if ($ReiniciarBase) {
            $enUso = $Services | Where-Object { Test-Port $_.Port }
            if ($enUso) { Stop-WithError "Para reiniciar la base cerrá antes los servicios (scripts\stop.ps1). Siguen abiertos: $(($enUso | ForEach-Object { $_.Name }) -join ', ')." }
            Write-Host "  ATENCIÓN: se borra la base 'gwent' ($usuarios usuarios, $cartas cartas) y se vuelve a crear desde seed-data.sql." -ForegroundColor Yellow
            if (-not $Confirmado -and (Read-Host '  Escribí BORRAR para confirmar') -ne 'BORRAR') { Stop-WithError 'Cancelado: la base quedó como estaba.' }
            $cargar = $true
        } elseif ($cartas -eq 0 -and $usuarios -eq 0) {
            Write-Host '  Base: vacía; se crea con el catálogo de seed-data.sql.'
            $cargar = $true
        } elseif ($cartas -eq 0) {
            Write-Host "  Base: hay $usuarios usuarios pero ninguna carta. Para cargar el catálogo: start.ps1 -ReiniciarBase (borra todo)." -ForegroundColor Yellow
        }
        if ($cargar) {
            $output = Invoke-MySql $mysql -sqlFile $seed
            if ($LASTEXITCODE -ne 0) { Stop-WithError "No se pudo cargar seed-data.sql: $output" }
            $cartas = [int](Invoke-MySql $mysql 'SELECT COUNT(*) FROM gwent.gw_carta_catalogo').Trim()
        }
        Write-Host "  Base: $cartas cartas en el catálogo, $usuarios usuarios"
    }

    # --- 2. Backend ---
    $java = if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin\java.exe'))) { Join-Path $env:JAVA_HOME 'bin\java.exe' } else { 'java' }
    $iniciados = @()
    foreach ($svc in $Services) {
        $folder = Join-Path $RepoRoot $svc.Folder
        $jar = Join-Path $RunDir $svc.Jar
        $desactualizado = $Rebuild -or -not (Test-Path $jar) -or ((Get-SourceTimestamp $folder) -gt (Get-Item $jar).LastWriteTime)

        if (Test-Port $svc.Port) {
            $aviso = if ($desactualizado) { ' (tiene cambios sin compilar: cerrá con stop.ps1 y volvé a abrir)' } else { '' }
            Write-Host "  $($svc.Name): ya estaba corriendo en el puerto $($svc.Port)$aviso"
            continue
        }
        if ($desactualizado) {
            Write-Host "  $($svc.Name): compilando..."
            $output = Invoke-Native $folder { & mvn -q package -DskipTests }
            if ($LASTEXITCODE -ne 0) { Write-Host $output; Stop-WithError "No se pudo compilar $($svc.Name)." }
            $built = Get-ChildItem (Join-Path $folder 'target\*.jar') | Where-Object { $_.Name -notlike '*.original' } |
                Sort-Object LastWriteTime -Descending | Select-Object -First 1
            Copy-Item $built.FullName $jar -Force
        }
        $log = Join-Path $LogDir "$($svc.Name).log"
        Remove-Item $log -ErrorAction SilentlyContinue
        # Sin redirigir su salida (así no queda atado a esta ventana): el log lo escribe Spring Boot en un archivo.
        $process = Start-Process -FilePath $java -WindowStyle Hidden -PassThru -WorkingDirectory $folder `
            -ArgumentList '-jar', "`"$jar`"", "--logging.file.name=`"$log`""
        $state[$svc.Name] = $process.Id
        Write-RunState $state
        $iniciados += @{ Svc = $svc; Process = $process; Log = $log }
        Write-Host "  $($svc.Name): iniciando en el puerto $($svc.Port)..."
    }

    $deadline = (Get-Date).AddSeconds(180)
    foreach ($item in $iniciados) {
        while (-not (Test-Port $item.Svc.Port) -and (Get-Date) -lt $deadline -and -not $item.Process.HasExited) {
            Start-Sleep -Seconds 1
        }
        if (-not (Test-Port $item.Svc.Port)) {
            Get-Content $item.Log -Tail 20 -ErrorAction SilentlyContinue | Write-Host
            Stop-WithError "$($item.Svc.Name) no arrancó. Detalle en $($item.Log)"
        }
        Write-Host "  $($item.Svc.Name): listo"
    }

    # --- 3. Frontend ---
    if (Test-Url $AppUrl) {
        Write-Host '  Frontend: ya estaba corriendo'
    } else {
        $frontend = Join-Path $RepoRoot 'frontend'
        if (-not (Test-Path (Join-Path $frontend 'node_modules\vite'))) {
            Write-Host '  Frontend: instalando dependencias (solo la primera vez)...'
            $output = Invoke-Native $frontend { & npm install }
            if ($LASTEXITCODE -ne 0) { Write-Host $output; Stop-WithError 'No se pudieron instalar las dependencias del frontend.' }
        }
        # Servidor de desarrollo de Vite: toma los cambios del código al instante y reenvía /api al BFF (vite.config.ts).
        $vite = Start-Process -FilePath 'node' -WorkingDirectory $frontend -WindowStyle Hidden -PassThru `
            -ArgumentList 'node_modules\vite\bin\vite.js', '--port', '5173', '--strictPort'
        $state['frontend'] = $vite.Id
        Write-RunState $state
        $deadline = (Get-Date).AddSeconds(60)
        while (-not (Test-Url $AppUrl) -and (Get-Date) -lt $deadline -and -not $vite.HasExited) { Start-Sleep -Milliseconds 500 }
        if (-not (Test-Url $AppUrl)) {
            Stop-WithError 'El frontend no arrancó (¿el puerto 5173 está ocupado por otro programa?).'
        }
        Write-Host '  Frontend: listo'
    }

    if (-not $NoBrowser) { Start-Process $AppUrl }
    if ($Logs) {
        Start-Process -FilePath 'powershell.exe' -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "`"$(Join-Path $PSScriptRoot 'logs.ps1')`""
    }
    Write-Host "`nListo: $AppUrl. Logs en $LogDir (en vivo: scripts\logs.ps1). Para cerrar: scripts\stop.ps1" -ForegroundColor Green
    if ($Pause) { Start-Sleep -Seconds 3 }
} catch {
    Stop-WithError "Error inesperado: $($_.Exception.Message)"
}

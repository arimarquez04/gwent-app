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
  4. Servidor MCP: si su código cambió, lo compila y copia el jar a %LOCALAPPDATA%\GwentMS\mcp (lo que usa Claude
     Code). Para registrarlo en Claude Code: scripts\registrar-mcp.ps1.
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

.PARAMETER Lan
  Abre el frontend a la red local para jugar desde otra computadora y muestra la dirección. Antes hay que correr una
  vez scripts\configurar-lan.ps1 (firewall, MySQL y tipo de red). Los servicios internos escuchan siempre solo en
  127.0.0.1, con o sin -Lan. Detalle en docs\plan-acceso-lan.md.

.PARAMETER Pause
  Al terminar con un error, espera Enter antes de cerrar la ventana (lo usan los accesos directos).

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\start.ps1 -Lan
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
    [switch]$Lan,
    [switch]$Pause
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

function Stop-WithError([string]$message) {
    Write-Host "`n$message" -ForegroundColor Red
    if ($Pause) { Read-Host 'Presioná Enter para cerrar' | Out-Null }
    exit 1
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
        # server.address=127.0.0.1: los servicios solo atienden a esta PC; desde la red se entra únicamente por el
        # frontend (Vite reenvía /api al BFF). Ver docs\plan-acceso-lan.md.
        $process = Start-Process -FilePath $java -WindowStyle Hidden -PassThru -WorkingDirectory $folder `
            -ArgumentList '-jar', "`"$jar`"", "--logging.file.name=`"$log`"", '--server.address=127.0.0.1'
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
        $soloLocal = Test-SoloLocal 5173
        if ($Lan -and $soloLocal) {
            Write-Host '  Frontend: ya estaba corriendo, pero solo para esta PC. Para abrirlo a la red: stop.ps1 y start.ps1 -Lan' -ForegroundColor Yellow
        } elseif (-not $Lan -and $soloLocal -eq $false) {
            Write-Host '  Frontend: ya estaba corriendo y sigue abierto a la red local (se abrió con -Lan)' -ForegroundColor Yellow
        } else {
            Write-Host '  Frontend: ya estaba corriendo'
        }
    } else {
        $frontend = Join-Path $RepoRoot 'frontend'
        if (-not (Test-Path (Join-Path $frontend 'node_modules\vite'))) {
            Write-Host '  Frontend: instalando dependencias (solo la primera vez)...'
            $output = Invoke-Native $frontend { & npm install }
            if ($LASTEXITCODE -ne 0) { Write-Host $output; Stop-WithError 'No se pudieron instalar las dependencias del frontend.' }
        }
        # Servidor de desarrollo de Vite: toma los cambios del código al instante y reenvía /api al BFF (vite.config.ts).
        # Con -Lan, --host lo hace escuchar en todas las interfaces (si no, solo en localhost).
        $viteArgs = @('node_modules\vite\bin\vite.js', '--port', '5173', '--strictPort')
        if ($Lan) { $viteArgs += '--host' }
        $vite = Start-Process -FilePath 'node' -WorkingDirectory $frontend -WindowStyle Hidden -PassThru -ArgumentList $viteArgs
        $state['frontend'] = $vite.Id
        Write-RunState $state
        $deadline = (Get-Date).AddSeconds(60)
        while (-not (Test-Url $AppUrl) -and (Get-Date) -lt $deadline -and -not $vite.HasExited) { Start-Sleep -Milliseconds 500 }
        if (-not (Test-Url $AppUrl)) {
            Stop-WithError 'El frontend no arrancó (¿el puerto 5173 está ocupado por otro programa?).'
        }
        Write-Host "  Frontend: listo$(if ($Lan) { ' (abierto a la red local)' })"
    }

    # --- Red local: dirección para la otra PC y lo que falte configurar ---
    $lanUrls = @()
    if ($Lan) {
        $redes = @(Get-LanAddresses)
        $perfiles = @(Get-NetConnectionProfile -ErrorAction SilentlyContinue)
        $hayRegla = [bool](Get-NetFirewallRule -Name $LanFirewallRule -ErrorAction SilentlyContinue)
        if (-not $redes) { Write-Host '  Red local: esta PC no está conectada a ninguna red.' -ForegroundColor Yellow }
        foreach ($red in $redes) {
            $lanUrls += "http://$($red.Address):5173"
            $perfil = ($perfiles | Where-Object { $_.InterfaceIndex -eq $red.Index } | Select-Object -First 1).NetworkCategory
            $tipo = switch ("$perfil") { 'Public' { 'Pública' } 'Private' { 'Privada' } 'DomainAuthenticated' { 'de dominio' } default { "$perfil" } }
            Write-Host "  Red local ($($red.Interface), red $tipo): http://$($red.Address):5173"
            if ("$perfil" -eq 'Public') {
                Write-Host '    La red está marcada como Pública: el firewall no deja entrar. Corré scripts\configurar-lan.ps1.' -ForegroundColor Yellow
            }
            # Los servicios internos no tienen que responder por la IP de la red.
            $expuestos = @($Services | Where-Object {
                $c = New-Object System.Net.Sockets.TcpClient
                try { $c.BeginConnect($red.Address, $_.Port, $null, $null).AsyncWaitHandle.WaitOne(300) -and $c.Connected } catch { $false } finally { $c.Close() }
            })
            if ($expuestos) {
                Write-Host "    Atención: $(($expuestos | ForEach-Object { $_.Name }) -join ', ') atiende pedidos de la red (¿se abrió desde el IDE?). Conviene cerrarlo y abrirlo con start.ps1." -ForegroundColor Yellow
            }
        }
        if (-not $hayRegla) {
            Write-Host '    Falta la regla del firewall para el puerto 5173: corré una vez scripts\configurar-lan.ps1.' -ForegroundColor Yellow
        }
    }

    # --- 4. Servidor MCP (para Claude) ---
    # No es parte de la aplicación: si no compila, se avisa y la aplicación sigue igual.
    try {
        Write-Host "  MCP: $(Update-McpJar)"
    } catch {
        Write-Host "  MCP: $($_.Exception.Message)" -ForegroundColor Yellow
    }

    if (-not $NoBrowser) { Start-Process $AppUrl }
    if ($Logs) {
        Start-Process -FilePath 'powershell.exe' -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', "`"$(Join-Path $PSScriptRoot 'logs.ps1')`""
    }
    if ($lanUrls) { Write-Host "`nDesde otra PC de la red: $($lanUrls -join ' o ')" -ForegroundColor Green }
    Write-Host "`nListo: $AppUrl. Logs en $LogDir (en vivo: scripts\logs.ps1). Para cerrar: scripts\stop.ps1" -ForegroundColor Green
    if ($Pause) { Start-Sleep -Seconds 3 }
} catch {
    Stop-WithError "Error inesperado: $($_.Exception.Message)"
}

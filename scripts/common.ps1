# Valores y funciones comunes de start.ps1 y stop.ps1.
# Se cargan con:  . (Join-Path $PSScriptRoot 'common.ps1')

$RepoRoot = Split-Path -Parent $PSScriptRoot

$AppUrl = 'http://localhost:5173'
$MySqlService = 'MySQL80'
# Las mismas credenciales que spring.datasource en el application.yml de cada servicio: GWENT_DB_USER y
# GWENT_DB_PASSWORD si están definidas (variables de entorno de Windows), si no los valores de desarrollo.
$DbUser = if ($env:GWENT_DB_USER) { $env:GWENT_DB_USER } else { 'root' }
$DbPassword = if ($env:GWENT_DB_PASSWORD) { $env:GWENT_DB_PASSWORD } else { 'admin' }

# Servicios en el orden en que se compilan y se muestran. Jar = nombre con el que se copia a $RunDir.
$Services = @(
    @{ Name = 'auth-service';      Folder = 'auth-service';      Port = 8085; Jar = 'gwent-auth.jar' },
    @{ Name = 'jugador-service';   Folder = 'jugador-service';   Port = 8082; Jar = 'gwent-jugador.jar' },
    @{ Name = 'ingame-service';    Folder = 'ingame-service';    Port = 8083; Jar = 'gwent-ingame.jar' },
    @{ Name = 'ranking-service';   Folder = 'ranking-service';   Port = 8084; Jar = 'gwent-ranking.jar' },
    @{ Name = 'solicitud-service'; Folder = 'solicitud-service'; Port = 8086; Jar = 'gwent-solicitud.jar' },
    @{ Name = 'bff-service';       Folder = 'bff-service';       Port = 8080; Jar = 'gwent-bff.jar' }
)

# Copia de los jars que se ejecutan (así compilar de nuevo no choca con los que están corriendo), logs y registro de
# los procesos que levantó start.ps1, para que stop.ps1 cierre solo esos.
$RunDir = Join-Path $env:LOCALAPPDATA 'GwentMS'
$LogDir = Join-Path $RunDir 'logs'
$RunStateFile = Join-Path $RunDir 'running.json'

# Acceso desde la red local (docs\plan-acceso-lan.md): regla del firewall que crea configurar-lan.ps1.
$LanFirewallRule = 'GwentMS-Frontend-LAN'

# Servidor MCP: Claude Code usa esta copia del jar (si usara la de target\, Windows la bloquearía y no se podría recompilar)
$McpFolder = Join-Path $RepoRoot 'mcp-server'
$McpJar = Join-Path $RunDir 'mcp\gwent-mcp.jar'

<#
  Fecha del archivo más nuevo del que depende un jar: su código (src y pom.xml) y, salvo -SinCommons, los jars de
  gwent-commons instalados en Maven local (un "mvn install" de commons también obliga a recompilar los servicios).
  Si es posterior al jar, hay que recompilar.
#>
function Get-SourceTimestamp([string]$folder, [switch]$SinCommons) {
    $files = @(Get-Item (Join-Path $folder 'pom.xml')) + @(Get-ChildItem (Join-Path $folder 'src') -Recurse -File)
    if (-not $SinCommons) {
        $commons = Join-Path $env:USERPROFILE '.m2\repository\com\arimar\gwent'
        $files += @(Get-ChildItem $commons -Recurse -Filter '*.jar' -ErrorAction SilentlyContinue)
    }
    return ($files | Measure-Object -Property LastWriteTime -Maximum).Maximum
}

<#
  Compila el servidor MCP si su código cambió desde la última copia (o con -Forzar) y copia el jar a $McpJar.
  Devuelve un texto con lo que pasó. Si Claude Code lo está usando, Windows bloquea el jar: no se puede reemplazar y
  se avisa (el compilado queda en mcp-server\target). Lanza una excepción si no compila.
#>
function Update-McpJar([switch]$Forzar) {
    if (-not (Test-Path $McpFolder)) { return 'no hay carpeta mcp-server' }
    $desactualizado = $Forzar -or -not (Test-Path $McpJar) -or
        ((Get-SourceTimestamp $McpFolder -SinCommons) -gt (Get-Item $McpJar).LastWriteTime)
    if (-not $desactualizado) { return 'al día' }

    $output = Invoke-Native $McpFolder { & mvn -q package -DskipTests }
    if ($LASTEXITCODE -ne 0) { throw "No se pudo compilar mcp-server:`n$output" }
    New-Item -ItemType Directory -Force -Path (Split-Path $McpJar) | Out-Null
    try {
        Copy-Item (Join-Path $McpFolder 'target\gwent-mcp.jar') $McpJar -Force -ErrorAction Stop
    } catch {
        return 'compilado, pero no se pudo reemplazar el jar: lo está usando una sesión de Claude Code. Cerrala (o desconectá el servidor con /mcp) y volvé a correr el script.'
    }
    return 'compilado y actualizado (las sesiones de Claude Code abiertas lo toman al reconectar con /mcp)'
}

function Initialize-AppFolders {
    New-Item -ItemType Directory -Force -Path $RunDir, $LogDir | Out-Null
}

function Test-Url([string]$url) {
    try {
        Invoke-WebRequest -Uri $url -UseBasicParsing -TimeoutSec 3 | Out-Null
        return $true
    } catch {
        return $false
    }
}

<# $true si algo acepta conexiones en ese puerto local (Spring Boot abre el puerto al terminar de arrancar). #>
function Test-Port([int]$port) {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $wait = $client.BeginConnect('127.0.0.1', $port, $null, $null)
        return $wait.AsyncWaitHandle.WaitOne(500) -and $client.Connected
    } catch {
        return $false
    } finally {
        $client.Close()
    }
}

<# IPv4 de esta PC en la red local: la de cada adaptador conectado que tiene puerta de enlace (Wi-Fi, Ethernet). #>
function Get-LanAddresses {
    Get-NetIPConfiguration -ErrorAction SilentlyContinue |
        Where-Object { $_.IPv4DefaultGateway -and $_.NetAdapter.Status -eq 'Up' } |
        ForEach-Object { [pscustomobject]@{ Interface = $_.InterfaceAlias; Index = $_.InterfaceIndex; Address = $_.IPv4Address[0].IPAddress } }
}

<# $true si lo que escucha en ese puerto atiende solo a esta PC (127.0.0.1 / ::1); $null si no escucha nada. #>
function Test-SoloLocal([int]$port) {
    $direcciones = @(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue | ForEach-Object { $_.LocalAddress })
    if ($direcciones.Count -eq 0) { return $null }
    return -not ($direcciones | Where-Object { $_ -notin '127.0.0.1', '::1' })
}

<#
  Corre un programa externo (mvn, npm, mysql...) en una carpeta y devuelve su salida como texto; el código de salida
  queda en $LASTEXITCODE. En PowerShell 5.1, con ErrorActionPreference = 'Stop', cualquier línea que el programa
  escriba en su salida de errores (aunque sea un aviso) cortaría el script: se relaja solo durante la llamada.
#>
function Invoke-Native([string]$folder, [scriptblock]$command) {
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    Push-Location $folder
    try {
        return (& $command 2>&1 | ForEach-Object { "$_" }) -join [Environment]::NewLine
    } finally {
        Pop-Location
        $ErrorActionPreference = $previous
    }
}

<# Si el servicio de MySQL está detenido, lo inicia (pide permiso de administrador). Devuelve $true si quedó corriendo. #>
function Start-MySqlIfNeeded {
    $service = Get-Service -Name $MySqlService -ErrorAction SilentlyContinue
    if (-not $service) {
        return $false
    }
    if ($service.Status -ne 'Running') {
        Write-Host '  MySQL está detenido: iniciándolo (Windows va a pedir permiso de administrador)...'
        try {
            Start-Process -FilePath 'powershell.exe' -Verb RunAs -Wait -WindowStyle Hidden `
                -ArgumentList '-NoProfile', '-Command', "Start-Service $MySqlService"
        } catch {
            return $false
        }
        $service.Refresh()
    }
    return $service.Status -eq 'Running'
}

<# Carpeta de mysql.exe: la del PATH o la instalación estándar de MySQL Server 8.x. $null si no está. #>
function Get-MySqlExe {
    $inPath = Get-Command 'mysql.exe' -ErrorAction SilentlyContinue
    if ($inPath) {
        return $inPath.Source
    }
    $installed = Get-ChildItem 'C:\Program Files\MySQL' -Directory -Filter 'MySQL Server 8*' -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | Select-Object -First 1
    if ($installed -and (Test-Path (Join-Path $installed.FullName 'bin\mysql.exe'))) {
        return Join-Path $installed.FullName 'bin\mysql.exe'
    }
    return $null
}

<#
  Archivo temporal con el usuario y la clave de MySQL, para pasarlo con --defaults-extra-file: así la clave no queda
  en la línea de comandos. Hay que borrarlo al terminar (Remove-Item en un finally).
#>
function New-MySqlCredentialsFile {
    $file = Join-Path $env:TEMP "gwent-mysql-$([guid]::NewGuid().ToString('N')).cnf"
    $content = "[client]`r`nuser=$DbUser`r`npassword=`"$DbPassword`"`r`nhost=localhost`r`ndefault-character-set=utf8mb4`r`n"
    [System.IO.File]::WriteAllText($file, $content, (New-Object System.Text.UTF8Encoding $false))
    return $file
}

<# Ejecuta SQL (texto o archivo) con mysql.exe. Devuelve la salida; el código de salida queda en $LASTEXITCODE. #>
function Invoke-MySql([string]$mysql, [string]$sql, [string]$sqlFile) {
    $credentials = New-MySqlCredentialsFile
    try {
        if ($sqlFile) {
            # "source" lee el archivo desde mysql (sin pasar por la consola, que en PowerShell 5.1 rompe los acentos).
            $sql = "source $($sqlFile -replace '\\', '/')"
        }
        return Invoke-Native $env:TEMP { & $mysql "--defaults-extra-file=$credentials" '--batch' '--skip-column-names' '-e' $sql }
    } finally {
        Remove-Item $credentials -ErrorAction SilentlyContinue
    }
}

function Read-RunState {
    $state = @{}
    if (Test-Path $RunStateFile) {
        $saved = Get-Content $RunStateFile -Raw | ConvertFrom-Json
        foreach ($property in $saved.PSObject.Properties) { $state[$property.Name] = $property.Value }
    }
    return $state
}

function Write-RunState([hashtable]$state) {
    $state | ConvertTo-Json | Set-Content -Path $RunStateFile -Encoding UTF8
}

<# El proceso con ese id, solo si su línea de comando contiene el texto esperado (nunca se cierra otro programa). #>
function Get-OwnProcess($processId, [string]$expected) {
    if (-not $processId) {
        return $null
    }
    $process = Get-CimInstance Win32_Process -Filter "ProcessId=$processId" -ErrorAction SilentlyContinue
    if ($process -and $process.CommandLine -like "*$expected*") {
        return $process
    }
    return $null
}

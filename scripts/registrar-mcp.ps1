<#
.SYNOPSIS
  Registra el servidor MCP de Gwent MS en Claude Code, con la cuenta con la que va a jugar Claude.

.DESCRIPTION
  1. Compila mcp-server si hace falta y deja el jar en %LOCALAPPDATA%\GwentMS\mcp (el que usa Claude Code).
  2. Verifica la cuenta contra la aplicación (si está levantada), para no registrar una clave equivocada.
  3. Registra el servidor en Claude Code para este proyecto (claude mcp add --scope local), reemplazando uno anterior
     con el mismo nombre. La clave queda en ~/.claude.json (tu usuario), nunca en el repositorio.
  4. Con -Permisos, agrega a .claude/settings.local.json los permisos para que Claude juegue sin pedir confirmación en
     cada jugada; borrar_mazo y abandonar_partida siguen pidiéndola.
  Después hay que reiniciar la sesión de Claude Code (o reconectar con /mcp) para que tome el servidor.

.PARAMETER Identificador
  Usuario, email o gameId#tag de la cuenta.

.PARAMETER Password
  Clave de la cuenta. Si no se pasa, se pide por teclado sin mostrarla.

.PARAMETER Nombre
  Nombre del servidor en Claude Code (por defecto "gwent"). Para que Claude juegue contra sí mismo, registrá dos con
  cuentas distintas, por ejemplo "gwent-a" y "gwent-b".

.PARAMETER Permisos
  Agrega los permisos de las tools no destructivas a .claude/settings.local.json (no se commitea).

.PARAMETER SinVerificar
  No verifica la cuenta contra la aplicación (por ejemplo, si no está levantada).

.EXAMPLE
  powershell -ExecutionPolicy Bypass -File .\scripts\registrar-mcp.ps1 -Identificador "Ari#1234" -Permisos
  powershell -ExecutionPolicy Bypass -File .\scripts\registrar-mcp.ps1 -Identificador e2e_b_9909 -Nombre gwent-b
#>
param(
    [Parameter(Mandatory = $true)]
    [string]$Identificador,
    [SecureString]$Password,
    [ValidatePattern('^[a-zA-Z0-9_-]+$')]
    [string]$Nombre = 'gwent',
    [switch]$Permisos,
    [switch]$SinVerificar
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'common.ps1')

# Las tools que Claude puede usar sin preguntar. borrar_mazo y abandonar_partida no se deshacen: quedan afuera (D4).
$ToolsSinConfirmar = @(
    'ping', 'ver_sesion', 'ver_perfil', 'ver_ranking', 'ver_coleccion', 'ver_catalogo', 'listar_mazos', 'ver_mazo',
    'ver_desafios', 'ver_partida', 'esperar_turno', 'desbloquear_cartas', 'crear_mazo', 'editar_mazo', 'activar_mazo',
    'desafiar', 'aceptar_desafio', 'rechazar_desafio', 'cancelar_desafio', 'mulligan', 'jugar_carta', 'usar_lider',
    'pasar_ronda'
)

function Stop-WithError([string]$message) {
    Write-Host "`n$message" -ForegroundColor Red
    exit 1
}

Write-Host "Registrando el servidor MCP '$Nombre' para la cuenta $Identificador..." -ForegroundColor Cyan

if (-not (Get-Command claude -ErrorAction SilentlyContinue)) {
    Stop-WithError 'No se encontró el comando "claude" (Claude Code). Instalalo o agregalo al PATH.'
}
if (-not $Password) {
    $Password = Read-Host "  Clave de $Identificador" -AsSecureString
}
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Password)
try {
    $clave = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
} finally {
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
}
if (-not $clave) { Stop-WithError 'La clave no puede estar vacía.' }

# --- 1. Jar ---
try {
    Write-Host "  Jar: $(Update-McpJar)"
} catch {
    Stop-WithError $_.Exception.Message
}
if (-not (Test-Path $McpJar)) { Stop-WithError "No está el jar en $McpJar." }

# --- 2. Verificar la cuenta ---
if ($SinVerificar) {
    Write-Host '  Cuenta: sin verificar (-SinVerificar)'
} elseif (-not (Test-Port 8080)) {
    Write-Host '  Cuenta: no se pudo verificar porque la aplicación no está levantada (se registra igual).' -ForegroundColor Yellow
} else {
    try {
        $body = @{ identifier = $Identificador; password = $clave } | ConvertTo-Json
        $login = Invoke-RestMethod -Method Post -Uri 'http://localhost:8080/api/v1/auth/login' -ContentType 'application/json' -Body $body
        $claims = $login.data.accessToken.Split('.')[1].Replace('-', '+').Replace('_', '/')
        $claims += '=' * ((4 - $claims.Length % 4) % 4)
        $jugador = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($claims)) | ConvertFrom-Json
        Write-Host "  Cuenta: verificada ($($jugador.gameId)#$($jugador.tag), usuario '$($jugador.username)')"
    } catch {
        $status = $_.Exception.Response.StatusCode.value__
        if ($status -eq 401) { Stop-WithError "Usuario o clave incorrectos para $Identificador. No se registró nada." }
        Stop-WithError "No se pudo verificar la cuenta: $($_.Exception.Message)"
    }
}

# --- 3. Registrar en Claude Code (alcance local: este proyecto, tu usuario) ---
Push-Location $RepoRoot
try {
    Invoke-Native $RepoRoot { & claude mcp remove $Nombre -s local } | Out-Null   # si no existía, no pasa nada
    $output = Invoke-Native $RepoRoot {
        & claude mcp add --scope local $Nombre -e "GWENT_IDENTIFIER=$Identificador" -e "GWENT_PASSWORD=$clave" -- java -jar $McpJar
    }
    if ($LASTEXITCODE -ne 0) { Stop-WithError "claude mcp add falló:`n$output" }
    $estado = (Invoke-Native $RepoRoot { & claude mcp get $Nombre }) -split "`r?`n" | Where-Object { $_ -match 'Status' }
    Write-Host "  Claude Code: registrado como '$Nombre' ($(($estado | Select-Object -First 1).Trim()))"
} finally {
    Pop-Location
    $clave = $null
}

# --- 4. Permisos ---
if ($Permisos) {
    $archivo = Join-Path $RepoRoot '.claude\settings.local.json'
    $config = if (Test-Path $archivo) { Get-Content $archivo -Raw -Encoding UTF8 | ConvertFrom-Json } else { [pscustomobject]@{} }
    if (-not $config.PSObject.Properties['permissions']) {
        $config | Add-Member -NotePropertyName permissions -NotePropertyValue ([pscustomobject]@{})
    }
    if (-not $config.permissions.PSObject.Properties['allow']) {
        $config.permissions | Add-Member -NotePropertyName allow -NotePropertyValue @()
    }
    $actuales = @($config.permissions.allow)
    $nuevos = $ToolsSinConfirmar | ForEach-Object { "mcp__${Nombre}__$_" } | Where-Object { $actuales -notcontains $_ }
    $config.permissions.allow = @($actuales + $nuevos)
    New-Item -ItemType Directory -Force -Path (Split-Path $archivo) | Out-Null
    # Sin BOM: es JSON para Claude Code
    [IO.File]::WriteAllText($archivo, ($config | ConvertTo-Json -Depth 10), (New-Object Text.UTF8Encoding $false))
    Write-Host "  Permisos: $(@($nuevos).Count) agregados en .claude\settings.local.json (borrar_mazo y abandonar_partida siguen pidiendo confirmación)"
}

Write-Host "`nListo. Reiniciá la sesión de Claude Code (o reconectá con /mcp) y pedile, por ejemplo: `"mostrame mi perfil de Gwent`"." -ForegroundColor Green

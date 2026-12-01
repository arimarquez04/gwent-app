# Plan: jugar desde otra computadora de la red local

| | |
|---|---|
| **Versión** | 1.1 |
| **Fecha** | 2026-12-01 |
| **Responsable** | Arielito |
| **Estado** | Implementado y aplicado en esta PC (pasos 1 a 4). Pendiente: los pasos 5 y 6, que se hacen a mano, y la prueba desde otra PC |

## Propósito y alcance

Poder abrir el juego desde otra computadora de la **misma red local** (LAN) y jugar contra esta, sin exponer los servicios internos ni la base de datos.

- **Cubre:** red de casa, acceso por IP, HTTP.
- **No cubre:** acceso desde internet (abrir puertos en el router), HTTPS, despliegue en otro servidor.

## Situación de partida (2026-12-01)

| Qué | Estado | Efecto |
|---|---|---|
| Frontend (Vite, 5173) | Escuchaba solo en `localhost` | La otra PC no podía abrir la página |
| Los seis servicios Spring (8080-8086) | Escuchaban en todas las interfaces (es lo que hace Spring por defecto) | Se podía llegar a ellos directo desde la red, saltando el BFF |
| Firewall | Reglas creadas por el aviso de Windows que permiten **todo** el tráfico entrante a `java.exe` (Corretto) y `node.exe`, en el perfil **Público** | Cualquier equipo del mismo Wi-Fi, también en un bar o un hotel, podía llegar a los puertos 8082-8086, incluido el endpoint interno `match-result` (DT-13) |
| MySQL (3306 y 33060) | Escuchaba en todas las interfaces, con `root`/`admin` | Ninguna regla lo abría, pero quedaba a una regla de distancia |
| Red Wi-Fi | Perfil **Público** | Windows trata la red de casa como una red desconocida |

## Arquitectura objetivo

```mermaid
flowchart LR
    subgraph LAN["Red local"]
        B["PC invitada<br/>(navegador)"]
    end
    subgraph PC["Esta PC (192.168.1.x)"]
        V["Vite :5173<br/>(única puerta a la red)"]
        BFF["bff-service :8080"]
        S["auth / jugador / ingame /<br/>ranking / solicitud"]
        DB[("MySQL :3306")]
    end
    B -- "http://IP:5173" --> V
    V -- "/api → 127.0.0.1:8080" --> BFF
    BFF --> S
    S --> DB
```

El diagrama muestra qué escucha en la red y qué queda solo para esta PC. Todo lo que está detrás de Vite escucha únicamente en `127.0.0.1`.

Vite reenvía `/api` al BFF desde esta misma PC. Para el navegador de la otra computadora todo viene de un solo origen, así que **no hace falta CORS** ni tocar el BFF, el JWT o el código del frontend.

## Pasos

| # | Paso | Cómo | Quién |
|---|---|---|---|
| 1 | Vite atiende pedidos de la red | `start.ps1 -Lan` arranca Vite con `--host` y muestra la URL con la IP actual. Sin `-Lan`, todo sigue como antes | `start.ps1` |
| 2 | Servicios internos solo locales | `start.ps1` arranca **siempre** cada servicio con `--server.address=127.0.0.1`. El proxy de Vite apunta a `127.0.0.1:8080` | `start.ps1`, `vite.config.ts` |
| 3a | Firewall: abrir solo el 5173 | Regla de entrada TCP 5173, perfil **Privado**, origen **LocalSubnet** (solo equipos de la misma red) | `configurar-lan.ps1` |
| 3b | Firewall: cerrar las reglas amplias | Desactiva las reglas que permiten todo a `java.exe` y `node.exe` en el perfil Público (se guardan para `-Deshacer`) | `configurar-lan.ps1` |
| 3c | MySQL solo local | Agrega `bind-address=127.0.0.1` y `mysqlx-bind-address=127.0.0.1` a `my.ini` (con copia de respaldo) y reinicia MySQL80 | `configurar-lan.ps1` |
| 4 | Red de casa como Privada | Pregunta, red por red, si se marca como Privada. Así la regla del 5173 vale solo en casa | `configurar-lan.ps1` |
| 5 | IP fija | Reserva DHCP en el router para esta PC. Si no, la IP puede cambiar: `start.ps1 -Lan` muestra la actual en cada arranque | A mano, en el router |
| 6 | Que la PC no se duerma | Configuración de energía de Windows: si esta PC se suspende, la partida se corta | A mano |

`configurar-lan.ps1` se corre **una sola vez** y pide permiso de administrador (UAC). `configurar-lan.ps1 -Deshacer` revierte 3a, 3b y 3c. El perfil de red no se revierte solo: se cambia en Configuración → Red e Internet.

## Cómo se usa

1. Una vez: `scripts\configurar-lan.ps1`, aceptar el aviso de administrador y contestar si la red es la de casa.
2. Cada vez que se quiera jugar en red: `scripts\start.ps1 -Lan`, o el acceso directo **"Gwent MS (red local)"**.
3. En la otra PC: abrir la URL que muestra `start.ps1` (por ejemplo `http://192.168.1.40:5173`), registrar un usuario propio y desafiarse desde **Desafíos**.

## Verificación

Desde la **otra** PC (en PowerShell):

| Prueba | Resultado esperado |
|---|---|
| `Test-NetConnection <IP> -Port 5173` | `TcpTestSucceeded : True` |
| `Test-NetConnection <IP> -Port 8080` (y 8083, 8085) | `False` |
| `Test-NetConnection <IP> -Port 3306` | `False` |
| Abrir `http://<IP>:5173`, registrarse y jugar una partida contra esta PC | Funciona |

En esta PC, `start.ps1 -Lan` ya revisa la regla del firewall, el perfil de red y que el BFF no responda por la IP de la red, y avisa si algo falta.

### Resultado de la puesta en marcha (2026-12-01)

Medido en esta PC después de correr `configurar-lan.ps1` y `start.ps1 -Lan`, conectándose a la IP de la red:

| Prueba | Resultado |
|---|---|
| Regla del 5173 | Activa, perfil Privado, origen LocalSubnet |
| Reglas amplias de `java.exe` y `node.exe` (TCP y UDP) | Desactivadas, anotadas en `%LOCALAPPDATA%\GwentMS\lan-reglas-desactivadas.json` |
| MySQL | Escucha en `127.0.0.1` (3306 y 33060); copia de `my.ini` en `my.ini.gwent-backup` |
| Red Wi-Fi | Privada |
| Puerto 5173 por la IP de la red | Responde: la página carga, el login funciona y una llamada BFF → ingame da 200 |
| Puertos 8080, 8083, 8085, 3306 y 33060 por la IP de la red | No responden |
| Prueba desde otra PC | **Pendiente** |

Un error encontrado al probar: la ruta de `my.ini` (`C:\ProgramData\MySQL\MySQL Server 8.0\my.ini`) tiene espacios y la primera versión del script la cortaba. Se corrigió antes de aplicarlo.

## Escenarios de error

| Síntoma | Causa probable | Qué hacer |
|---|---|---|
| La otra PC no abre la página (tiempo agotado) | Falta la regla del 5173 o la red es Pública | Correr `configurar-lan.ps1`; `start.ps1 -Lan` avisa cuál de las dos falta |
| Funcionaba y dejó de funcionar | Cambió la IP de esta PC | Usar la URL que muestra `start.ps1 -Lan`; reservar la IP en el router (paso 5) |
| La página abre pero el login falla con error de red | Vite arrancó antes que el BFF o el BFF se cerró | `stop.ps1` y `start.ps1 -Lan` |
| `start.ps1 -Lan` dice que el frontend ya estaba corriendo solo en local | Vite quedó abierto de un arranque sin `-Lan` | `stop.ps1` y `start.ps1 -Lan` |
| Otro proyecto con Java o Node dejó de verse desde la red en redes públicas | `configurar-lan.ps1` desactivó las reglas amplias de `java.exe`/`node.exe` | Es el efecto buscado; `configurar-lan.ps1 -Deshacer` las vuelve a activar |
| MySQL no arranca después de configurar | Error en `my.ini` | `configurar-lan.ps1 -Deshacer` restaura la copia `my.ini.gwent-backup` |

## Decisiones

- **D1. Una sola puerta (Vite) en lugar de abrir el BFF.** Abrir el 8080 obligaría a configurar CORS y dejaría dos puertas. Con el proxy de Vite, la otra PC ve un único origen.
- **D2. Servidor de desarrollo y no el build.** Es lo que ya levanta `start.ps1`, y en una red local alcanza. Servir el build (`npm run build` + `vite preview --host`) gasta menos y no expone el código fuente; queda como mejora si hace falta.
- **D3. HTTP sin cifrar.** El login viaja en texto plano por el Wi-Fi; en una red de casa es aceptable. HTTPS se puede agregar con un certificado local (mkcert), pero la otra PC mostraría un aviso salvo que se instale la autoridad.
- **D4. `127.0.0.1` siempre, no solo con `-Lan`.** Los servicios internos nunca tienen por qué atender pedidos de otra máquina, y así no dependen del firewall.
- **D5. Desactivar las reglas amplias en lugar de borrarlas.** Las creó Windows al aceptar un aviso; desactivarlas deja volver atrás con `-Deshacer`.

## Riesgos y pendientes

- No exponer el juego a internet: nada de abrir el 5173 en el router.
- El endpoint interno `match-result` (DT-13) queda protegido por estar en `127.0.0.1`, no por una autorización propia.
- Un servicio levantado a mano desde el IDE no recibe `--server.address`: escucha en todas las interfaces como antes. Con las reglas amplias desactivadas el firewall lo bloquea igual.
- Las credenciales de MySQL del repositorio (`root` / `admin`) son públicas. Con MySQL en `127.0.0.1` el riesgo es bajo; para cambiarlas están `GWENT_DB_USER` y `GWENT_DB_PASSWORD` (DT-23).

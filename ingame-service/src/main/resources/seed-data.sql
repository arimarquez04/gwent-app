-- ============================================================
-- Gwent MS — Script de inicialización completo
-- Crea la base de datos, todas las tablas e inserta los datos
-- del catálogo propio de cartas (73 cartas + 18 líderes).
--
-- Uso:
--   mysql -u root -p < seed-data.sql
-- O desde MySQL Workbench / DBeaver ejecutar el archivo completo.
--
-- ADVERTENCIA: elimina y recrea todas las tablas (datos incluidos).
-- ============================================================

CREATE DATABASE IF NOT EXISTS gwent
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE gwent;

-- Desactiva FK checks para poder hacer DROP en cualquier orden
SET FOREIGN_KEY_CHECKS = 0;

DROP TABLE IF EXISTS gw_solicitud;
DROP TABLE IF EXISTS gw_ronda;
DROP TABLE IF EXISTS gw_carta_partida;
DROP TABLE IF EXISTS gw_partida;
DROP TABLE IF EXISTS gw_mazo_carta;
DROP TABLE IF EXISTS gw_mazo;
DROP TABLE IF EXISTS gw_carta_jugador;
DROP TABLE IF EXISTS gw_carta_catalogo;
DROP TABLE IF EXISTS gw_resultado_partida;
DROP TABLE IF EXISTS gw_jugador;
DROP TABLE IF EXISTS gw_user;

SET FOREIGN_KEY_CHECKS = 1;

-- ============================================================
-- auth-service
-- ============================================================

CREATE TABLE gw_user (
    user_id    BINARY(16)  NOT NULL,
    username   VARCHAR(50)  NOT NULL,
    password   VARCHAR(100) NOT NULL,
    email      VARCHAR(255) NOT NULL,
    game_id    VARCHAR(20)  NOT NULL,
    user_tag   VARCHAR(4)   NOT NULL,
    created_at DATETIME     NULL,
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_user_username   (username),
    UNIQUE KEY uk_user_email      (email),
    UNIQUE KEY uk_user_gameid_tag (game_id, user_tag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============================================================
-- jugador-service
-- ============================================================

CREATE TABLE gw_jugador (
    user_id    BINARY(16)  NOT NULL,
    apodo      VARCHAR(255) NOT NULL,
    avatar_url VARCHAR(500) NULL,
    nivel      INT          NULL DEFAULT 1,
    victories  INT          NULL DEFAULT 0,
    defeats    INT          NULL DEFAULT 0,
    ties       INT          NULL DEFAULT 0,
    created_at DATETIME     NULL,
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_jugador_apodo (apodo)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Partidas cuyo resultado ya se sumó a gw_jugador (idempotencia de match-result, DT-11)
CREATE TABLE gw_resultado_partida (
    partida_id     BIGINT   NOT NULL,
    registrado_at  DATETIME NOT NULL,
    PRIMARY KEY (partida_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============================================================
-- ingame-service — catálogo
-- ============================================================

CREATE TABLE gw_carta_catalogo (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    nombre              VARCHAR(255) NOT NULL,
    faccion             VARCHAR(30)  NOT NULL,
    tipo                VARCHAR(20)  NOT NULL,
    fila                VARCHAR(25)  NULL,
    fuerza              INT          NULL,
    fuerza_transformada INT          NULL,
    habilidad           VARCHAR(50)  NOT NULL,
    es_heroe            TINYINT(1)   NOT NULL DEFAULT 0,
    max_copias          INT          NOT NULL DEFAULT 1,
    imagen_url          VARCHAR(255) NULL,
    created_at          DATETIME     NOT NULL,
    modified_at         DATETIME     NULL,
    deleted_at          DATETIME     NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============================================================
-- ingame-service — cartas desbloqueadas por jugador
-- ============================================================

CREATE TABLE gw_carta_jugador (
    id                BIGINT      NOT NULL AUTO_INCREMENT,
    jugador_id        BINARY(16) NOT NULL,
    carta_catalogo_id BIGINT      NOT NULL,
    cantidad          INT         NOT NULL DEFAULT 1,
    unlocked_at       DATETIME    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_jugador_carta (jugador_id, carta_catalogo_id),
    CONSTRAINT fk_cartajugador_catalogo
        FOREIGN KEY (carta_catalogo_id) REFERENCES gw_carta_catalogo (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============================================================
-- ingame-service — mazos
-- ============================================================

CREATE TABLE gw_mazo (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    jugador_id  BINARY(16)  NOT NULL,
    faccion     VARCHAR(20)  NOT NULL,
    nombre      VARCHAR(255) NOT NULL,
    estado      VARCHAR(10)  NOT NULL,
    lider_id    BIGINT       NULL,
    created_at  DATETIME     NOT NULL,
    modified_at DATETIME     NULL,
    deleted_at  DATETIME     NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_mazo_lider
        FOREIGN KEY (lider_id) REFERENCES gw_carta_catalogo (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE gw_mazo_carta (
    id                BIGINT NOT NULL AUTO_INCREMENT,
    mazo_id           BIGINT NOT NULL,
    carta_catalogo_id BIGINT NOT NULL,
    cantidad          INT    NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_mazo_carta (mazo_id, carta_catalogo_id),
    CONSTRAINT fk_mazocarta_mazo
        FOREIGN KEY (mazo_id) REFERENCES gw_mazo (id),
    CONSTRAINT fk_mazocarta_catalogo
        FOREIGN KEY (carta_catalogo_id) REFERENCES gw_carta_catalogo (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============================================================
-- ingame-service — partidas
-- ============================================================

CREATE TABLE gw_partida (
    id                       BIGINT       NOT NULL AUTO_INCREMENT,
    jugador_uno_id           BINARY(16)  NOT NULL,
    jugador_dos_id           BINARY(16)  NOT NULL,
    mazo_jugador_uno_id      BIGINT       NOT NULL,
    mazo_jugador_dos_id      BIGINT       NOT NULL,
    lider_jugador_uno_id     BIGINT       NULL,
    lider_jugador_dos_id     BIGINT       NULL,
    estado                   VARCHAR(15)  NOT NULL,
    ronda_actual             INT          NOT NULL,
    turno_jugador_id         BINARY(16)  NULL,
    vidas_jugador_uno        INT          NOT NULL,
    vidas_jugador_dos        INT          NOT NULL,
    jugador_uno_paso         TINYINT(1)   NOT NULL DEFAULT 0,
    jugador_dos_paso         TINYINT(1)   NOT NULL DEFAULT 0,
    jugador_uno_mulligan     TINYINT(1)   NOT NULL DEFAULT 0,
    jugador_dos_mulligan     TINYINT(1)   NOT NULL DEFAULT 0,
    ganador_id               BINARY(16)  NULL,
    abandonada_por           BINARY(16)  NULL,
    empate                   TINYINT(1)   NOT NULL DEFAULT 0,
    lider_usado_jugador_uno  TINYINT(1)   NOT NULL DEFAULT 0,
    lider_usado_jugador_dos  TINYINT(1)   NOT NULL DEFAULT 0,
    cartas_reveladas_j1      VARCHAR(200) NULL,
    cartas_reveladas_j2      VARCHAR(200) NULL,
    created_at               DATETIME     NOT NULL,
    finished_at              DATETIME     NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_partida_mazo_uno
        FOREIGN KEY (mazo_jugador_uno_id) REFERENCES gw_mazo (id),
    CONSTRAINT fk_partida_mazo_dos
        FOREIGN KEY (mazo_jugador_dos_id) REFERENCES gw_mazo (id),
    CONSTRAINT fk_partida_lider_uno
        FOREIGN KEY (lider_jugador_uno_id) REFERENCES gw_carta_catalogo (id),
    CONSTRAINT fk_partida_lider_dos
        FOREIGN KEY (lider_jugador_dos_id) REFERENCES gw_carta_catalogo (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE gw_carta_partida (
    id                BIGINT      NOT NULL AUTO_INCREMENT,
    partida_id        BIGINT      NOT NULL,
    jugador_id        BINARY(16) NOT NULL,
    carta_catalogo_id BIGINT      NOT NULL,
    zona              VARCHAR(15) NOT NULL,
    fila_en_campo     VARCHAR(25) NULL,
    transformado      TINYINT(1)  NOT NULL DEFAULT 0,
    es_slot_lateral   TINYINT(1)  NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT fk_cartapartida_partida
        FOREIGN KEY (partida_id) REFERENCES gw_partida (id),
    CONSTRAINT fk_cartapartida_catalogo
        FOREIGN KEY (carta_catalogo_id) REFERENCES gw_carta_catalogo (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE gw_ronda (
    id                  BIGINT      NOT NULL AUTO_INCREMENT,
    partida_id          BIGINT      NOT NULL,
    numero_ronda        INT         NOT NULL,
    puntaje_jugador_uno INT         NOT NULL,
    puntaje_jugador_dos INT         NOT NULL,
    ganador_id          BINARY(16) NULL,
    empate              TINYINT(1)  NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT fk_ronda_partida
        FOREIGN KEY (partida_id) REFERENCES gw_partida (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;


-- ============================================================
-- Datos de catálogo — catálogo propio: 73 cartas + 18 líderes
--
-- Nombres y cartas originales del proyecto; las mecánicas son las de
-- HabilidadCarta (ver AbilityRules.md). Cada facción llega a 22 o más
-- unidades sin contar las neutrales (gwent.mazos.min-unidades = 22).
--
-- Reglas que dependen de los datos:
--   * LIDER_PICK_FOG / RAIN / FROST buscan en el mazo el clima por NOMBRE:
--     'Niebla espesa', 'Lluvia acida' y 'Tormenta de escarcha' (LiderService).
--     No renombrar esas tres cartas sin cambiar el servicio.
--   * ENLACE_APRETADO / VINCULO_ESTRECHO multiplican por copias con el mismo nombre.
--   * MUSTER trae las copias de la misma carta (mismo id) del mazo.
--   * Colección inicial (DT-17): todas las neutrales no líder y todas las unidades
--     no héroe de cada facción, con sus copias máximas, + el líder de id más bajo
--     de cada facción (el primero de cada bloque).
-- ============================================================

INSERT INTO gw_carta_catalogo
    (nombre, faccion, tipo, fila, fuerza, fuerza_transformada, habilidad, es_heroe, max_copias, imagen_url, created_at, modified_at, deleted_at)
VALUES

-- ===== REINO_DEL_NORTE: caballería, muralla y artillería (24 unidades) =====
('Capitana Ilse Varga',           'REINO_DEL_NORTE', 'UNIDAD', 'CUERPO_A_CUERPO', 10, NULL, 'NINGUNA',          true,  1, NULL, NOW(), NULL, NULL),
('Arquimaestro Odran',            'REINO_DEL_NORTE', 'UNIDAD', 'ASEDIO',          10, NULL, 'NINGUNA',          true,  1, NULL, NOW(), NULL, NULL),
('Hermana Calia, sanadora real',  'REINO_DEL_NORTE', 'UNIDAD', 'DISTANCIA',        6, NULL, 'MEDICO',           true,  1, NULL, NOW(), NULL, NULL),
('Infante de la muralla',         'REINO_DEL_NORTE', 'UNIDAD', 'CUERPO_A_CUERPO',  4, NULL, 'VINCULO_ESTRECHO', false, 3, NULL, NOW(), NULL, NULL),
('Ballestero de la guardia',      'REINO_DEL_NORTE', 'UNIDAD', 'DISTANCIA',        5, NULL, 'ENLACE_APRETADO',  false, 3, NULL, NOW(), NULL, NULL),
('Catapulta de contrapeso',       'REINO_DEL_NORTE', 'UNIDAD', 'ASEDIO',           7, NULL, 'ENLACE_APRETADO',  false, 2, NULL, NOW(), NULL, NULL),
('Cirujano de campaña',           'REINO_DEL_NORTE', 'UNIDAD', 'ASEDIO',           5, NULL, 'MEDICO',           false, 2, NULL, NOW(), NULL, NULL),
('Informante de la corte',        'REINO_DEL_NORTE', 'UNIDAD', 'CUERPO_A_CUERPO',  4, NULL, 'ESPIA',            false, 2, NULL, NOW(), NULL, NULL),
('Tamborilero del regimiento',    'REINO_DEL_NORTE', 'UNIDAD', 'CUERPO_A_CUERPO',  2, NULL, 'REFUERZO_MORAL',   false, 2, NULL, NOW(), NULL, NULL),
('Escudero veterano',             'REINO_DEL_NORTE', 'UNIDAD', 'CUERPO_A_CUERPO',  5, NULL, 'NINGUNA',          false, 3, NULL, NOW(), NULL, NULL),
('Ingeniero de torres',           'REINO_DEL_NORTE', 'UNIDAD', 'ASEDIO',           6, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Explorador montado',            'REINO_DEL_NORTE', 'UNIDAD', 'AGIL',             4, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),

-- ===== NILFGAARD: legiones disciplinadas, espías y verdugos (24 unidades) =====
('Legado Aurel Vantis',           'NILFGAARD',       'UNIDAD', 'CUERPO_A_CUERPO', 10, NULL, 'NINGUNA',          true,  1, NULL, NOW(), NULL, NULL),
('Archimaga Seryn',               'NILFGAARD',       'UNIDAD', 'DISTANCIA',       10, NULL, 'NINGUNA',          true,  1, NULL, NOW(), NULL, NULL),
('Verdugo imperial',              'NILFGAARD',       'UNIDAD', 'CUERPO_A_CUERPO',  5, NULL, 'SCORCH_FILA',      false, 1, NULL, NOW(), NULL, NULL),
('Agente encubierto',             'NILFGAARD',       'UNIDAD', 'CUERPO_A_CUERPO',  3, NULL, 'ESPIA',            false, 2, NULL, NOW(), NULL, NULL),
('Legionario de hierro',          'NILFGAARD',       'UNIDAD', 'CUERPO_A_CUERPO',  5, NULL, 'MUSTER',           false, 3, NULL, NOW(), NULL, NULL),
('Arquero imperial',              'NILFGAARD',       'UNIDAD', 'DISTANCIA',        6, NULL, 'ENLACE_APRETADO',  false, 3, NULL, NOW(), NULL, NULL),
('Médico de la legión',           'NILFGAARD',       'UNIDAD', 'ASEDIO',           5, NULL, 'MEDICO',           false, 2, NULL, NOW(), NULL, NULL),
('Balista imperial',              'NILFGAARD',       'UNIDAD', 'ASEDIO',           6, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Zapador imperial',              'NILFGAARD',       'UNIDAD', 'ASEDIO',           4, NULL, 'VINCULO_ESTRECHO', false, 2, NULL, NOW(), NULL, NULL),
('Jinete de la estepa',           'NILFGAARD',       'UNIDAD', 'AGIL',             5, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Recluta de las provincias',     'NILFGAARD',       'UNIDAD', 'CUERPO_A_CUERPO',  3, NULL, 'NINGUNA',          false, 3, NULL, NOW(), NULL, NULL),
('Hechicero de batalla',          'NILFGAARD',       'UNIDAD', 'DISTANCIA',        7, NULL, 'NINGUNA',          false, 1, NULL, NOW(), NULL, NULL),
('Guardia pretoriana',            'NILFGAARD',       'UNIDAD', 'CUERPO_A_CUERPO',  7, NULL, 'NINGUNA',          false, 1, NULL, NOW(), NULL, NULL),

-- ===== MONSTRUOS: enjambres que se reúnen (23 unidades) =====
('Gran wyrm del abismo',          'MONSTRUOS',       'UNIDAD', 'CUERPO_A_CUERPO', 11, NULL, 'NINGUNA',          true,  1, NULL, NOW(), NULL, NULL),
('Reina de la colmena',           'MONSTRUOS',       'UNIDAD', 'ASEDIO',          10, NULL, 'NINGUNA',          true,  1, NULL, NOW(), NULL, NULL),
('Coloso de ceniza',              'MONSTRUOS',       'UNIDAD', 'CUERPO_A_CUERPO',  9, NULL, 'NINGUNA',          true,  1, NULL, NOW(), NULL, NULL),
('Larva de la colmena',           'MONSTRUOS',       'UNIDAD', 'CUERPO_A_CUERPO',  2, NULL, 'MUSTER',           false, 3, NULL, NOW(), NULL, NULL),
('Obrera de la colmena',          'MONSTRUOS',       'UNIDAD', 'DISTANCIA',        3, NULL, 'MUSTER',           false, 3, NULL, NOW(), NULL, NULL),
('Lobo de sombra',                'MONSTRUOS',       'UNIDAD', 'CUERPO_A_CUERPO',  4, NULL, 'MUSTER',           false, 3, NULL, NOW(), NULL, NULL),
('Espectro del pantano',          'MONSTRUOS',       'UNIDAD', 'AGIL',             5, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Gárgola de piedra',             'MONSTRUOS',       'UNIDAD', 'ASEDIO',           6, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Parásito mental',               'MONSTRUOS',       'UNIDAD', 'CUERPO_A_CUERPO',  4, NULL, 'ESPIA',            false, 1, NULL, NOW(), NULL, NULL),
('Carroñero de las criptas',      'MONSTRUOS',       'UNIDAD', 'CUERPO_A_CUERPO',  3, NULL, 'NINGUNA',          false, 3, NULL, NOW(), NULL, NULL),
('Escupefuego',                   'MONSTRUOS',       'UNIDAD', 'DISTANCIA',        5, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Devorador de huesos',           'MONSTRUOS',       'UNIDAD', 'ASEDIO',           4, NULL, 'MEDICO',           false, 1, NULL, NOW(), NULL, NULL),

-- ===== SCOIA_TAEL: tiradores ágiles del bosque (23 unidades) =====
('Sylvara, guardiana del bosque', 'SCOIA_TAEL',      'UNIDAD', 'AGIL',            10, NULL, 'NINGUNA',          true,  1, NULL, NOW(), NULL, NULL),
('Velan, arquero del alba',       'SCOIA_TAEL',      'UNIDAD', 'DISTANCIA',       10, NULL, 'NINGUNA',          true,  1, NULL, NOW(), NULL, NULL),
('Druida de las raíces',          'SCOIA_TAEL',      'UNIDAD', 'ASEDIO',           6, NULL, 'MEDICO',           true,  1, NULL, NOW(), NULL, NULL),
('Batidor del bosque',            'SCOIA_TAEL',      'UNIDAD', 'AGIL',             5, NULL, 'NINGUNA',          false, 3, NULL, NOW(), NULL, NULL),
('Arquera de la espesura',        'SCOIA_TAEL',      'UNIDAD', 'DISTANCIA',        4, NULL, 'ENLACE_APRETADO',  false, 3, NULL, NOW(), NULL, NULL),
('Hostigador de la arboleda',     'SCOIA_TAEL',      'UNIDAD', 'AGIL',             4, NULL, 'MUSTER',           false, 3, NULL, NOW(), NULL, NULL),
('Curandera del claro',           'SCOIA_TAEL',      'UNIDAD', 'ASEDIO',           4, NULL, 'MEDICO',           false, 2, NULL, NOW(), NULL, NULL),
('Lancero de las raíces',         'SCOIA_TAEL',      'UNIDAD', 'CUERPO_A_CUERPO',  6, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Enano rompeescudos',            'SCOIA_TAEL',      'UNIDAD', 'CUERPO_A_CUERPO',  5, NULL, 'VINCULO_ESTRECHO', false, 2, NULL, NOW(), NULL, NULL),
('Guardián de piedra musgosa',    'SCOIA_TAEL',      'UNIDAD', 'ASEDIO',           7, NULL, 'NINGUNA',          false, 1, NULL, NOW(), NULL, NULL),
('Halcón mensajero',              'SCOIA_TAEL',      'UNIDAD', 'DISTANCIA',        2, NULL, 'REFUERZO_MORAL',   false, 2, NULL, NOW(), NULL, NULL),
('Centinela del vado',            'SCOIA_TAEL',      'UNIDAD', 'CUERPO_A_CUERPO',  3, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),

-- ===== SKELLIGE: clanes isleños y berserkers (23 unidades) =====
('Jarl Hrolf Puño de Sal',        'SKELLIGE',        'UNIDAD', 'CUERPO_A_CUERPO', 10, NULL, 'REFUERZO_MORAL',   true,  1, NULL, NOW(), NULL, NULL),
('Vidente de las mareas',         'SKELLIGE',        'UNIDAD', 'DISTANCIA',        8, NULL, 'MEDICO',           true,  1, NULL, NOW(), NULL, NULL),
('Berserker del fiordo',          'SKELLIGE',        'UNIDAD', 'CUERPO_A_CUERPO',  5,    9, 'BERSERKER',        false, 3, NULL, NOW(), NULL, NULL),
('Remero del clan',               'SKELLIGE',        'UNIDAD', 'CUERPO_A_CUERPO',  4, NULL, 'VINCULO_ESTRECHO', false, 3, NULL, NOW(), NULL, NULL),
('Lanzador de arpones',           'SKELLIGE',        'UNIDAD', 'DISTANCIA',        5, NULL, 'ENLACE_APRETADO',  false, 3, NULL, NOW(), NULL, NULL),
('Saqueador de la costa',         'SKELLIGE',        'UNIDAD', 'AGIL',             6, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Escaldo de guerra',             'SKELLIGE',        'UNIDAD', 'DISTANCIA',        3, NULL, 'REFUERZO_MORAL',   false, 2, NULL, NOW(), NULL, NULL),
('Brulote del clan',              'SKELLIGE',        'UNIDAD', 'ASEDIO',           5, NULL, 'SCORCH',           false, 1, NULL, NOW(), NULL, NULL),
('Curandera del faro',            'SKELLIGE',        'UNIDAD', 'ASEDIO',           4, NULL, 'MEDICO',           false, 2, NULL, NOW(), NULL, NULL),
('Escudera de la isla',           'SKELLIGE',        'UNIDAD', 'CUERPO_A_CUERPO',  5, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Cazador de focas',              'SKELLIGE',        'UNIDAD', 'DISTANCIA',        4, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Catapulta de piedra marina',    'SKELLIGE',        'UNIDAD', 'ASEDIO',           7, NULL, 'NINGUNA',          false, 1, NULL, NOW(), NULL, NULL),
('Hongo de la furia',             'SKELLIGE',        'ESPECIAL', NULL,           NULL, NULL, 'MARDROEME',        false, 2, NULL, NOW(), NULL, NULL),
('Tempestad oceánica',            'SKELLIGE',        'CLIMA',    NULL,           NULL, NULL, 'TORMENTA_SKELLIGE', false, 1, NULL, NOW(), NULL, NULL),

-- ===== NEUTRAL: colección inicial de todos los jugadores =====
('Bardo errante',                 'NEUTRAL',         'UNIDAD', 'DISTANCIA',        2, NULL, 'CUERNO_DEL_COMANDANTE', false, 1, NULL, NOW(), NULL, NULL),
('Mercenario sin bandera',        'NEUTRAL',         'UNIDAD', 'CUERPO_A_CUERPO',  5, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Torre de asedio',               'NEUTRAL',         'UNIDAD', 'ASEDIO',           6, NULL, 'ENLACE_APRETADO',  false, 2, NULL, NOW(), NULL, NULL),
('Señuelo',                       'NEUTRAL',         'ESPECIAL', NULL,           NULL, NULL, 'DECOY',            false, 2, NULL, NOW(), NULL, NULL),
('Cielo despejado',               'NEUTRAL',         'ESPECIAL', NULL,           NULL, NULL, 'CLIMA_LIMPIO',     false, 2, NULL, NOW(), NULL, NULL),
('Cuerno de guerra',              'NEUTRAL',         'ESPECIAL', NULL,           NULL, NULL, 'CUERNO_DEL_COMANDANTE', false, 2, NULL, NOW(), NULL, NULL),
('Llamarada',                     'NEUTRAL',         'ESPECIAL', NULL,           NULL, NULL, 'SCORCH',           false, 1, NULL, NOW(), NULL, NULL),
('Tormenta de escarcha',          'NEUTRAL',         'CLIMA',  'CUERPO_A_CUERPO', NULL, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Lluvia acida',                  'NEUTRAL',         'CLIMA',  'DISTANCIA',       NULL, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),
('Niebla espesa',                 'NEUTRAL',         'CLIMA',  'ASEDIO',          NULL, NULL, 'NINGUNA',          false, 2, NULL, NOW(), NULL, NULL),

-- ===== LÍDERES (tipo=LIDER, fila=NULL, fuerza=NULL, es_heroe=true, max_copias=1) =====
-- El primero de cada facción es el líder inicial (id más bajo). Ninguno de los iniciales es automático.
-- REINO_DEL_NORTE (4)
('Aldora, Reina de la Muralla',   'REINO_DEL_NORTE', 'LIDER', NULL, NULL, NULL, 'LIDER_DOUBLE_SIEGE',       true, 1, NULL, NOW(), NULL, NULL),
('Aldora, Señora de las Brumas',  'REINO_DEL_NORTE', 'LIDER', NULL, NULL, NULL, 'LIDER_PICK_FOG',           true, 1, NULL, NOW(), NULL, NULL),
('Aldora, Portadora del Alba',    'REINO_DEL_NORTE', 'LIDER', NULL, NULL, NULL, 'LIDER_CLEAR_WEATHER',      true, 1, NULL, NOW(), NULL, NULL),
('Aldora, Martillo del Norte',    'REINO_DEL_NORTE', 'LIDER', NULL, NULL, NULL, 'LIDER_SCORCH_RANGED',      true, 1, NULL, NOW(), NULL, NULL),
-- NILFGAARD (4)
('Severo, Señor de los Archivos', 'NILFGAARD',       'LIDER', NULL, NULL, NULL, 'LIDER_STEAL_GRAVEYARD',    true, 1, NULL, NOW(), NULL, NULL),
('Severo, Emperador del Sol',     'NILFGAARD',       'LIDER', NULL, NULL, NULL, 'LIDER_REVEAL_HAND',        true, 1, NULL, NOW(), NULL, NULL),
('Severo, Mano de Hierro',        'NILFGAARD',       'LIDER', NULL, NULL, NULL, 'LIDER_CANCEL_LEADER',      true, 1, NULL, NOW(), NULL, NULL),
('Severo, Llamador de Lluvias',   'NILFGAARD',       'LIDER', NULL, NULL, NULL, 'LIDER_PICK_RAIN',          true, 1, NULL, NOW(), NULL, NULL),
-- MONSTRUOS (4)
('Morvath, Señor de la Colmena',  'MONSTRUOS',       'LIDER', NULL, NULL, NULL, 'LIDER_DOUBLE_CAC',         true, 1, NULL, NOW(), NULL, NULL),
('Morvath, Devorador de Ecos',    'MONSTRUOS',       'LIDER', NULL, NULL, NULL, 'LIDER_RESTORE_GRAVEYARD',  true, 1, NULL, NOW(), NULL, NULL),
('Morvath, Rompebrumas',          'MONSTRUOS',       'LIDER', NULL, NULL, NULL, 'LIDER_DISCARD_DRAW',       true, 1, NULL, NOW(), NULL, NULL),
('Morvath, Tejedor de Engaños',   'MONSTRUOS',       'LIDER', NULL, NULL, NULL, 'LIDER_DOUBLE_SPIES',       true, 1, NULL, NOW(), NULL, NULL),
-- SCOIA_TAEL (4)
('Ithria, Voz del Bosque',        'SCOIA_TAEL',      'LIDER', NULL, NULL, NULL, 'LIDER_DOUBLE_RANGED',      true, 1, NULL, NOW(), NULL, NULL),
('Ithria, Llama Verde',           'SCOIA_TAEL',      'LIDER', NULL, NULL, NULL, 'LIDER_SCORCH_CAC',         true, 1, NULL, NOW(), NULL, NULL),
('Ithria, Hija de la Escarcha',   'SCOIA_TAEL',      'LIDER', NULL, NULL, NULL, 'LIDER_PICK_FROST',         true, 1, NULL, NOW(), NULL, NULL),
('Ithria, Guardiana de Semillas', 'SCOIA_TAEL',      'LIDER', NULL, NULL, NULL, 'LIDER_DRAW_EXTRA',         true, 1, NULL, NOW(), NULL, NULL),
-- SKELLIGE (2)
('Sigrun, Señora de los Fiordos', 'SKELLIGE',        'LIDER', NULL, NULL, NULL, 'LIDER_HALF_WEATHER',       true, 1, NULL, NOW(), NULL, NULL),
('Sigrun, Llamadora de Muertos',  'SKELLIGE',        'LIDER', NULL, NULL, NULL, 'LIDER_SHUFFLE_GRAVEYARDS', true, 1, NULL, NOW(), NULL, NULL);

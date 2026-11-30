-- ============================================================
-- Gwent MS — Script de inicialización completo
-- Crea la base de datos, todas las tablas e inserta los datos
-- de catálogo de cartas (41 cartas + 18 líderes).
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
    user_id    VARCHAR(36)  NOT NULL,
    username   VARCHAR(50)  NOT NULL,
    password   VARCHAR(100) NOT NULL,
    email      VARCHAR(255) NOT NULL,
    game_id    VARCHAR(20)  NOT NULL,
    tag        VARCHAR(4)   NOT NULL,
    created_at DATETIME     NULL,
    PRIMARY KEY (user_id),
    UNIQUE KEY uk_user_username   (username),
    UNIQUE KEY uk_user_email      (email),
    UNIQUE KEY uk_user_gameid_tag (game_id, tag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============================================================
-- jugador-service
-- ============================================================

CREATE TABLE gw_jugador (
    user_id    VARCHAR(36)  NOT NULL,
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
    jugador_id        VARCHAR(36) NOT NULL,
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
    jugador_id  VARCHAR(36)  NOT NULL,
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
    jugador_uno_id           VARCHAR(36)  NOT NULL,
    jugador_dos_id           VARCHAR(36)  NOT NULL,
    mazo_jugador_uno_id      BIGINT       NOT NULL,
    mazo_jugador_dos_id      BIGINT       NOT NULL,
    lider_jugador_uno_id     BIGINT       NULL,
    lider_jugador_dos_id     BIGINT       NULL,
    estado                   VARCHAR(15)  NOT NULL,
    ronda_actual             INT          NOT NULL,
    turno_jugador_id         VARCHAR(36)  NULL,
    vidas_jugador_uno        INT          NOT NULL,
    vidas_jugador_dos        INT          NOT NULL,
    jugador_uno_paso         TINYINT(1)   NOT NULL DEFAULT 0,
    jugador_dos_paso         TINYINT(1)   NOT NULL DEFAULT 0,
    jugador_uno_mulligan     TINYINT(1)   NOT NULL DEFAULT 0,
    jugador_dos_mulligan     TINYINT(1)   NOT NULL DEFAULT 0,
    ganador_id               VARCHAR(36)  NULL,
    abandonada_por           VARCHAR(36)  NULL,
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
    jugador_id        VARCHAR(36) NOT NULL,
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
    ganador_id          VARCHAR(36) NULL,
    empate              TINYINT(1)  NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT fk_ronda_partida
        FOREIGN KEY (partida_id) REFERENCES gw_partida (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============================================================
-- Datos de catálogo — 41 cartas + 18 líderes
-- ============================================================

INSERT INTO gw_carta_catalogo
    (nombre, faccion, tipo, fila, fuerza, fuerza_transformada, habilidad, es_heroe, max_copias, imagen_url, created_at, modified_at, deleted_at)
VALUES

-- ===== REINO DEL NORTE =====
('Geralt de Rivia',          'REINO_DEL_NORTE', 'UNIDAD',  'CUERPO_A_CUERPO', 15, NULL, 'NINGUNA',               true,  1, NULL, NOW(), NULL, NULL),
('Triss Merigold',           'REINO_DEL_NORTE', 'UNIDAD',  'CUERPO_A_CUERPO',  7, NULL, 'NINGUNA',               true,  1, NULL, NOW(), NULL, NULL),
('Yennefer de Vengerberg',   'REINO_DEL_NORTE', 'UNIDAD',  'DISTANCIA',         7, NULL, 'MEDICO',                true,  1, NULL, NOW(), NULL, NULL),
('Ciri',                     'REINO_DEL_NORTE', 'UNIDAD',  'AGIL',             15, NULL, 'NINGUNA',               true,  1, NULL, NOW(), NULL, NULL),
('Dandelion',                'REINO_DEL_NORTE', 'UNIDAD',  'DISTANCIA',          2, NULL, 'CUERNO_DEL_COMANDANTE', false, 1, NULL, NOW(), NULL, NULL),
('Espia de Temeria',         'REINO_DEL_NORTE', 'UNIDAD',  'DISTANCIA',          7, NULL, 'ESPIA',                 false, 3, NULL, NOW(), NULL, NULL),
('Francotirador de Temeria', 'REINO_DEL_NORTE', 'UNIDAD',  'ASEDIO',             6, NULL, 'ENLACE_APRETADO',       false, 3, NULL, NOW(), NULL, NULL),
('Medico de campo',          'REINO_DEL_NORTE', 'UNIDAD',  'CUERPO_A_CUERPO',   5, NULL, 'MEDICO',                false, 3, NULL, NOW(), NULL, NULL),
('Guerrero de la guardia',   'REINO_DEL_NORTE', 'UNIDAD',  'CUERPO_A_CUERPO',   4, NULL, 'VINCULO_ESTRECHO',      false, 3, NULL, NOW(), NULL, NULL),

-- ===== NILFGAARD =====
('Emhyr var Emreis',         'NILFGAARD',       'UNIDAD',  'CUERPO_A_CUERPO',   8, NULL, 'NINGUNA',               true,  1, NULL, NOW(), NULL, NULL),
('Espia Imperial',           'NILFGAARD',       'UNIDAD',  'DISTANCIA',          0, NULL, 'ESPIA',                 false, 3, NULL, NOW(), NULL, NULL),
('Ballestero imperial',      'NILFGAARD',       'UNIDAD',  'DISTANCIA',          6, NULL, 'ENLACE_APRETADO',       false, 3, NULL, NOW(), NULL, NULL),
('Legionario nilfgaardiano', 'NILFGAARD',       'UNIDAD',  'CUERPO_A_CUERPO',   4, NULL, 'MUSTER',                false, 3, NULL, NOW(), NULL, NULL),

-- ===== MONSTRUOS =====
('Draug',                    'MONSTRUOS',       'UNIDAD',  'CUERPO_A_CUERPO',  10, NULL, 'NINGUNA',               true,  1, NULL, NOW(), NULL, NULL),
('Garra',                    'MONSTRUOS',       'UNIDAD',  'CUERPO_A_CUERPO',   6, NULL, 'MUSTER',                false, 3, NULL, NOW(), NULL, NULL),
('Bruja de medianoche',      'MONSTRUOS',       'UNIDAD',  'CUERPO_A_CUERPO',   6, NULL, 'MUSTER',                false, 3, NULL, NOW(), NULL, NULL),
('Imlerith',                 'MONSTRUOS',       'UNIDAD',  'CUERPO_A_CUERPO',  10, NULL, 'NINGUNA',               true,  1, NULL, NOW(), NULL, NULL),
('Bestia del pantano',       'MONSTRUOS',       'UNIDAD',  'ASEDIO',             4, NULL, 'NINGUNA',               false, 3, NULL, NOW(), NULL, NULL),

-- ===== SCOIA_TAEL =====
('Francotirador elfico',     'SCOIA_TAEL',      'UNIDAD',  'DISTANCIA',          5, NULL, 'ENLACE_APRETADO',       false, 3, NULL, NOW(), NULL, NULL),
('Guerrero dryade',          'SCOIA_TAEL',      'UNIDAD',  'CUERPO_A_CUERPO',   6, NULL, 'NINGUNA',               false, 3, NULL, NOW(), NULL, NULL),
('Aglais',                   'SCOIA_TAEL',      'UNIDAD',  'CUERPO_A_CUERPO',   6, NULL, 'MEDICO',                true,  1, NULL, NOW(), NULL, NULL),

-- ===== SKELLIGE =====
('Crach an Craite',          'SKELLIGE',        'UNIDAD',  'CUERPO_A_CUERPO',   9, NULL, 'REFUERZO_MORAL',        true,  1, NULL, NOW(), NULL, NULL),
('Berserker skellige',       'SKELLIGE',        'UNIDAD',  'CUERPO_A_CUERPO',   6,    8, 'BERSERKER',             false, 3, NULL, NOW(), NULL, NULL),
('Musico berserker',         'SKELLIGE',        'UNIDAD',  'CUERPO_A_CUERPO',   6, NULL, 'VINCULO_ESTRECHO',      false, 3, NULL, NOW(), NULL, NULL),

-- ===== NEUTRAL =====
('Ballista',                 'NEUTRAL',         'UNIDAD',  'ASEDIO',             6, NULL, 'ENLACE_APRETADO',       false, 3, NULL, NOW(), NULL, NULL),
('Senuelo',                  'NEUTRAL',         'ESPECIAL', NULL,              NULL, NULL, 'DECOY',                 false, 1, NULL, NOW(), NULL, NULL),
('Tormenta de escarcha',     'NEUTRAL',         'CLIMA',   'CUERPO_A_CUERPO', NULL, NULL, 'NINGUNA',               false, 1, NULL, NOW(), NULL, NULL),
('Lluvia acida',             'NEUTRAL',         'CLIMA',   'DISTANCIA',        NULL, NULL, 'NINGUNA',               false, 1, NULL, NOW(), NULL, NULL),
('Niebla espesa',            'NEUTRAL',         'CLIMA',   'ASEDIO',           NULL, NULL, 'NINGUNA',               false, 1, NULL, NOW(), NULL, NULL),
('Toque de Axii',            'NEUTRAL',         'ESPECIAL', NULL,              NULL, NULL, 'ESCUDO_IMPENETRABLE',   false, 1, NULL, NOW(), NULL, NULL),
('Buen clima',               'NEUTRAL',         'ESPECIAL', NULL,              NULL, NULL, 'CLIMA_LIMPIO',          false, 1, NULL, NOW(), NULL, NULL),
('Cuerno del Comandante',    'NEUTRAL',         'ESPECIAL', NULL,              NULL, NULL, 'CUERNO_DEL_COMANDANTE', false, 1, NULL, NOW(), NULL, NULL),
('Scorch',                   'NEUTRAL',         'ESPECIAL', NULL,              NULL, NULL, 'SCORCH',                false, 1, NULL, NOW(), NULL, NULL),
('Mardroeme',                'SKELLIGE',        'ESPECIAL', NULL,              NULL, NULL, 'MARDROEME',             false, 1, NULL, NOW(), NULL, NULL),
('Clan Dimun Pirate',        'SKELLIGE',        'UNIDAD',  'ASEDIO',             6, NULL, 'SCORCH',                false, 3, NULL, NOW(), NULL, NULL),
('Tormenta de Skellige',     'SKELLIGE',        'CLIMA',    NULL,              NULL, NULL, 'TORMENTA_SKELLIGE',     false, 1, NULL, NOW(), NULL, NULL),

-- ===== LÍDERES (tipo=LIDER, fila=NULL, fuerza=NULL, es_heroe=true, max_copias=1) =====
-- REINO_DEL_NORTE (4)
('Foltest: Rey de Temeria',               'REINO_DEL_NORTE', 'LIDER', NULL, NULL, NULL, 'LIDER_PICK_FOG',           true, 1, NULL, NOW(), NULL, NULL),
('Foltest: Senor Comandante del Norte',   'REINO_DEL_NORTE', 'LIDER', NULL, NULL, NULL, 'LIDER_CLEAR_WEATHER',      true, 1, NULL, NOW(), NULL, NULL),
('Foltest: El Sitiador',                  'REINO_DEL_NORTE', 'LIDER', NULL, NULL, NULL, 'LIDER_DOUBLE_SIEGE',       true, 1, NULL, NOW(), NULL, NULL),
('Foltest: Hijo de Medell',               'REINO_DEL_NORTE', 'LIDER', NULL, NULL, NULL, 'LIDER_SCORCH_RANGED',      true, 1, NULL, NOW(), NULL, NULL),
-- NILFGAARD (4)
('Emhyr: El Blanco Llama',               'NILFGAARD',       'LIDER', NULL, NULL, NULL, 'LIDER_CANCEL_LEADER',      true, 1, NULL, NOW(), NULL, NULL),
('Emhyr: Senor de las Aguas',            'NILFGAARD',       'LIDER', NULL, NULL, NULL, 'LIDER_STEAL_GRAVEYARD',    true, 1, NULL, NOW(), NULL, NULL),
('Emhyr: Su Majestad Imperial',           'NILFGAARD',       'LIDER', NULL, NULL, NULL, 'LIDER_PICK_RAIN',          true, 1, NULL, NOW(), NULL, NULL),
('Emhyr: Emperador de Nilfgaard',         'NILFGAARD',       'LIDER', NULL, NULL, NULL, 'LIDER_REVEAL_HAND',        true, 1, NULL, NOW(), NULL, NULL),
-- MONSTRUOS (4)
('Eredin: Rey de la Caceria',            'MONSTRUOS',       'LIDER', NULL, NULL, NULL, 'LIDER_RESTORE_GRAVEYARD',  true, 1, NULL, NOW(), NULL, NULL),
('Eredin: Rompenieblas',                 'MONSTRUOS',       'LIDER', NULL, NULL, NULL, 'LIDER_DISCARD_DRAW',       true, 1, NULL, NOW(), NULL, NULL),
('Eredin: El Traicionero',               'MONSTRUOS',       'LIDER', NULL, NULL, NULL, 'LIDER_DOUBLE_SPIES',       true, 1, NULL, NOW(), NULL, NULL),
('Eredin: Comandante de los Jinetes Rojos', 'MONSTRUOS',   'LIDER', NULL, NULL, NULL, 'LIDER_DOUBLE_CAC',         true, 1, NULL, NOW(), NULL, NULL),
-- SCOIA_TAEL (4)
('Francesca: La Mas Hermosa',            'SCOIA_TAEL',      'LIDER', NULL, NULL, NULL, 'LIDER_DOUBLE_RANGED',      true, 1, NULL, NOW(), NULL, NULL),
('Francesca: Enid an Gleanna',           'SCOIA_TAEL',      'LIDER', NULL, NULL, NULL, 'LIDER_SCORCH_CAC',         true, 1, NULL, NOW(), NULL, NULL),
('Francesca: Elfa de Sangre Pura',       'SCOIA_TAEL',      'LIDER', NULL, NULL, NULL, 'LIDER_PICK_FROST',         true, 1, NULL, NOW(), NULL, NULL),
('Francesca: Flor del Valle',            'SCOIA_TAEL',      'LIDER', NULL, NULL, NULL, 'LIDER_DRAW_EXTRA',         true, 1, NULL, NOW(), NULL, NULL),
-- SKELLIGE (2)
('Crach an Craite: Senor de Ard Skellig', 'SKELLIGE',       'LIDER', NULL, NULL, NULL, 'LIDER_SHUFFLE_GRAVEYARDS', true, 1, NULL, NOW(), NULL, NULL),
('Birna Bran',                            'SKELLIGE',       'LIDER', NULL, NULL, NULL, 'LIDER_HALF_WEATHER',       true, 1, NULL, NOW(), NULL, NULL);

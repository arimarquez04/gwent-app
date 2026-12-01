package com.arimar.gwent.mcp.bff.dto;

import java.util.List;

/**
 * Espejo de lo que devuelve el BFF (el {@code data} de cada respuesta), con los mismos nombres de campo. Son los DTOs
 * de {@code bff-service/.../dto} y los tipos de {@code frontend/src/api/types.ts}: si cambia uno, cambian los tres.
 *
 * <p>Están juntos en un archivo para verlos de un vistazo. Los números que pueden faltar son {@code Integer}/{@code Long}
 * (null), las fechas y los UUID llegan como String. Los campos que el BFF agregue y no estén acá se ignoran
 * (el ObjectMapper de Spring Boot no falla con propiedades desconocidas).
 */
public final class Dto {

    private Dto() {
    }

    /** GET /api/players/me y /api/players/{id}. */
    public record Perfil(String userId, String apodo, String avatarUrl, int nivel,
                         int victorias, int derrotas, int empates, String createdAt) {
    }

    /** GET /api/v1/ranking/leaderboard y /api/v1/ranking/me. */
    public record RankingEntry(int posicion, String jugadorId, String apodo, int nivel,
                               int victorias, int derrotas, int empates, int totalPartidas, double tasaVictorias) {
    }

    /** Carta del catálogo (GET /api/v1/cards). tipo: UNIDAD, ESPECIAL, CLIMA o LIDER. fila: null en especiales. */
    public record Carta(long id, String nombre, String faccion, String tipo, String fila, Integer fuerza,
                        String habilidad, boolean esHeroe, int maxCopias) {
    }

    /** Carta de la colección del jugador (GET /api/v1/players/me/cards): cuántas copias tiene. */
    public record CartaJugador(long id, int cantidad, Carta carta) {
    }

    /** Una línea de un mazo: qué carta y cuántas copias. */
    public record MazoCarta(long cartaCatalogoId, int cantidad, Carta carta) {
    }

    /** GET /api/v1/players/me/mazos. estado: ACTIVO o INACTIVO. */
    public record Mazo(long id, String nombre, String faccion, String estado, Carta lider,
                       List<MazoCarta> cartas, int totalUnidades) {
    }

    /** GET /api/v1/solicitudes/recibidas y /enviadas. estado: PENDIENTE, ACEPTADA, RECHAZADA, CANCELADA. */
    public record Solicitud(long id, String jugadorCreadorId, String jugadorOponenteId, long mazoCreadorId,
                            Long mazoOponenteId, String estado, Long partidaId, String createdAt) {
    }

    /** Una carta dentro de una partida: su id es el que se usa para jugarla (cartaPartidaId), no el del catálogo. */
    public record CartaPartida(long id, long cartaCatalogoId, String nombre, String faccion, String tipo, String fila,
                               Integer fuerza, Integer fuerzaTransformada, String habilidad, boolean esHeroe,
                               boolean transformado, boolean esSlotLateral) {
    }

    /** Las tres filas de un jugador, con su fuerza ya calculada y el espacio lateral (cuerno, Mardroeme). */
    public record Tablero(List<CartaPartida> cuerpoACuerpo, List<CartaPartida> distancia, List<CartaPartida> asedio,
                          int fuerzaCuerpoACuerpo, int fuerzaDistancia, int fuerzaAsedio,
                          CartaPartida slotLateralCuerpoACuerpo, CartaPartida slotLateralDistancia,
                          CartaPartida slotLateralAsedio) {
    }

    /** Un lado de la mesa. mano es null para el oponente (no se ve); cartasReveladas, solo si un líder las reveló. */
    public record JugadorPartida(String jugadorId, int vidas, boolean paso, boolean mulliganCompleto,
                                 List<CartaPartida> mano, int manoCount, int mazoCount, Tablero tablero,
                                 List<CartaPartida> cementerio, int fuerzaTotal, CartaPartida lider, boolean liderUsado,
                                 List<CartaPartida> cartasReveladas) {
    }

    /** Resultado de una ronda terminada, desde el punto de vista del que consulta. */
    public record Ronda(int numeroRonda, int miPuntaje, int puntajeOponente, String ganadorId, boolean empate) {
    }

    // ==================== Pedidos (lo que se manda al BFF) ====================

    /** Una carta del mazo y sus copias, en crear y editar. */
    public record EntradaMazo(long cartaCatalogoId, int cantidad) {
    }

    /** POST /api/v1/players/me/mazos. liderId puede ser null (mazo sin líder). */
    public record CrearMazo(String nombre, String faccion, Long liderId, List<EntradaMazo> cardEntries) {
    }

    /**
     * PUT /api/v1/players/me/mazos/{id}. Cada campo en null deja ese dato como está; liderId = -1 quita el líder;
     * cardEntries, si viene, reemplaza todas las cartas del mazo.
     */
    public record EditarMazo(String nombre, Long liderId, List<EntradaMazo> cardEntries) {
    }

    /** POST /api/v1/players/me/cards: +1 copia de cada carta. Un id repetido en el mismo pedido da 404. */
    public record Desbloquear(List<Long> cardIds) {
    }

    /** POST /api/v1/solicitudes. */
    public record Desafiar(String oponenteId, long mazoId) {
    }

    /** POST /api/v1/solicitudes/{id}/aceptar. */
    public record Aceptar(long mazoId) {
    }

    /** POST /api/v1/partidas/{id}/mulligan: hasta 2 cartas de la mano para cambiar (lista vacía = quedarse con la mano). */
    public record Mulligan(List<Long> cartaPartidaIds) {
    }

    /**
     * POST /api/v1/partidas/{id}/jugar-carta. fila: la de la unidad (obligatoria si es ágil) o la del cuerno/Mardroeme;
     * targetCartaId: objetivo del señuelo; reviveCartaId/reviveFila: unidad que revive el médico (fila si es ágil).
     */
    public record JugarCarta(long cartaPartidaId, String fila, Long reviveCartaId, String reviveFila, Long targetCartaId) {
    }

    /** POST /api/v1/partidas/{id}/usar-lider: objetivo (robar/recuperar del cementerio) o 2 cartas a descartar. */
    public record UsarLider(Long targetCartaPartidaId, List<Long> descartarIds) {
    }

    /** GET /api/v1/partidas/{id} y /activa. estado: MULLIGAN, EN_CURSO o TERMINADA. */
    public record Partida(long id, String estado, int rondaActual, boolean esMiTurno, JugadorPartida yo,
                          JugadorPartida oponente, List<Ronda> rondas, List<CartaPartida> climaEnCampo,
                          String ganadorId, String abandonadaPor, boolean empate) {
    }
}

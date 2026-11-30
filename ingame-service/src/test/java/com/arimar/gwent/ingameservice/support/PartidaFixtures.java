package com.arimar.gwent.ingameservice.support;

import com.arimar.gwent.ingameservice.domain.enums.*;
import com.arimar.gwent.ingameservice.entity.*;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Fábrica de entidades para los tests de partidas.
 *
 * <p>Todas las {@link CartaPartida} salen con id propio (el código de producción compara ids en
 * mulligan, decoy, revelar mano…) y con un {@link CartaCatalogo} no nulo.
 */
public final class PartidaFixtures {

    public static final UUID J1 = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final UUID J2 = UUID.fromString("00000000-0000-0000-0000-000000000002");
    public static final UUID AJENO = UUID.fromString("00000000-0000-0000-0000-00000000000f");

    private static final AtomicLong CATALOGO_IDS = new AtomicLong(1_000);
    private static final AtomicLong CARTA_IDS = new AtomicLong(1);
    private static final AtomicLong MAZO_IDS = new AtomicLong(500);
    private static final AtomicLong PARTIDA_IDS = new AtomicLong(100);

    private PartidaFixtures() {
    }

    // ==================== Catálogo ====================

    public static CartaCatalogo unidad(String nombre, FilaCarta fila, int fuerza) {
        return catalogo(nombre, Faccion.REINO_DEL_NORTE, TipoCarta.UNIDAD, fila, fuerza,
                HabilidadCarta.NINGUNA, false);
    }

    public static CartaCatalogo heroe(String nombre, FilaCarta fila, int fuerza) {
        return catalogo(nombre, Faccion.REINO_DEL_NORTE, TipoCarta.UNIDAD, fila, fuerza,
                HabilidadCarta.NINGUNA, true);
    }

    /** Devuelve la misma carta con otra habilidad (modifica y retorna {@code base}). */
    public static CartaCatalogo conHabilidad(CartaCatalogo base, HabilidadCarta habilidad) {
        base.setHabilidad(habilidad);
        return base;
    }

    public static CartaCatalogo berserker(String nombre, FilaCarta fila, int fuerza, Integer fuerzaTransformada) {
        CartaCatalogo c = catalogo(nombre, Faccion.SKELLIGE, TipoCarta.UNIDAD, fila, fuerza,
                HabilidadCarta.BERSERKER, false);
        c.setFuerzaTransformada(fuerzaTransformada);
        return c;
    }

    public static CartaCatalogo clima(String nombre, FilaCarta fila) {
        return catalogo(nombre, Faccion.NEUTRAL, TipoCarta.CLIMA, fila, null,
                HabilidadCarta.NINGUNA, false);
    }

    public static CartaCatalogo tormentaSkellige() {
        return catalogo("Tormenta de Skellige", Faccion.SKELLIGE, TipoCarta.CLIMA, null, null,
                HabilidadCarta.TORMENTA_SKELLIGE, false);
    }

    public static CartaCatalogo especial(String nombre, HabilidadCarta habilidad) {
        return catalogo(nombre, Faccion.NEUTRAL, TipoCarta.ESPECIAL, null, null, habilidad, false);
    }

    public static CartaCatalogo lider(Faccion faccion, HabilidadCarta habilidad) {
        return catalogo("Lider " + habilidad, faccion, TipoCarta.LIDER, null, null, habilidad, true);
    }

    public static CartaCatalogo catalogo(String nombre, Faccion faccion, TipoCarta tipo, FilaCarta fila,
                                         Integer fuerza, HabilidadCarta habilidad, boolean esHeroe) {
        CartaCatalogo c = new CartaCatalogo();
        c.setId(CATALOGO_IDS.getAndIncrement());
        c.setNombre(nombre);
        c.setFaccion(faccion);
        c.setTipo(tipo);
        c.setFila(fila);
        c.setFuerza(fuerza);
        c.setHabilidad(habilidad);
        c.setEsHeroe(esHeroe);
        c.setMaxCopias(1);
        return c;
    }

    // ==================== Mazo y partida ====================

    /** Mazo ACTIVO sin cartas (la partida usa sus {@code CartaPartida}, no las del mazo). */
    public static Mazo mazo(UUID jugadorId, CartaCatalogo lider) {
        Mazo m = new Mazo();
        m.setId(MAZO_IDS.getAndIncrement());
        m.setJugadorId(jugadorId);
        m.setFaccion(Faccion.REINO_DEL_NORTE);
        m.setNombre("Mazo de prueba");
        m.setEstado(EstadoMazo.ACTIVO);
        m.setLider(lider);
        return m;
    }

    /** Agrega {@code cantidad} copias de una carta al mazo y lo devuelve. */
    public static Mazo conCartas(Mazo mazo, CartaCatalogo carta, int cantidad) {
        MazoCarta mc = new MazoCarta();
        mc.setMazo(mazo);
        mc.setCartaCatalogo(carta);
        mc.setCantidad(cantidad);
        mazo.getCartas().add(mc);
        return mazo;
    }

    /** Partida EN_CURSO, ronda 1, 2 vidas cada uno, turno de J1, mulligan hecho, sin líderes. */
    public static Partida partidaEnCurso() {
        return partidaEnCurso(mazo(J1, null), mazo(J2, null));
    }

    public static Partida partidaEnCurso(Mazo mazoJ1, Mazo mazoJ2) {
        Partida p = new Partida();
        p.setId(PARTIDA_IDS.getAndIncrement());
        p.setJugadorUnoId(J1);
        p.setJugadorDosId(J2);
        p.setMazoJugadorUno(mazoJ1);
        p.setMazoJugadorDos(mazoJ2);
        p.setLiderJugadorUno(mazoJ1.getLider());   // como createPartida: el líder se copia al crear (DT-15)
        p.setLiderJugadorDos(mazoJ2.getLider());
        p.setEstado(EstadoPartida.EN_CURSO);
        p.setRondaActual(1);
        p.setVidasJugadorUno(2);
        p.setVidasJugadorDos(2);
        p.setJugadorUnoMulligan(true);
        p.setJugadorDosMulligan(true);
        p.setTurnoJugadorId(J1);
        return p;
    }

    // ==================== Cartas de partida ====================

    /**
     * Crea una {@link CartaPartida} en la zona indicada y la agrega a {@code partida.getCartas()}
     * (Buen clima, limpiar clima y barajar cementerios leen esa colección).
     *
     * <p>Si la partida está en una {@link MesaEnMemoria}, usar {@link MesaEnMemoria#poner} en su lugar.
     */
    public static CartaPartida carta(Partida partida, UUID jugadorId, CartaCatalogo catalogo,
                                     ZonaCarta zona, FilaCarta fila) {
        CartaPartida cp = new CartaPartida();
        cp.setId(CARTA_IDS.getAndIncrement());
        cp.setPartida(partida);
        cp.setJugadorId(jugadorId);
        cp.setCartaCatalogo(catalogo);
        cp.setZona(zona);
        cp.setFilaEnCampo(fila);
        partida.getCartas().add(cp);
        return cp;
    }

    /** Carta suelta, sin partida asociada a una mesa: útil para la máquina de estados. */
    public static CartaPartida cartaEn(ZonaCarta zona, FilaCarta fila) {
        Partida p = new Partida();
        p.setId(PARTIDA_IDS.getAndIncrement());
        return carta(p, J1, unidad("Soldado", FilaCarta.CUERPO_A_CUERPO, 4), zona, fila);
    }

    static long siguienteIdCarta() {
        return CARTA_IDS.getAndIncrement();
    }
}

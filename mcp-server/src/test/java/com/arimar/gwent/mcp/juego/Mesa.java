package com.arimar.gwent.mcp.juego;

import com.arimar.gwent.mcp.bff.dto.Dto.CartaPartida;
import com.arimar.gwent.mcp.bff.dto.Dto.JugadorPartida;
import com.arimar.gwent.mcp.bff.dto.Dto.Partida;
import com.arimar.gwent.mcp.bff.dto.Dto.Tablero;

import java.util.ArrayList;
import java.util.List;

/**
 * Arma partidas de prueba sin escribir JSON: se describe solo lo que importa para el test y el resto queda vacío.
 *
 * <pre>
 *   Partida p = Mesa.nueva().miTurno().mano(Mesa.unidad(812, "Batidor", "AGIL")).partida();
 * </pre>
 */
public final class Mesa {

    public static final String YO = "11111111-aaaa-bbbb-cccc-000000000001";
    public static final String RIVAL = "22222222-aaaa-bbbb-cccc-000000000002";

    private String estado = "EN_CURSO";
    private boolean miTurno = false;
    private boolean yoPase = false;
    private boolean rivalPaso = false;
    private boolean mulliganHecho = true;
    private final List<CartaPartida> mano = new ArrayList<>();
    private final List<CartaPartida> cac = new ArrayList<>();
    private final List<CartaPartida> cementerio = new ArrayList<>();
    private final List<CartaPartida> cementerioRival = new ArrayList<>();
    private final CartaPartida[] lateral = new CartaPartida[3];
    private CartaPartida lider;
    private boolean liderUsado;

    public static Mesa nueva() {
        return new Mesa();
    }

    public static CartaPartida unidad(long id, String nombre, String fila) {
        return carta(id, nombre, "UNIDAD", fila, 5, "NINGUNA", false);
    }

    public static CartaPartida carta(long id, String nombre, String tipo, String fila, Integer fuerza, String habilidad, boolean heroe) {
        return new CartaPartida(id, id, nombre, "REINO_DEL_NORTE", tipo, fila, fuerza, null, habilidad, heroe, false, false);
    }

    public Mesa miTurno() { miTurno = true; return this; }
    public Mesa yoPase() { yoPase = true; return this; }
    public Mesa rivalPaso() { rivalPaso = true; return this; }
    public Mesa mulliganPendiente() { estado = "MULLIGAN"; mulliganHecho = false; return this; }
    public Mesa estado(String e) { estado = e; return this; }
    public Mesa mano(CartaPartida... cartas) { mano.addAll(List.of(cartas)); return this; }
    public Mesa enCuerpoACuerpo(CartaPartida... cartas) { cac.addAll(List.of(cartas)); return this; }
    public Mesa cementerio(CartaPartida... cartas) { cementerio.addAll(List.of(cartas)); return this; }
    public Mesa cementerioRival(CartaPartida... cartas) { cementerioRival.addAll(List.of(cartas)); return this; }
    /** Ocupa el espacio lateral de una fila: 0 cuerpo a cuerpo, 1 distancia, 2 asedio. */
    public Mesa lateralOcupado(int fila) { lateral[fila] = carta(900 + fila, "Cuerno", "ESPECIAL", null, null, "CUERNO_DEL_COMANDANTE", false); return this; }
    public Mesa lider(String habilidad) { lider = carta(99, "Líder", "LIDER", null, null, habilidad, true); return this; }
    public Mesa liderUsado() { liderUsado = true; return this; }

    public Partida partida() {
        Tablero mio = new Tablero(List.copyOf(cac), List.of(), List.of(), cac.size() * 5, 0, 0, lateral[0], lateral[1], lateral[2]);
        Tablero vacio = new Tablero(List.of(), List.of(), List.of(), 0, 0, 0, null, null, null);
        JugadorPartida yo = new JugadorPartida(YO, 2, yoPase, mulliganHecho, List.copyOf(mano), mano.size(), 10, mio,
                List.copyOf(cementerio), cac.size() * 5, lider, liderUsado, null);
        JugadorPartida rival = new JugadorPartida(RIVAL, 2, rivalPaso, true, null, 6, 10, vacio,
                List.copyOf(cementerioRival), 0, null, false, null);
        return new Partida(7, estado, "MULLIGAN".equals(estado) ? 0 : 1, miTurno, yo, rival, List.of(), List.of(), null, null, false);
    }
}

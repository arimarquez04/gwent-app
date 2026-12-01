package com.arimar.gwent.mcp.tools;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * Parámetro de crear_mazo y editar_mazo: una carta y cuántas copias poner. Spring AI arma el JSON Schema a partir de
 * este record (las descripciones salen de {@code @JsonPropertyDescription}), así Claude sabe qué mandar.
 */
public record CartaEnMazo(
        @JsonPropertyDescription("Id de la carta en el catálogo (el [id N] de ver_coleccion o ver_catalogo).") long cartaId,
        @JsonPropertyDescription("Copias de esa carta en el mazo: de 1 a las que tengas en tu colección.") int cantidad) {
}

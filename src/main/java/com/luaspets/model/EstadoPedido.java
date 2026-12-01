package com.luaspets.model;

/**
 * Estados de un pedido. El orden de declaracion importa: PENDIENTE ->
 * CONFIRMADO -> ENTREGADO es el flujo normal (solo hacia adelante) y
 * CANCELADO es una salida lateral permitida unicamente desde PENDIENTE (ver
 * PedidoService.actualizarEstado). CANCELADO va al final para no alterar el
 * orden del flujo normal.
 */
public enum EstadoPedido {
    PENDIENTE("Pendiente", "warning"),
    CONFIRMADO("Confirmado", "info"),
    ENTREGADO("Entregado", "success"),
    CANCELADO("Cancelado", "danger");

    private final String etiqueta;
    private final String variante;

    EstadoPedido(String etiqueta, String variante) {
        this.etiqueta = etiqueta;
        this.variante = variante;
    }

    /** Texto legible para la interfaz ("Pendiente", "Confirmado", ...). */
    public String getEtiqueta() {
        return etiqueta;
    }

    /** Sufijo de la clase lp-badge-* que corresponde a este estado. */
    public String getVariante() {
        return variante;
    }
}

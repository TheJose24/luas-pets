package com.luaspets.model;

public enum EstadoCita {
    PENDIENTE("Pendiente"),
    CONFIRMADA("Confirmada"),
    ATENDIDA("Atendida"),
    CANCELADA("Cancelada");

    private final String etiqueta;

    EstadoCita(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    /** Texto legible para la interfaz ("Pendiente", "Confirmada", ...). */
    public String getEtiqueta() {
        return etiqueta;
    }
}

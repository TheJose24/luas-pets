package com.luaspets.model;

public enum EstadoMascota {
    ACTIVO("Activo"),
    EN_TRATAMIENTO("En tratamiento"),
    INACTIVO("Inactivo");

    private final String etiqueta;

    EstadoMascota(String etiqueta) {
        this.etiqueta = etiqueta;
    }

    /** Texto legible para la interfaz ("Activo", "En tratamiento", ...). */
    public String getEtiqueta() {
        return etiqueta;
    }
}

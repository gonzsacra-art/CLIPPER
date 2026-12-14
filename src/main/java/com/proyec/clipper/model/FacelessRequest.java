package com.proyec.clipper.model;

/** Datos del formulario "Crear video sin cara". */
public class FacelessRequest {

    private String tema = "";
    private String guion = "";
    private int duracion = 45;
    private String voz = "es-PE-AlexNeural";
    private String velocidad = "+0%";

    public String getTema() { return tema; }
    public void setTema(String tema) { this.tema = tema == null ? "" : tema.trim(); }

    public String getGuion() { return guion; }
    public void setGuion(String guion) { this.guion = guion == null ? "" : guion.trim(); }

    public int getDuracion() { return duracion; }
    public void setDuracion(int duracion) { this.duracion = duracion; }

    public String getVoz() { return voz; }
    public void setVoz(String voz) { this.voz = voz; }

    public String getVelocidad() { return velocidad; }
    public void setVelocidad(String velocidad) { this.velocidad = velocidad; }
}

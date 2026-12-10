package com.proyec.clipper.model;

public class ClipRequest {

    private double inicio;
    private double duracion;
    private String modo = "blur";      // blur | negro | crop
    private boolean subtitulos = false;
    private String idioma = "es";
    private String modelo = "small";   // base | small | medium

    public double getInicio() { return inicio; }
    public void setInicio(double inicio) { this.inicio = inicio; }

    public double getDuracion() { return duracion; }
    public void setDuracion(double duracion) { this.duracion = duracion; }

    public String getModo() { return modo; }
    public void setModo(String modo) { this.modo = modo; }

    public boolean isSubtitulos() { return subtitulos; }
    public void setSubtitulos(boolean subtitulos) { this.subtitulos = subtitulos; }

    public String getIdioma() { return idioma; }
    public void setIdioma(String idioma) { this.idioma = idioma; }

    public String getModelo() { return modelo; }
    public void setModelo(String modelo) { this.modelo = modelo; }
}
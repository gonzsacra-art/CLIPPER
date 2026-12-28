package com.proyec.clipper.model;

public class YoutubeRequest {

    private String url;
    private int cantidad = 3;          // cuántos shorts sacar (1-6)
    private int duracion = 45;         // segundos por short (10-60)
    private String modo = "blur";      // blur | negro | crop
    private boolean subtitulos = true;
    private String idioma = "es";
    private String modelo = "small";
    private String carpeta = "";       // opcional: guardar también aquí

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }

    public int getCantidad() { return cantidad; }
    public void setCantidad(int cantidad) { this.cantidad = cantidad; }

    public int getDuracion() { return duracion; }
    public void setDuracion(int duracion) { this.duracion = duracion; }

    public String getModo() { return modo; }
    public void setModo(String modo) { this.modo = modo; }

    public boolean isSubtitulos() { return subtitulos; }
    public void setSubtitulos(boolean subtitulos) { this.subtitulos = subtitulos; }

    public String getIdioma() { return idioma; }
    public void setIdioma(String idioma) { this.idioma = idioma; }

    public String getModelo() { return modelo; }
    public void setModelo(String modelo) { this.modelo = modelo; }

    public String getCarpeta() { return carpeta; }
    public void setCarpeta(String carpeta) { this.carpeta = carpeta; }
}

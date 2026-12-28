package com.proyec.clipper.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Consulta y actualiza yt-dlp (vive en Python, así que se actualiza sin recompilar el proyecto). */
@Service
public class YtDlpService {

    private final String python;

    public YtDlpService(@Value("${clipper.python:python}") String python) {
        this.python = python;
    }

    /** Versión instalada, o null si yt-dlp no está instalado. */
    public String version() {
        try {
            return ejecutar(List.of(python, "-m", "yt_dlp", "--version"), 1).trim();
        } catch (Exception e) {
            return null;
        }
    }

    /** Instala la última versión. Devuelve {antes, despues}. */
    public String[] actualizar() throws Exception {
        String antes = version();
        ejecutar(List.of(python, "-m", "pip", "install", "-U", "yt-dlp[default]"), 5);
        return new String[]{antes, version()};
    }

    private String ejecutar(List<String> cmd, int minutos) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        StringBuilder salida = new StringBuilder();
        Thread lector = new Thread(() -> {
            try {
                salida.append(new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            } catch (Exception ignorada) {
                // el proceso terminó o se canceló
            }
        });
        lector.setDaemon(true);
        lector.start();
        if (!p.waitFor(minutos, TimeUnit.MINUTES)) {
            p.destroyForcibly();
            throw new RuntimeException("Tiempo agotado ejecutando " + cmd.get(0));
        }
        lector.join(2000);
        if (p.exitValue() != 0) {
            String[] l = salida.toString().strip().split("\\R");
            throw new RuntimeException(l[l.length - 1]);
        }
        return salida.toString();
    }
}

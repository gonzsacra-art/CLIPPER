package com.proyec.clipper.service;

import com.proyec.clipper.model.ClipRequest;
import com.proyec.clipper.model.YoutubeRequest;
import com.proyec.clipper.util.FFmpegRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pegas un link de YouTube → descarga el video, busca sus mejores momentos
 * y saca un short vertical de cada uno. Corre en segundo plano (un trabajo a la vez)
 * y la interfaz consulta el avance.
 */
@Service
public class YoutubeService {

    private static final Set<String> HOSTS = Set.of(
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be");

    public static class Trabajo {
        public volatile String estado = "en_cola";   // en_cola | trabajando | listo | error
        public volatile String mensaje = "En cola...";
        public volatile String titulo = "";
        public volatile String error;
        public volatile String guardadoEn = "";
        public final List<Path> clips = new ArrayList<>();
        public final List<String> detalles = new ArrayList<>();
    }

    private final Map<String, Trabajo> trabajos = new ConcurrentHashMap<>();
    private final ExecutorService cola = Executors.newSingleThreadExecutor();
    private final FFmpegRunner runner;
    private final ClipService clipService;
    private final String python;

    public YoutubeService(FFmpegRunner runner, ClipService clipService,
                          @Value("${clipper.python:python}") String python) {
        this.runner = runner;
        this.clipService = clipService;
        this.python = python;
    }

    public String iniciar(YoutubeRequest req) {
        validar(req);
        String id = UUID.randomUUID().toString();
        Trabajo t = new Trabajo();
        trabajos.put(id, t);
        cola.submit(() -> procesar(id, t, req));
        return id;
    }

    public Trabajo estado(String id) {
        Trabajo t = trabajos.get(id);
        if (t == null) {
            throw new IllegalArgumentException("Trabajo no encontrado (quizá ya expiró).");
        }
        return t;
    }

    public Path clip(String id, int n) {
        Trabajo t = estado(id);
        synchronized (t.clips) {
            if (n < 0 || n >= t.clips.size()) {
                throw new IllegalArgumentException("Short no encontrado.");
            }
            return t.clips.get(n);
        }
    }

    private void procesar(String id, Trabajo t, YoutubeRequest req) {
        Path dir = null;
        try {
            t.estado = "trabajando";
            dir = Files.createDirectories(Path.of("storage", "yt_" + id)).toAbsolutePath();
            Path lista = dir.resolve("momentos.txt");
            Path destino = carpetaDestino(req);

            t.mensaje = "Descargando el video de YouTube (puede tardar según su duración)...";
            runner.run(List.of(python, Path.of("scripts", "highlights.py").toAbsolutePath().toString(),
                    req.getUrl().trim(), dir.toString(), String.valueOf(req.getCantidad()),
                    String.valueOf(req.getDuracion()), lista.toString()), null, null, 90);

            List<String> lineas = Files.readAllLines(lista, StandardCharsets.UTF_8);
            Path fuente = Path.of(lineas.get(0));
            t.titulo = lineas.size() > 1 ? lineas.get(1) : "";
            List<String[]> momentos = new ArrayList<>();
            for (int i = 2; i < lineas.size(); i++) {
                if (!lineas.get(i).isBlank()) {
                    momentos.add(lineas.get(i).split("\t"));
                }
            }
            if (momentos.isEmpty()) {
                throw new IllegalStateException("No se encontraron momentos en este video.");
            }

            for (int i = 0; i < momentos.size(); i++) {
                String[] m = momentos.get(i);
                t.mensaje = "Editando short " + (i + 1) + " de " + momentos.size()
                        + (req.isSubtitulos() ? " (con subtítulos)..." : "...");

                ClipRequest cr = new ClipRequest();
                cr.setInicio(Double.parseDouble(m[0]));
                cr.setDuracion(Double.parseDouble(m[1]));
                cr.setModo(req.getModo());
                cr.setSubtitulos(req.isSubtitulos());
                cr.setIdioma(req.getIdioma());
                cr.setModelo(req.getModelo());

                Path salida = clipService.recortar(fuente, cr, "s" + (i + 1));
                if (destino != null) {
                    Files.copy(salida, destino.resolve(nombreSeguro(t.titulo) + " - short " + (i + 1) + ".mp4"),
                            StandardCopyOption.REPLACE_EXISTING);
                    t.guardadoEn = destino.toString();
                }
                synchronized (t.clips) {
                    t.clips.add(salida);
                    t.detalles.add(formatear(cr.getInicio()) + " – "
                            + formatear(cr.getInicio() + cr.getDuracion())
                            + " · " + (m[3].equals("heatmap") ? "más repetido por la gente" : "mayor energía de audio"));
                }
            }
            Files.deleteIfExists(fuente); // ya no hace falta, solo los shorts
            t.estado = "listo";
            t.mensaje = "¡Listo!";
        } catch (Exception e) {
            e.printStackTrace();
            t.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            t.estado = "error";
        }
    }

    private static String nombreSeguro(String titulo) {
        String n = titulo == null ? "" : titulo.replaceAll("[^\\p{L}\\p{N} _-]", "").strip();
        if (n.length() > 60) {
            n = n.substring(0, 60).strip();
        }
        return n.isEmpty() ? "short" : n;
    }

    /** Carpeta elegida por el usuario (opcional). Null si no puso ninguna. */
    private Path carpetaDestino(YoutubeRequest req) throws Exception {
        if (req.getCarpeta() == null || req.getCarpeta().isBlank()) {
            return null;
        }
        return Files.createDirectories(Path.of(req.getCarpeta().trim()));
    }

    private static String formatear(double seg) {
        int s = (int) seg;
        return String.format("%d:%02d", s / 60, s % 60);
    }

    private void validar(YoutubeRequest req) {
        if (req.getUrl() == null || req.getUrl().isBlank()) {
            throw new IllegalArgumentException("Pega un link de YouTube.");
        }
        String host;
        try {
            URI u = URI.create(req.getUrl().trim());
            host = u.getHost() == null ? "" : u.getHost().toLowerCase();
            if (!"https".equals(u.getScheme()) && !"http".equals(u.getScheme())) {
                host = "";
            }
        } catch (Exception e) {
            host = "";
        }
        if (!HOSTS.contains(host)) {
            throw new IllegalArgumentException("Ese link no parece de YouTube.");
        }
        if (req.getCantidad() < 1 || req.getCantidad() > 6) {
            throw new IllegalArgumentException("La cantidad de shorts debe estar entre 1 y 6.");
        }
        if (req.getDuracion() < 10 || req.getDuracion() > 60) {
            throw new IllegalArgumentException("La duración debe estar entre 10 y 60 segundos.");
        }
        if (req.getCarpeta() != null && !req.getCarpeta().isBlank()) {
            try {
                Path c = Path.of(req.getCarpeta().trim());
                if (!c.isAbsolute()) {
                    throw new IllegalArgumentException("La carpeta debe ser una ruta completa, por ejemplo C:\\Users\\TuNombre\\Videos\\Shorts");
                }
            } catch (java.nio.file.InvalidPathException e) {
                throw new IllegalArgumentException("La ruta de la carpeta no es válida.");
            }
        }
        ClipRequest check = new ClipRequest();
        check.setDuracion(req.getDuracion());
        check.setModo(req.getModo());
        check.setIdioma(req.getIdioma());
        check.setModelo(req.getModelo());
        clipService.validarOpciones(check);
    }
}

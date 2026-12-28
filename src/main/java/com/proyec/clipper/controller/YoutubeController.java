package com.proyec.clipper.controller;

import com.proyec.clipper.model.YoutubeRequest;
import com.proyec.clipper.service.YoutubeService;
import com.proyec.clipper.service.YtDlpService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
public class YoutubeController {

    private final YoutubeService service;
    private final YtDlpService ytdlp;

    public YoutubeController(YoutubeService service, YtDlpService ytdlp) {
        this.service = service;
        this.ytdlp = ytdlp;
    }

    /** Empieza el trabajo y devuelve su id. */
    @PostMapping("/api/youtube")
    public Map<String, String> iniciar(@ModelAttribute YoutubeRequest req) {
        return Map.of("id", service.iniciar(req));
    }

    /** Avance del trabajo: estado, mensaje y los shorts ya listos. */
    @GetMapping("/api/youtube/{id}")
    public Map<String, Object> estado(@PathVariable String id) {
        YoutubeService.Trabajo t = service.estado(id);
        Map<String, Object> r = new HashMap<>();
        r.put("estado", t.estado);
        r.put("mensaje", t.mensaje);
        r.put("titulo", t.titulo);
        r.put("error", t.error);
        r.put("guardadoEn", t.guardadoEn);
        synchronized (t.clips) {
            r.put("clips", List.copyOf(t.detalles));
        }
        return r;
    }

    @GetMapping("/api/youtube/{id}/{n}")
    public ResponseEntity<Resource> descargar(@PathVariable String id, @PathVariable int n) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("video/mp4"))
                .header("Content-Disposition", "inline; filename=short_" + (n + 1) + ".mp4")
                .body(new FileSystemResource(service.clip(id, n)));
    }

    /** Versión de yt-dlp instalada (vacía si no está instalado). */
    @GetMapping("/api/ytdlp")
    public Map<String, String> version() {
        String v = ytdlp.version();
        return Map.of("version", v == null ? "" : v);
    }

    /** Actualiza yt-dlp a la última versión. */
    @PostMapping("/api/ytdlp/actualizar")
    public Map<String, String> actualizar() throws Exception {
        String[] v = ytdlp.actualizar();
        return Map.of("antes", v[0] == null ? "" : v[0], "despues", v[1] == null ? "" : v[1]);
    }
}

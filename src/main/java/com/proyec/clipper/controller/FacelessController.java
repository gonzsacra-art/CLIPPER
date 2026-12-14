package com.proyec.clipper.controller;

import com.proyec.clipper.model.FacelessRequest;
import com.proyec.clipper.service.FacelessService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.util.Map;

@RestController
@RequestMapping("/faceless")
public class FacelessController {

    private final FacelessService service;

    public FacelessController(FacelessService service) {
        this.service = service;
    }

    /** Genera el video (tarda uno o dos minutos) y devuelve {"id": "..."}. */
    @PostMapping
    public Map<String, String> crear(@ModelAttribute FacelessRequest req) throws Exception {
        return Map.of("id", service.crear(req));
    }

    @GetMapping("/{id}/video")
    public ResponseEntity<Resource> video(@PathVariable String id) {
        Path p = service.archivo(id, "final.mp4");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("video/mp4"))
                .body(new FileSystemResource(p));
    }

    @GetMapping("/{id}/meta")
    public ResponseEntity<Resource> meta(@PathVariable String id) {
        Path p = service.archivo(id, "meta.json");
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new FileSystemResource(p));
    }
}

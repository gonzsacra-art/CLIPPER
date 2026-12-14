package com.proyec.clipper.controller;

import com.proyec.clipper.service.VocesService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/voces")
public class VocesController {

    private final VocesService service;

    public VocesController(VocesService service) {
        this.service = service;
    }

    /** Lista de voces en español (JSON). */
    @GetMapping
    public ResponseEntity<Resource> lista() throws Exception {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(new FileSystemResource(service.lista()));
    }

    /** Audio de una voz diciendo la frase de prueba. */
    @GetMapping("/muestra")
    public ResponseEntity<Resource> muestra(@RequestParam("voz") String voz,
                                            @RequestParam("texto") String texto) throws Exception {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("audio/mpeg"))
                .body(new FileSystemResource(service.muestra(voz, texto)));
    }
}

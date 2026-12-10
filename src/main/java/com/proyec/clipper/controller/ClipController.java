package com.proyec.clipper.controller;

import com.proyec.clipper.model.ClipRequest;
import com.proyec.clipper.service.ClipService;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.MediaType;

import java.nio.file.Path;

@Controller
public class ClipController {

    private final ClipService service;

    public ClipController(ClipService service) {
        this.service = service;
    }

    @GetMapping("/")
    public String index() {
        return "index";
    }

    @PostMapping("/clip")
    public ResponseEntity<Resource> clip(@RequestParam("video") MultipartFile video,
                                         @ModelAttribute ClipRequest req) throws Exception {
        Path resultado = service.crearClip(video, req);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("video/mp4"))
                .header("Content-Disposition", "attachment; filename=short.mp4")
                .body(new FileSystemResource(resultado));
    }

}
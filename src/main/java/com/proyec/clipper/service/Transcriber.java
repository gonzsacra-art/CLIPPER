package com.proyec.clipper.service;

import org.springframework.stereotype.Service;

import java.nio.file.Path;

@Service
public class Transcriber {

    public void transcribir(Path audio, Path srt, String idioma, String modelo) throws Exception {
        Path script = Path.of("scripts", "transcribe.py").toAbsolutePath();
        Process p = new ProcessBuilder(
                "python", script.toString(),
                audio.toString(), srt.toString(), idioma, modelo)
                .redirectErrorStream(true)
                .inheritIO()
                .start();
        if (p.waitFor() != 0) {
            throw new RuntimeException("La transcripción falló");
        }
    }
}
package com.proyec.clipper.service;

import com.proyec.clipper.util.FFmpegRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.List;

@Service
public class Transcriber {

    private final FFmpegRunner runner;
    private final String python;

    public Transcriber(FFmpegRunner runner, @Value("${clipper.python:python}") String python) {
        this.runner = runner;
        this.python = python;
    }

    public void transcribir(Path audio, Path srt, String idioma, String modelo) throws Exception {
        Path script = Path.of("scripts", "transcribe.py").toAbsolutePath();
        // 60 min: la primera vez faster-whisper descarga el modelo
        runner.run(List.of(python, script.toString(),
                audio.toString(), srt.toString(), idioma, modelo), null, null, 60);
    }
}

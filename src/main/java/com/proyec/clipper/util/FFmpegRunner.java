package com.proyec.clipper.util;

import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.util.List;

@Component
public class FFmpegRunner {

    public void run(List<String> command) throws Exception {
        run(command, null);
    }

    public void run(List<String> command, Path carpeta) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .inheritIO();
        if (carpeta != null) {
            pb.directory(carpeta.toFile());
        }
        Process p = pb.start();
        if (p.waitFor() != 0) {
            throw new RuntimeException("FFmpeg falló");
        }
    }
}
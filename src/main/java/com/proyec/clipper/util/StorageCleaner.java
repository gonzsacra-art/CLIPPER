package com.proyec.clipper.util;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Borra de storage/ lo que tenga más de 2 horas para que la carpeta no crezca sin límite. */
@Component
public class StorageCleaner {

    private static final Duration MAXIMA_EDAD = Duration.ofHours(2);

    @Scheduled(initialDelay = 60_000, fixedDelay = 30 * 60_000)
    public void limpiar() {
        Path storage = Path.of("storage").toAbsolutePath();
        if (!Files.isDirectory(storage)) {
            return;
        }
        Instant limite = Instant.now().minus(MAXIMA_EDAD);
        try (Stream<Path> hijos = Files.list(storage)) {
            for (Path p : hijos.toList()) {
                if (antiguo(p, limite)) {
                    borrar(p);
                }
            }
        } catch (IOException e) {
            System.err.println("No se pudo limpiar storage: " + e.getMessage());
        }
    }

    private boolean antiguo(Path p, Instant limite) {
        try {
            return Files.getLastModifiedTime(p).toInstant().isBefore(limite);
        } catch (IOException e) {
            return false;
        }
    }

    private void borrar(Path raiz) {
        try (Stream<Path> todo = Files.walk(raiz)) {
            List<Path> orden = todo.sorted(Comparator.reverseOrder()).toList();
            for (Path p : orden) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            System.err.println("No se pudo borrar " + raiz + ": " + e.getMessage());
        }
    }
}

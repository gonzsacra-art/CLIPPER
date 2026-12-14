package com.proyec.clipper.util;

import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Ejecuta procesos externos (ffmpeg, python...). Muestra la salida en la consola
 * y, si algo falla, lanza una excepción con las últimas líneas para que el
 * mensaje llegue a la interfaz en lugar de un simple "falló".
 */
@Component
public class FFmpegRunner {

    private static final int LINEAS_DE_ERROR = 12;

    public void run(List<String> command) throws Exception {
        run(command, null, null, 30);
    }

    public void run(List<String> command, Path carpeta) throws Exception {
        run(command, carpeta, null, 30);
    }

    /**
     * @param env     variables de entorno extra (puede ser null)
     * @param minutos tiempo máximo antes de cancelar el proceso
     */
    public void run(List<String> command, Path carpeta, Map<String, String> env, int minutos) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command).redirectErrorStream(true);
        if (carpeta != null) {
            pb.directory(carpeta.toFile());
        }
        if (env != null) {
            pb.environment().putAll(env);
        }
        pb.environment().putIfAbsent("PYTHONIOENCODING", "utf-8");

        Process p = pb.start();
        Deque<String> ultimas = new ArrayDeque<>();

        Thread lector = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String linea;
                while ((linea = br.readLine()) != null) {
                    System.out.println("[" + command.get(0) + "] " + linea);
                    synchronized (ultimas) {
                        ultimas.addLast(linea);
                        if (ultimas.size() > LINEAS_DE_ERROR) {
                            ultimas.removeFirst();
                        }
                    }
                }
            } catch (Exception ignorada) {
                // el proceso terminó o se canceló
            }
        }, "salida-" + command.get(0));
        lector.setDaemon(true);
        lector.start();

        if (!p.waitFor(minutos, TimeUnit.MINUTES)) {
            p.destroyForcibly();
            throw new RuntimeException("Tiempo agotado (" + minutos + " min) ejecutando " + command.get(0));
        }
        lector.join(2000);

        if (p.exitValue() != 0) {
            throw new RuntimeException(mensajeDeError(command.get(0), ultimas));
        }
    }

    private String mensajeDeError(String programa, Deque<String> ultimas) {
        String detalle;
        synchronized (ultimas) {
            // los scripts de Python imprimen "ERROR: mensaje" cuando algo se puede explicar
            detalle = ultimas.stream()
                    .filter(l -> l.startsWith("ERROR: "))
                    .map(l -> l.substring(7))
                    .reduce((a, b) -> b)
                    .orElse(String.join("\n", ultimas));
        }
        if (detalle.isBlank()) {
            detalle = "sin detalles (revisa que '" + programa + "' esté instalado y en el PATH)";
        }
        return programa + " falló: " + detalle;
    }
}

package com.proyec.clipper.service;

import com.proyec.clipper.model.FacelessRequest;
import com.proyec.clipper.util.FFmpegRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

/** Genera videos sin cara ejecutando scripts/faceless.py. */
@Service
public class FacelessService {

    private static final Set<String> EXTENSIONES = Set.of("mp4", "mov", "webm", "mkv", "png", "jpg", "jpeg", "webp");
    private static final Set<String> AJUSTES = Set.of("llenar", "blur");
    private static final Pattern VOZ = Pattern.compile("[a-z]{2,3}-[A-Z]{2,4}-[A-Za-z]+Neural");
    private static final Pattern VELOCIDAD = Pattern.compile("[+-]\\d{1,2}%");

    private final FFmpegRunner runner;
    private final String python;
    private final String musica;
    // un video a la vez: es pesado y los modelos gratis tienen límites
    private final Semaphore cupo = new Semaphore(1);

    public FacelessService(FFmpegRunner runner,
                           @Value("${clipper.python:python}") String python,
                           @Value("${clipper.musica:}") String musica) {
        this.runner = runner;
        this.python = python;
        this.musica = musica;
    }

    /** Crea el video y devuelve su id. */
    public String crear(FacelessRequest req) throws Exception {
        validar(req);
        if (!cupo.tryAcquire()) {
            throw new IllegalStateException("Ya hay un video en proceso. Espera a que termine.");
        }
        try {
            String id = UUID.randomUUID().toString();
            Path dir = Files.createDirectories(carpeta(id));
            Path salida = dir.resolve("final.mp4");
            Path script = Path.of("scripts", "faceless.py").toAbsolutePath();

            // se usa la forma --opcion=valor para que un texto que empiece con "-" no se confunda con una opción
            List<String> cmd = new ArrayList<>(List.of(
                    python, script.toString(),
                    "--work=" + dir,
                    "--out=" + salida,
                    "--tema=" + req.getTema(),
                    "--duracion=" + req.getDuracion(),
                    "--voz=" + req.getVoz(),
                    "--velocidad=" + req.getVelocidad(),
                    "--tts=edge"));

            if (!req.getGuion().isBlank()) {
                Path guion = dir.resolve("guion.txt");
                Files.writeString(guion, req.getGuion(), StandardCharsets.UTF_8);
                cmd.add("--guion-file=" + guion);
            }
            List<MultipartFile> clips = clipsValidos(req);
            if (!clips.isEmpty()) {
                // los clips propios se guardan en orden dentro de la carpeta del video
                Path carpetaClips = Files.createDirectories(dir.resolve("clips"));
                int n = 0;
                for (MultipartFile c : clips) {
                    Path destino = carpetaClips.resolve(String.format("clip_%02d.%s", n++, extension(c.getOriginalFilename())));
                    c.transferTo(destino);
                    cmd.add("--clip=" + destino);
                }
                cmd.add("--ajuste=" + req.getAjuste());
            }
            if (musica != null && !musica.isBlank() && Files.exists(Path.of(musica))) {
                cmd.add("--musica=" + Path.of(musica).toAbsolutePath());
            }

            runner.run(cmd, null, null, 25);

            if (!Files.exists(salida)) {
                throw new IllegalStateException("El video no se generó.");
            }
            Files.deleteIfExists(dir.resolve("guion.txt"));
            return id;
        } finally {
            cupo.release();
        }
    }

    /** Ruta de un archivo de un video ya generado; valida que el id sea un UUID. */
    public Path archivo(String id, String nombre) {
        Path p;
        try {
            p = carpeta(UUID.fromString(id).toString()).resolve(nombre);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Video no válido.");
        }
        if (!Files.isRegularFile(p)) {
            throw new IllegalArgumentException("El video ya no existe (se borra pasadas 2 horas).");
        }
        return p;
    }

    private List<MultipartFile> clipsValidos(FacelessRequest req) {
        return req.getClips().stream().filter(c -> c != null && !c.isEmpty()).toList();
    }

    /** Extensión permitida del archivo subido (en minúsculas) o error si no es un formato válido. */
    private static String extension(String nombre) {
        String n = nombre == null ? "" : nombre;
        int punto = n.lastIndexOf('.');
        String ext = punto >= 0 ? n.substring(punto + 1).toLowerCase(Locale.ROOT) : "";
        if (!EXTENSIONES.contains(ext)) {
            throw new IllegalArgumentException("Formato no permitido: " + n
                    + " (usa mp4, mov, webm, mkv, png, jpg o webp).");
        }
        return ext;
    }

    private Path carpeta(String id) {
        // directamente dentro de storage/ para que StorageCleaner lo borre a las 2 horas
        return Path.of("storage", "faceless_" + id).toAbsolutePath();
    }

    private void validar(FacelessRequest req) {
        if (req.getTema().isBlank() && req.getGuion().isBlank()) {
            throw new IllegalArgumentException("Escribe un tema o pega un guion.");
        }
        if (req.getTema().length() > 200) {
            throw new IllegalArgumentException("El tema es demasiado largo (máximo 200 caracteres).");
        }
        if (req.getGuion().length() > 5000) {
            throw new IllegalArgumentException("El guion es demasiado largo (máximo 5000 caracteres).");
        }
        if (req.getDuracion() < 15 || req.getDuracion() > 90) {
            throw new IllegalArgumentException("La duración debe estar entre 15 y 90 segundos.");
        }
        if (!VOZ.matcher(req.getVoz()).matches()) {
            throw new IllegalArgumentException("Voz no válida.");
        }
        List<MultipartFile> clips = clipsValidos(req);
        if (!clips.isEmpty()) {
            if (clips.size() > 30) {
                throw new IllegalArgumentException("Máximo 30 videos o imágenes.");
            }
            if (req.getGuion().isBlank()) {
                throw new IllegalArgumentException("Con tus propios videos debes pegar el guion.");
            }
            if (req.getAjuste() == null || !AJUSTES.contains(req.getAjuste())) {
                throw new IllegalArgumentException("Ajuste de video no válido.");
            }
            for (MultipartFile c : clips) {
                extension(c.getOriginalFilename());
            }
        }
        if (!VELOCIDAD.matcher(req.getVelocidad()).matches()) {
            throw new IllegalArgumentException("Velocidad no válida.");
        }
    }
}

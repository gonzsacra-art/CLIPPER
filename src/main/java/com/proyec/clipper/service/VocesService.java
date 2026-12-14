package com.proyec.clipper.service;

import com.proyec.clipper.util.FFmpegRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/** Lista las voces en español y genera muestras cortas para escucharlas (scripts/voces.py). */
@Service
public class VocesService {

    private static final Pattern VOZ = Pattern.compile("[a-z]{2,3}-[A-Z]{2,4}-[A-Za-z]+Neural");

    private final FFmpegRunner runner;
    private final String python;

    public VocesService(FFmpegRunner runner, @Value("${clipper.python:python}") String python) {
        this.runner = runner;
        this.python = python;
    }

    /** Archivo JSON con la lista de voces (se guarda unas horas en storage/). */
    public Path lista() throws Exception {
        Path json = carpeta().resolve("voces.json");
        if (!Files.isRegularFile(json)) {
            Path tmp = carpeta().resolve("voces." + UUID.randomUUID() + ".part");
            runner.run(List.of(python, script().toString(), "listar", "--out=" + tmp), null, null, 2);
            Files.move(tmp, json, StandardCopyOption.REPLACE_EXISTING);
        }
        return json;
    }

    /** Audio mp3 de la voz diciendo el texto; si ya existe, se reutiliza. */
    public Path muestra(String voz, String texto) throws Exception {
        if (voz == null || !VOZ.matcher(voz).matches()) {
            throw new IllegalArgumentException("Voz no válida.");
        }
        String frase = texto == null ? "" : texto.trim();
        if (frase.isEmpty() || frase.length() > 200) {
            throw new IllegalArgumentException("La frase debe tener entre 1 y 200 caracteres.");
        }
        String clave = hash(voz + "|" + frase);
        Path mp3 = carpeta().resolve("voz_" + clave + ".mp3");
        if (!Files.isRegularFile(mp3)) {
            Path tmp = carpeta().resolve("voz_" + clave + "." + UUID.randomUUID() + ".part");
            runner.run(List.of(python, script().toString(), "muestra",
                    "--voz=" + voz, "--texto=" + frase, "--out=" + tmp), null, null, 2);
            Files.move(tmp, mp3, StandardCopyOption.REPLACE_EXISTING);
        }
        return mp3;
    }

    private Path carpeta() throws Exception {
        return Files.createDirectories(Path.of("storage").toAbsolutePath());
    }

    private Path script() {
        return Path.of("scripts", "voces.py").toAbsolutePath();
    }

    private String hash(String s) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(d).substring(0, 20);
    }
}

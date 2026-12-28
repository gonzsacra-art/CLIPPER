package com.proyec.clipper.service;

import com.proyec.clipper.model.ClipRequest;
import com.proyec.clipper.util.FFmpegRunner;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class ClipService {

    private static final Set<String> MODOS = Set.of("blur", "negro", "crop");
    private static final Set<String> MODELOS = Set.of("base", "small", "medium");
    private static final Set<String> IDIOMAS = Set.of("es", "en", "pt");

    private final FFmpegRunner ffmpeg;
    private final Transcriber transcriber;

    public ClipService(FFmpegRunner ffmpeg, Transcriber transcriber) {
        this.ffmpeg = ffmpeg;
        this.transcriber = transcriber;
    }

    public Path crearClip(MultipartFile video, ClipRequest req) throws Exception {
        validar(video, req);

        Path dir = Files.createDirectories(Path.of("storage")).toAbsolutePath();
        String id = UUID.randomUUID().toString();
        Path entrada = dir.resolve(id + ".mp4");
        try {
            video.transferTo(entrada);
            return recortar(entrada, req, id);
        } finally {
            Files.deleteIfExists(entrada);
        }
    }

    /**
     * Recorta [inicio, inicio+duracion] de un video que ya está en storage/ y lo deja
     * en vertical 1080x1920 (con subtítulos si se pidió). No borra el video de entrada.
     */
    public Path recortar(Path entrada, ClipRequest req, String id) throws Exception {
        validarOpciones(req);

        Path dir = entrada.toAbsolutePath().getParent();
        Path audio = dir.resolve(id + ".wav");
        Path srt = dir.resolve(id + ".srt");
        Path salida = dir.resolve("clip_" + id + ".mp4");

        try {
            String inicio = String.valueOf(req.getInicio());
            String dur = String.valueOf(Math.min(req.getDuracion(), 60));
            String filtro = construirFiltro(req.getModo());

            if (req.isSubtitulos()) {
                ffmpeg.run(List.of("ffmpeg", "-y", "-ss", inicio, "-t", dur,
                        "-i", entrada.toString(),
                        "-vn", "-ac", "1", "-ar", "16000",
                        audio.toString()));

                transcriber.transcribir(audio, srt, req.getIdioma(), req.getModelo());

                if (Files.exists(srt) && Files.size(srt) > 0) {
                    filtro += ",subtitles=" + srt.getFileName()
                            + ":charenc=UTF-8"
                            + ":force_style='FontName=Arial,FontSize=14,Bold=1,"
                            + "PrimaryColour=&H00FFFFFF,OutlineColour=&H00000000,"
                            + "BorderStyle=1,Outline=2,Alignment=2,MarginV=60'";
                }
            }

            ffmpeg.run(List.of("ffmpeg", "-y", "-ss", inicio, "-t", dur,
                    "-i", entrada.getFileName().toString(),
                    "-vf", filtro,
                    "-c:v", "libx264", "-crf", "18",
                    "-c:a", "aac", "-movflags", "+faststart",
                    salida.getFileName().toString()), dir);
            return salida;
        } finally {
            // el audio y el srt ya no hacen falta
            Files.deleteIfExists(audio);
            Files.deleteIfExists(srt);
        }
    }

    private void validar(MultipartFile video, ClipRequest req) {
        if (video == null || video.isEmpty()) {
            throw new IllegalArgumentException("Selecciona un video.");
        }
        validarOpciones(req);
    }

    public void validarOpciones(ClipRequest req) {
        if (req.getDuracion() <= 0) {
            throw new IllegalArgumentException("La duración debe ser mayor a 0");
        }
        if (req.getInicio() < 0) {
            throw new IllegalArgumentException("El inicio no puede ser negativo.");
        }
        if (!MODOS.contains(req.getModo())) {
            throw new IllegalArgumentException("Modo de formato no válido.");
        }
        if (!MODELOS.contains(req.getModelo())) {
            throw new IllegalArgumentException("Modelo de transcripción no válido.");
        }
        if (!IDIOMAS.contains(req.getIdioma())) {
            throw new IllegalArgumentException("Idioma no válido.");
        }
    }

    private String construirFiltro(String modo) {
        return switch (modo == null ? "blur" : modo) {
            case "crop" ->
                    "crop=ih*9/16:ih,scale=1080:1920,setsar=1";
            case "negro" ->
                    "scale=1080:1920:force_original_aspect_ratio=decrease,"
                            + "pad=1080:1920:(ow-iw)/2:(oh-ih)/2:black,setsar=1";
            default ->
                    "split=2[bg][fg];"
                            + "[bg]scale=1080:1920:force_original_aspect_ratio=increase,"
                            + "crop=1080:1920,boxblur=25:5[bgb];"
                            + "[fg]scale=1080:1920:force_original_aspect_ratio=decrease[fgs];"
                            + "[bgb][fgs]overlay=(W-w)/2:(H-h)/2,setsar=1";
        };
    }
}

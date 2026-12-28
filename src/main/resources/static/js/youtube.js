(() => {
    const $ = (id) => document.getElementById(id);
    const PANELES = ["panelYoutube", "panelClip", "panelFaceless", "panelVoces"];
    const TABS = ["tabYoutube", "tabClip", "tabFaceless", "tabVoces"];

    // Mostrar este panel al entrar a la pestaña; ocultarlo cuando se elige otra.
    $("tabYoutube").addEventListener("click", () => {
        PANELES.forEach((p) => $(p).classList.toggle("hidden", p !== "panelYoutube"));
        TABS.forEach((t) => $(t).classList.toggle("activa", t === "tabYoutube"));
    });
    for (const id of ["tabClip", "tabFaceless", "tabVoces"]) {
        $(id).addEventListener("click", () => {
            $("panelYoutube").classList.add("hidden");
            $("tabYoutube").classList.remove("activa");
        });
    }

    // las opciones de idioma/precisión solo importan con subtítulos
    const subsOpc = () => $("ySubsOpc").classList.toggle("oculto", !$("ySubs").checked);
    $("ySubs").addEventListener("change", subsOpc);
    subsOpc();

    // la carpeta elegida se recuerda en este navegador
    try { $("yCarpeta").value = localStorage.getItem("clipperCarpeta") || ""; } catch (e) { /* sin almacenamiento */ }

    // ---- yt-dlp: ver versión y actualizar
    async function cargarVersion() {
        try {
            const r = await fetch("/api/ytdlp");
            const { version } = await r.json();
            $("yVersion").textContent = version ? "yt-dlp: versión " + version : "yt-dlp no está instalado";
        } catch (e) {
            $("yVersion").textContent = "yt-dlp: no se pudo comprobar";
        }
    }
    cargarVersion();

    $("yActualizar").onclick = async () => {
        $("yActualizar").disabled = true;
        $("yVersion").textContent = "Actualizando yt-dlp... (puede tardar un minuto)";
        try {
            const r = await fetch("/api/ytdlp/actualizar", { method: "POST" });
            if (!r.ok) throw new Error(await leerError(r));
            const { antes, despues } = await r.json();
            $("yVersion").textContent = antes && antes === despues
                ? "yt-dlp ya estaba al día (versión " + despues + ")"
                : "yt-dlp actualizado a la versión " + despues;
        } catch (e) {
            $("yVersion").textContent = "No se pudo actualizar: " + e.message;
        } finally {
            $("yActualizar").disabled = false;
        }
    };

    const error = (msg) => {
        $("yError").textContent = msg || "";
        $("yError").classList.toggle("hidden", !msg);
    };

    async function leerError(resp) {
        try {
            const j = await resp.json();
            if (j.error) return j.error;
        } catch (e) { /* sin cuerpo JSON */ }
        return "El servidor respondió con error " + resp.status;
    }

    function mostrarShorts(id, titulo, detalles, guardadoEn) {
        $("yTitulo").textContent = titulo ? "Tus shorts · " + titulo : "Tus shorts";
        const lista = $("yLista");
        lista.innerHTML = "";
        detalles.forEach((d, i) => {
            const url = `/api/youtube/${id}/${i}`;
            const item = document.createElement("div");
            item.className = "short-item";
            const v = document.createElement("video");
            v.controls = true;
            v.preload = "metadata";
            v.src = url;
            const p = document.createElement("p");
            p.textContent = `Short ${i + 1} · ${d}`;
            const a = document.createElement("a");
            a.className = "btn primary";
            a.href = url;
            a.download = `short_${i + 1}.mp4`;
            a.textContent = "⬇ Descargar";
            // Chrome/Edge: deja elegir dónde guardar. Otros navegadores: descarga normal.
            a.addEventListener("click", async (ev) => {
                if (!window.showSaveFilePicker) return;
                ev.preventDefault();
                try {
                    const h = await window.showSaveFilePicker({
                        suggestedName: `short_${i + 1}.mp4`,
                        types: [{ description: "Video MP4", accept: { "video/mp4": [".mp4"] } }],
                    });
                    const w = await h.createWritable();
                    await (await fetch(url)).body.pipeTo(w);
                    a.textContent = "✅ Guardado";
                } catch (e) {
                    if (e.name !== "AbortError") error("No se pudo guardar: " + e.message);
                }
            });
            item.append(v, p, a);
            lista.append(item);
        });
        if (guardadoEn) {
            const nota = document.createElement("p");
            nota.className = "nota";
            nota.textContent = "📁 También se guardaron en: " + guardadoEn;
            lista.after(nota);
        }
        $("yResultado").classList.remove("hidden");
    }

    $("yGenerar").onclick = async () => {
        error("");
        const url = $("yUrl").value.trim();
        if (!url) return error("Pega un link de YouTube.");

        const elegido = (n) => document.querySelector(`input[name="${n}"]:checked`).value;
        const datos = new URLSearchParams({
            url,
            cantidad: elegido("yCantidad"),
            duracion: elegido("yDuracion"),
            modo: elegido("yModo"),
            subtitulos: $("ySubs").checked,
            idioma: elegido("yIdioma"),
            modelo: elegido("yModelo"),
            carpeta: $("yCarpeta").value.trim(),
        });
        try { localStorage.setItem("clipperCarpeta", $("yCarpeta").value.trim()); } catch (e) { /* sin almacenamiento */ }

        $("yGenerar").disabled = true;
        $("yResultado").classList.add("hidden");
        document.querySelectorAll("#yResultado .nota").forEach((n) => n.remove());
        $("yProcesando").classList.remove("hidden");
        $("yMensaje").textContent = "Iniciando...";

        try {
            const resp = await fetch("/api/youtube", { method: "POST", body: datos });
            if (!resp.ok) throw new Error(await leerError(resp));
            const { id } = await resp.json();

            // consulta el avance cada 2 s hasta que termine
            while (true) {
                await new Promise((r) => setTimeout(r, 2000));
                const r = await fetch("/api/youtube/" + id);
                if (!r.ok) throw new Error(await leerError(r));
                const t = await r.json();
                if (t.estado === "error") throw new Error(t.error || "Algo falló.");
                $("yMensaje").textContent = t.mensaje;
                if (t.estado === "listo") {
                    mostrarShorts(id, t.titulo, t.clips, t.guardadoEn);
                    $("yResultado").scrollIntoView({ behavior: "smooth" });
                    break;
                }
            }
        } catch (e) {
            let extra = "";
            if (/403|yt.?dlp|download|descarg/i.test(e.message)) {
                extra = " — Prueba el botón «Actualizar yt-dlp» de abajo y vuelve a intentar.";
            }
            error("No se pudieron generar los shorts: " + e.message + extra);
        } finally {
            $("yProcesando").classList.add("hidden");
            $("yGenerar").disabled = false;
        }
    };
})();

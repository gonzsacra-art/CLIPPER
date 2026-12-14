(() => {
    const $ = (id) => document.getElementById(id);

    // ---- pestañas
    function mostrar(panel) {
        const faceless = panel === "faceless";
        $("panelClip").classList.toggle("hidden", faceless);
        $("panelFaceless").classList.toggle("hidden", !faceless);
        $("tabClip").classList.toggle("activa", !faceless);
        $("tabFaceless").classList.toggle("activa", faceless);
    }
    $("tabClip").onclick = () => mostrar("clip");
    $("tabFaceless").onclick = () => mostrar("faceless");

    // ---- modo: automático o con mis propios videos/imágenes
    const modoPropios = () => document.querySelector('input[name="fModo"]:checked').value === "propios";
    document.querySelectorAll('input[name="fModo"]').forEach((r) => {
        r.onchange = () => $("fClipsBox").classList.toggle("hidden", !modoPropios());
    });

    // ---- generar video
    const error = (msg) => {
        $("fError").textContent = msg;
        $("fError").classList.remove("hidden");
    };

    async function mensajeDeError(resp) {
        try {
            const j = await resp.json();
            if (j && j.error) return j.error;
        } catch (e) { /* la respuesta no era JSON */ }
        return "El servidor respondió con error " + resp.status;
    }

    $("btnFaceless").onclick = async () => {
        $("fError").classList.add("hidden");
        const tema = $("fTema").value.trim();
        const guion = $("fGuion").value.trim();
        if (!tema && !guion) {
            error("Escribe un tema o pega un guion.");
            return;
        }

        const datos = new FormData();
        datos.append("tema", tema);
        datos.append("guion", guion);
        datos.append("voz", $("fVoz").value);
        datos.append("velocidad", $("fVelocidad").value);
        datos.append("duracion", $("fDuracion").value);
        if (modoPropios()) {
            const archivos = $("fClips").files;
            if (!guion) {
                error("Con tus propios videos debes pegar el guion.");
                return;
            }
            if (!archivos.length) {
                error("Selecciona al menos un video o una imagen.");
                return;
            }
            for (const f of archivos) datos.append("clips", f);
            datos.append("ajuste", $("fAjuste").value);
        }

        $("fResultado").classList.add("hidden");
        $("fProcesando").classList.remove("hidden");
        $("btnFaceless").disabled = true;

        try {
            const resp = await fetch("/faceless", { method: "POST", body: datos });
            if (!resp.ok) throw new Error(await mensajeDeError(resp));
            const { id } = await resp.json();

            const url = "/faceless/" + encodeURIComponent(id) + "/video";
            $("fVideo").src = url;
            $("fDescargar").href = url;

            const m = await fetch("/faceless/" + encodeURIComponent(id) + "/meta");
            if (m.ok) mostrarMeta(await m.json());

            $("fResultado").classList.remove("hidden");
            $("fResultado").scrollIntoView({ behavior: "smooth" });
        } catch (e) {
            error("No se pudo generar el video: " + e.message);
        } finally {
            $("fProcesando").classList.add("hidden");
            $("btnFaceless").disabled = false;
        }
    };

    function mostrarMeta(meta) {
        const hashtags = Array.isArray(meta.hashtags) ? meta.hashtags.join(" ") : "";
        $("fTitulo").textContent = meta.titulo || "";
        $("fDescripcion").textContent = meta.descripcion || "";
        $("fHashtags").textContent = hashtags;
        $("fMeta").classList.toggle("hidden", !(meta.titulo || meta.descripcion || hashtags));
    }

    $("fCopiar").onclick = async () => {
        const texto = [$("fTitulo").textContent, $("fDescripcion").textContent, $("fHashtags").textContent]
            .filter(Boolean).join("\n\n");
        try {
            await navigator.clipboard.writeText(texto);
            $("fCopiar").textContent = "¡Copiado!";
            setTimeout(() => { $("fCopiar").textContent = "Copiar título, descripción y hashtags"; }, 1800);
        } catch (e) {
            error("No se pudo copiar. Selecciona el texto y cópialo a mano.");
        }
    };
})();

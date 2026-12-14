(() => {
    const $ = (id) => document.getElementById(id);
    const audio = new Audio();
    let voces = [];
    let detener = false;
    let urlActual = null;

    // ---- pestaña (las otras dos las maneja faceless.js; aquí solo se oculta este panel)
    $("tabVoces").addEventListener("click", () => {
        $("panelClip").classList.add("hidden");
        $("panelFaceless").classList.add("hidden");
        $("panelVoces").classList.remove("hidden");
        $("tabClip").classList.remove("activa");
        $("tabFaceless").classList.remove("activa");
        $("tabVoces").classList.add("activa");
        if (!voces.length) cargarLista();
    });
    for (const id of ["tabClip", "tabFaceless"]) {
        $(id).addEventListener("click", () => {
            $("panelVoces").classList.add("hidden");
            $("tabVoces").classList.remove("activa");
            pararTodo();
        });
    }

    const error = (msg) => {
        $("vError").textContent = msg;
        $("vError").classList.toggle("hidden", !msg);
    };

    async function mensajeDeError(resp) {
        try {
            const j = await resp.json();
            if (j && j.error) return j.error;
        } catch (e) { /* no era JSON */ }
        return "El servidor respondió con error " + resp.status;
    }

    // ---- lista de voces
    async function cargarLista() {
        error("");
        $("vEstado").textContent = "Cargando voces...";
        try {
            const r = await fetch("/voces");
            if (!r.ok) throw new Error(await mensajeDeError(r));
            voces = await r.json();
            const paises = [...new Set(voces.map((v) => v.pais))];
            for (const p of paises) $("vPais").add(new Option(p, p));
            dibujar();
        } catch (e) {
            error("No se pudo cargar la lista de voces: " + e.message);
            $("vEstado").textContent = "";
        }
    }

    function visibles() {
        const pais = $("vPais").value;
        const genero = $("vGenero").value;
        return voces.filter((v) => (!pais || v.pais === pais) && (!genero || v.genero === genero));
    }

    function dibujar() {
        const lista = $("vLista");
        lista.replaceChildren();
        const vs = visibles();
        $("vEstado").textContent = vs.length + " voces";
        for (const v of vs) {
            const fila = document.createElement("div");
            fila.className = "voz-fila";
            fila.dataset.id = v.id;

            const nombre = document.createElement("span");
            nombre.className = "voz-nombre";
            nombre.textContent = v.nombre;

            const info = document.createElement("span");
            info.className = "voz-info";
            info.textContent = v.pais + " · " + v.genero;

            const play = document.createElement("button");
            play.type = "button";
            play.className = "btn secondary";
            play.textContent = "▶";
            play.onclick = () => { detener = false; reproducir(v); };

            const usar = document.createElement("button");
            usar.type = "button";
            usar.className = "btn secondary";
            usar.textContent = "Usar";
            usar.onclick = () => usarVoz(v);

            fila.append(nombre, info, play, usar);
            lista.append(fila);
        }
    }
    $("vPais").onchange = dibujar;
    $("vGenero").onchange = dibujar;

    // ---- reproducir
    function filaDe(v) {
        return $("vLista").querySelector('[data-id="' + v.id + '"]');
    }

    function esperarFin() {
        return new Promise((resolve) => {
            const fin = () => {
                audio.removeEventListener("ended", fin);
                audio.removeEventListener("pause", fin);
                audio.removeEventListener("error", fin);
                resolve();
            };
            audio.addEventListener("ended", fin);
            audio.addEventListener("pause", fin);
            audio.addEventListener("error", fin);
        });
    }

    async function reproducir(v) {
        error("");
        const frase = $("vFrase").value.trim();
        if (!frase) {
            error("Escribe una frase de prueba.");
            return;
        }
        const fila = filaDe(v);
        document.querySelectorAll(".voz-fila.sonando").forEach((f) => f.classList.remove("sonando"));
        if (fila) {
            fila.classList.add("sonando");
            fila.scrollIntoView({ block: "nearest" });
        }
        try {
            audio.pause();
            const r = await fetch("/voces/muestra?voz=" + encodeURIComponent(v.id)
                + "&texto=" + encodeURIComponent(frase));
            if (!r.ok) throw new Error(await mensajeDeError(r));
            const blob = await r.blob();
            if (detener) return;
            if (urlActual) URL.revokeObjectURL(urlActual);
            urlActual = URL.createObjectURL(blob);
            audio.src = urlActual;
            const fin = esperarFin();
            await audio.play();
            await fin;
        } catch (e) {
            error("No se pudo reproducir " + v.nombre + ": " + e.message);
            detener = true;
        } finally {
            if (fila) fila.classList.remove("sonando");
        }
    }

    function pararTodo() {
        detener = true;
        audio.pause();
        $("vTodas").classList.remove("hidden");
        $("vParar").classList.add("hidden");
    }

    $("vTodas").onclick = async () => {
        detener = false;
        $("vTodas").classList.add("hidden");
        $("vParar").classList.remove("hidden");
        for (const v of visibles()) {
            if (detener) break;
            await reproducir(v);
        }
        $("vTodas").classList.remove("hidden");
        $("vParar").classList.add("hidden");
    };
    $("vParar").onclick = pararTodo;

    // ---- elegir voz para "Crear desde un tema"
    function usarVoz(v) {
        const sel = $("fVoz");
        if (![...sel.options].some((o) => o.value === v.id)) {
            sel.add(new Option(v.pais + ": " + v.nombre + " (" + v.genero + ")", v.id));
        }
        sel.value = v.id;
        $("vEstado").textContent = "Voz elegida: " + v.nombre + " (" + v.pais + "). Ya la puedes usar en «Crear desde un tema».";
    }
})();

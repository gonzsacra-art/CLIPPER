const $ = (id) => document.getElementById(id);

const input = $("video");
const player = $("player");
const inicio = $("inicio");
const fin = $("fin");
const MAX = 60;
let archivo = null;

input.addEventListener("change", () => {
    archivo = input.files[0];
    if (!archivo) return;
    $("fileName").textContent = archivo.name;
    player.src = URL.createObjectURL(archivo);
    $("editor").classList.remove("hidden");
    $("resultado").classList.add("hidden");
    ocultarError();
});

player.addEventListener("loadedmetadata", () => {
    inicio.value = 0;
    fin.value = Math.min(MAX, player.duration).toFixed(1);
    actualizar();
});

$("btnStart").onclick = () => { inicio.value = player.currentTime.toFixed(1); actualizar(); };
$("btnEnd").onclick = () => { fin.value = player.currentTime.toFixed(1); actualizar(); };
inicio.oninput = actualizar;
fin.oninput = actualizar;

$("btnPreview").onclick = () => {
    player.currentTime = parseFloat(inicio.value);
    player.play();
    const limite = parseFloat(fin.value);
    const vigilar = () => {
        if (player.currentTime >= limite) {
            player.pause();
            player.removeEventListener("timeupdate", vigilar);
        }
    };
    player.addEventListener("timeupdate", vigilar);
};

function duracion() {
    return parseFloat(fin.value) - parseFloat(inicio.value);
}

function actualizar() {
    const d = duracion();
    $("duracionTxt").textContent = (isNaN(d) ? 0 : d).toFixed(1) + " s";
    const aviso = $("aviso");
    if (d > MAX) {
        aviso.textContent = "El clip supera 60 s: se recortará automáticamente a 60 s.";
        aviso.classList.remove("hidden");
    } else if (d <= 0) {
        aviso.textContent = "El fin debe ser mayor que el inicio.";
        aviso.classList.remove("hidden");
    } else {
        aviso.classList.add("hidden");
    }
    $("btnGenerar").disabled = d <= 0;
}

$("btnGenerar").onclick = async () => {
    ocultarError();
    const d = Math.min(duracion(), MAX);
    const datos = new FormData();
    datos.append("video", archivo);
    datos.append("inicio", inicio.value);
    datos.append("duracion", d);
    datos.append("modo", $("modo").value);
    datos.append("subtitulos", $("subtitulos").checked);
    datos.append("idioma", $("idioma").value);
    datos.append("modelo", $("modelo").value);

    $("procesando").classList.remove("hidden");
    $("resultado").classList.add("hidden");
    $("btnGenerar").disabled = true;

    try {
        const resp = await fetch("/clip", { method: "POST", body: datos });
        if (!resp.ok) throw new Error("El servidor respondió con error " + resp.status);
        const blob = new Blob([await resp.blob()], { type: "video/mp4" });
        const url = URL.createObjectURL(blob);
        $("resultVideo").src = url;
        $("btnDescargar").href = url;
        $("resultado").classList.remove("hidden");
        $("resultado").scrollIntoView({ behavior: "smooth" });
    } catch (e) {
        mostrarError("No se pudo generar el clip: " + e.message);
    } finally {
        $("procesando").classList.add("hidden");
        $("btnGenerar").disabled = false;
    }
};

function mostrarError(msg) {
    const el = $("error");
    el.textContent = msg;
    el.classList.remove("hidden");
}
function ocultarError() { $("error").classList.add("hidden"); }
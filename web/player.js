"use strict";
const ui = id => document.getElementById(id);
const folder = ui("folder"), launch = ui("start"), canvas = ui("canvas");
const statusText = message => { ui("status").textContent = message; };
const items = ["3D Entities", "Sounds", "Text", "Textures", "base.cmo", "Database.tdb"];
function reportError(error) {
    statusText(String(error));
    launch.disabled = true;
    console.error(error);
}
function sync(populate) {
    return new Promise((resolve, reject) =>
        Module.FS.syncfs(populate, error => error ? reject(error) : resolve()));
}

function gameFiles(files) {
    const paths = Array.from(files, file => ({file, path: file.webkitRelativePath.replaceAll("\\", "/")}));
    const base = paths.find(x => /(^|\/)base\.cmo$/i.test(x.path));
    if (!base) throw Error("The selected folder does not contain base.cmo.");
    const root = base.path.slice(0, -8);
    const result = new Map();
    for (const {file, path} of paths) {
        if (!path.startsWith(root)) continue;
        const relative = path.slice(root.length);
        if (relative.split("/").some(s => !s || s === "." || s === "..")) continue;
        const [first, ...rest] = relative.split("/");
        const item = items.find(x => x.toLowerCase() === first.toLowerCase());
        if (!item || (items.indexOf(item) < 4) !== !!rest.length) continue;
        result.set([item, ...rest].join("/"), file);
    }
    for (const item of items) {
        if (![...result.keys()].some(path => path === item || path.startsWith(item + "/")))
            throw Error("Missing game data: " + item);
    }
    return result;
}

async function prepare(files) {
    const fs = Module.FS;
    folder.disabled = true;
    if (files) {
        const entries = gameFiles(files);
        let n = 0;
        for (const [path, file] of entries) {
            const dest = "/game/" + path;
            fs.mkdirTree(dest.slice(0, dest.lastIndexOf("/")));
            fs.writeFile(dest, new Uint8Array(await file.arrayBuffer()), {canOwn: true});
            statusText("Reading local files " + (++n) + " / " + entries.size);
        }
    }
    for (const item of items) {
        const path = "/game/" + item;
        const info = fs.analyzePath(path);
        if (!info.exists || (items.indexOf(item) < 4 ? !fs.isDir(info.object.mode) ||
            fs.readdir(path).length <= 2 : !fs.stat(path).size))
            throw Error("Missing or empty game data: " + item);
    }
    // Gravity is the composition directory. Keep its writable database across launches.
    if (!fs.analyzePath("/user/Database.tdb").exists) {
        fs.writeFile("/user/Database.tdb", fs.readFile("/game/Database.tdb"));
        await sync(false);
    }
    fs.unlink("/game/Database.tdb");
    fs.symlink("/user/Database.tdb", "/game/Database.tdb");
    fs.chdir("/game");
    statusText("Ready. Start to enable keyboard input and audio.");
    launch.disabled = false;
}

var Module = {
    canvas, noInitialRun: true, reportError, onAbort: reportError,
    onRuntimeInitialized: async function () {
        try {
            if (!navigator.gpu) throw Error("WebGPU requires a supported browser on HTTPS or localhost.");
            if (!await navigator.gpu.requestAdapter()) throw Error("No WebGPU adapter available.");
            const fs = Module.FS;
            fs.mkdirTree("/user");
            fs.mount(Module.IDBFS, {autoPersist: true}, "/user");
            await sync(true);
            if (fs.analyzePath("/game/base.cmo").exists) {
                folder.hidden = true;
                await prepare();
            } else {
                folder.disabled = false;
                statusText("Choose your installed game folder. Files stay on this computer.");
            }
        } catch (error) { reportError(error); }
    }
};
folder.onchange = async () => {
    if (!folder.files.length) return;
    try { await prepare(folder.files); }
    catch (error) { reportError(error); folder.disabled = false; }
};
launch.onclick = () => {
    launch.disabled = true;
    canvas.focus();
    ui("fullscreen").disabled = false;
    statusText("Starting Player…");
    try {
        Module.callMain(["--root-path=/game", "--cmo=/game/base.cmo", "--data-path=/game",
            "--config=/user/Player.ini", "--log=/user/Player.log", "--rasterizer=webgpu", "--verbose"]);
        if (ui("status").textContent === "Starting Player…") statusText("WebGPU");
    } catch (error) { reportError(error); }
};
ui("fullscreen").onclick = () => {
    canvas.focus();
    if (document.fullscreenElement) document.exitFullscreen();
    else canvas.requestFullscreen().catch(reportError);
};
canvas.oncontextmenu = e => e.preventDefault();
window.addEventListener("error", e => reportError(e.message));
window.addEventListener("unhandledrejection", e => reportError(e.reason));

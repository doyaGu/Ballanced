// Run with Node and playwright-core. Only compiled files are served, on loopback.
const { chromium } = require("playwright-core");
const assert = require("node:assert/strict");
const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");
const [build, mode, assets] = process.argv.slice(2);
assert(build && ["pixels", "01", "13"].includes(mode),
    "Usage: node webgpu_smoke.cjs <build> <pixels|01|13> [game directory]");
const pixels = mode === "pixels";
const dir = path.resolve(build, pixels ? "bin" : "web");
const server = http.createServer((req, res) => {
    const url = new URL(req.url, "http://localhost");
    if (pixels && url.pathname === "/") {
        res.setHeader("Content-Type", "text/html");
        res.end('<canvas id="canvas"></canvas><script>var Module={canvas:document.querySelector("canvas"),' +
            'arguments:[location.search.slice(1)],onExit(code){window.result=code},onAbort(){window.result=1}}' +
            '</script><script src="webgpu_ffp_pixel_tests.js"></script>');
        return;
    }
    const name = url.pathname === "/" ? "index.html" : url.pathname.slice(1);
    if (!/^(index\.html|bootstrap\.js|(Player|webgpu_ffp_pixel_tests)\.(js|wasm|data))$/.test(name) ||
        !fs.existsSync(path.join(dir, name))) {
        res.writeHead(404).end();
        return;
    }
    res.setHeader("Content-Type", ({".html":"text/html", ".js":"text/javascript",
        ".wasm":"application/wasm"})[path.extname(name)] || "application/octet-stream");
    fs.createReadStream(path.join(dir, name)).pipe(res);
});

async function run(browser) {
    // Verify logical-window to drawable conversion on a fractional DPI scale.
    const page = await browser.newPage({deviceScaleFactor: mode === "13" ? 1.5 : 1});
    page.setDefaultTimeout(90000);
    const url = "http://127.0.0.1:" + server.address().port;
    const errors = [];
    page.on("pageerror", e => { errors.push(e.message); console.error(e); });
    page.on("console", message => {
        const line = message.text();
        if (/Validation Error|WebGPU:|GPUValidationError|Error while parsing WGSL|FAILED:/.test(line))
            errors.push(line);
        if (!line.includes("404 (Not Found)")) console.log(line);
    });
    if (pixels) {
        for (const arg of ["--core", "--samplers", "--cube", "--clipping", "--readbacks", "--buffers"]) {
            console.log("WebGPU pixels", arg);
            await page.goto(url + "/?" + arg);
            await page.waitForFunction(() => window.result !== undefined);
            assert.equal(await page.evaluate(() => window.result), 0, arg);
        }
        assert.deepEqual(errors, []);
        console.log("All WebGPU pixel suites passed");
        return;
    }
    // Observe the browser's audio graph without changing the Player mix or volume.
    await page.addInitScript(() => {
        const connect = AudioNode.prototype.connect;
        AudioNode.prototype.connect = function (sink, ...args) {
            if (sink === this.context.destination) {
                const meter = this.context.createAnalyser();
                connect.call(this, meter);
                const wave = new Float32Array(meter.fftSize);
                const timer = setInterval(() => {
                    meter.getFloatTimeDomainData(wave);
                    if (wave.some(v => Math.abs(v) > 0.0001)) {
                        window.audioObserved = true;
                        clearInterval(timer);
                    }
                }, 100);
            }
            return connect.call(this, sink, ...args);
        };
    });
    const wait = ms => page.waitForTimeout(ms);
    const press = (key, delay = 200) => page.keyboard.press(key, {delay});
    const frame = () => page.evaluate(() => Module.frame);
    async function load() {
        await page.goto(url);
        await page.waitForFunction(() => !document.querySelector("#folder").disabled ||
            !document.querySelector("#start").disabled);
        if (await page.isEnabled("#folder")) {
            assert(assets, "Local mode needs the game folder");
            await page.setInputFiles("#folder", path.resolve(assets));
        }
        await page.waitForFunction(() => !document.querySelector("#start").disabled);
    }
    await load();
    await page.click("#start");
    await page.waitForFunction(() => Module.frame?.camera === "Cam_MenuLevel");
    await wait(1400);
    await page.focus("#canvas");
    await press("Enter");
    await wait(2400);
    if (mode === "13") {
        for (let i = 0; i < 2; i++) { await press("ArrowUp", 100); await wait(400); }
    }
    await press("Enter");
    if (mode === "13") {
        await wait(4200);
        const rect = await page.locator("#canvas").boundingBox();
        let tracked = false, pressed = false;
        for (let i = 0; i < 15; i++) {
            const f = await frame();
            if (i > 0 && Math.hypot(f.mouseX - f.pickX, f.mouseY - f.pickY) < f.width * 0.05)
                tracked = true;
            if (f.buttons && Math.hypot(f.mouseX - f.absoluteX, f.mouseY - f.absoluteY) < 1)
                pressed = true;
            await page.mouse.move(rect.x + rect.width * f.pickX / f.width,
                                  rect.y + rect.height * f.pickY / f.height);
            if (i === 4) await page.mouse.down();
            if (i === 10) await page.mouse.up();
            await wait(25);
        }
        assert(tracked, "SDL cursor did not track the projected picker in drawable pixels");
        assert(pressed, "mouse press did not reach the game in canvas coordinates");
    }
    await page.waitForFunction(() => Module.frame?.camera === "InGameCam");
    if (mode === "01") { await wait(3000); await press("q"); }
    await page.waitForFunction(() => Module.frame.visible);
    await wait(2600);
    const start = await frame();
    assert.equal(start.level, Number(mode));
    await press("ArrowUp", 900);
    const end = await frame();
    const distance = Math.hypot(start.x - end.x, start.z - end.z);
    console.log("Level", mode, "movement", distance);
    assert(distance > 0.5, "ball did not move");
    await page.screenshot({path: path.join(build, "level" + mode + ".png")});
    assert(await page.evaluate(() => window.audioObserved), "no audio signal from Player");
    await page.click("#fullscreen");
    await page.waitForFunction(() => document.fullscreenElement === Module.canvas);
    await page.evaluate(() => document.exitFullscreen());
    await page.focus("#canvas");
    await page.waitForFunction(tick => Module.frame.ticks > tick + 2, end.ticks);
    // Keep a marker alongside the actual database and check both after remount.
    const saved = await page.evaluate(async () => {
        Module.FS.writeFile("/user/probe", "ok");
        await sync(false);
        return Array.from(Module.FS.readFile("/game/Database.tdb"));
    });
    await load();
    const restored = await page.evaluate(() => {
        const fs = Module.FS;
        if (fs.readFile("/user/probe", {encoding:"utf8"}) !== "ok" ||
            !fs.stat("/user/Player.ini").size) throw Error("missing persistent state");
        return Array.from(fs.readFile("/game/Database.tdb"));
    });
    assert.deepEqual(restored, saved);
    console.log("IDBFS database and configuration restored");
    assert.deepEqual(errors, []);
}
(async () => {
    await new Promise(resolve => server.listen(0, "127.0.0.1", resolve));
    const browser = await chromium.launch({channel: process.env.CHROME_CHANNEL || "chrome"});
    try { await run(browser); } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; }).finally(() => server.close());

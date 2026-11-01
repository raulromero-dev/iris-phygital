// Shared header behavior: theme (dark default) and debug toggle, both remembered.
const store = {
  get(k) { try { return localStorage.getItem(k); } catch { return null; } },
  set(k, v) { try { localStorage.setItem(k, v); } catch {} },
};
const params = new URLSearchParams(location.search);
const DEBUG = params.has("debug") ? params.get("debug") === "1" : store.get("phygital.debug") === "1";

function applyTheme(t) {
  document.documentElement.dataset.theme = t;
  const b = document.getElementById("theme");
  if (b) b.textContent = t === "dark" ? "Light" : "Dark";
}
applyTheme(store.get("phygital.theme") || "dark");

document.addEventListener("DOMContentLoaded", () => {
  document.body.classList.toggle("debug", DEBUG);
  const d = document.getElementById("debug");
  if (d) d.classList.toggle("on", DEBUG);
  applyTheme(document.documentElement.dataset.theme);
});

document.addEventListener("click", (e) => {
  if (e.target.id === "theme") {
    const t = document.documentElement.dataset.theme === "dark" ? "light" : "dark";
    store.set("phygital.theme", t);
    applyTheme(t);
  }
  if (e.target.id === "debug") {
    store.set("phygital.debug", DEBUG ? "0" : "1");
    const u = new URL(location.href);
    u.searchParams.delete("debug");
    location.href = u.toString();
  }
});

const esc = (s) => String(s ?? "").replace(/[&<>"]/g, (c) => ({"&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;"}[c]));

// Inferno-like ramp for thermal frames.
const STOPS = [[0,0,4],[40,11,84],[101,21,110],[159,42,99],[212,72,66],[245,125,21],[250,193,39],[252,255,164]];
function ramp(v) {
  v = Math.max(0, Math.min(1, v)) * (STOPS.length - 1);
  const i = Math.floor(v), f = v - i, a = STOPS[i], b = STOPS[Math.min(i + 1, STOPS.length - 1)];
  return [0, 1, 2].map((k) => Math.round(a[k] + (b[k] - a[k]) * f));
}
function drawHeat(canvas, w, h, data, lo, hi) {
  const ctx = canvas.getContext("2d"), img = ctx.createImageData(w, h);
  data.forEach((t, i) => img.data.set([...ramp((t - lo) / Math.max(hi - lo, 1)), 255], i * 4));
  const off = document.createElement("canvas");
  off.width = w; off.height = h;
  off.getContext("2d").putImageData(img, 0, 0);
  ctx.imageSmoothingEnabled = true;
  ctx.drawImage(off, 0, 0, canvas.width, canvas.height);
  return ctx;
}

const THERMAL_CLASS = {hot: "hot", warm: "warm", cold: "cold"};

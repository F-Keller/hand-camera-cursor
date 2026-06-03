import * as THREE from "three";
import "./styles.css";

const app = document.querySelector("#app");
app.innerHTML = `
  <video id="camera" autoplay playsinline muted></video>
  <canvas id="scene"></canvas>
  <button class="object-close" id="closeObject">x</button>
  <div class="hud">
    <div class="panel">
      <div class="status">
        <span class="dot" id="dot"></span>
        <span class="status-text" id="status">Inicializando camera...</span>
      </div>
      <div class="assets" id="assets"></div>
      <form class="url-form" id="urlForm">
        <input id="urlInput" type="url" placeholder="Colar link do YouTube, site ou arquivo" />
        <button type="submit">Adicionar link</button>
      </form>
    </div>
    <div class="controls">
      <label class="file-button">
        Enviar
        <input id="upload" type="file" multiple accept="image/*,video/*,audio/*" />
      </label>
      <button id="place">Fixar</button>
    </div>
  </div>
`;

const video = document.querySelector("#camera");
const canvas = document.querySelector("#scene");
const statusEl = document.querySelector("#status");
const dotEl = document.querySelector("#dot");
const assetsEl = document.querySelector("#assets");
const uploadEl = document.querySelector("#upload");
const urlForm = document.querySelector("#urlForm");
const urlInput = document.querySelector("#urlInput");
const placeButton = document.querySelector("#place");
const closeButton = document.querySelector("#closeObject");

const apiBase = `${location.protocol}//${location.host}`;
const wsUrl = `${location.protocol === "https:" ? "wss" : "ws"}://${location.host}/ws`;

let selectedAsset = null;
let selectedObject = null;
const objects = [];

const renderer = new THREE.WebGLRenderer({ canvas, alpha: true, antialias: true });
renderer.setPixelRatio(Math.min(devicePixelRatio, 2));

const scene = new THREE.Scene();
const camera = new THREE.PerspectiveCamera(55, innerWidth / innerHeight, 0.01, 100);
camera.position.z = 0;

const light = new THREE.HemisphereLight(0xffffff, 0x445566, 1.8);
scene.add(light);

const loader = new THREE.TextureLoader();

function setStatus(text, online = false) {
  statusEl.textContent = text;
  dotEl.classList.toggle("online", online);
}

async function startCamera() {
  const stream = await navigator.mediaDevices.getUserMedia({
    video: { facingMode: "environment" },
    audio: false,
  });
  video.srcObject = stream;
  setStatus("Camera ativa. Conectando ao PC...", false);
}

function resize() {
  renderer.setSize(innerWidth, innerHeight);
  camera.aspect = innerWidth / innerHeight;
  camera.updateProjectionMatrix();
}

function assetLabel(asset) {
  const clean = asset.name.replace(/^[^-]+-/, "");
  return clean.length > 18 ? `${clean.slice(0, 16)}...` : clean;
}

async function loadAssets() {
  const response = await fetch(`${apiBase}/api/assets`);
  const assets = await response.json();
  assetsEl.innerHTML = "";
  for (const asset of assets) {
    const button = document.createElement("button");
    button.className = "asset";
    button.textContent = assetLabel(asset);
    button.title = asset.name;
    button.onclick = () => {
      selectedAsset = asset;
      setStatus(`Selecionado: ${assetLabel(asset)}`, true);
    };
    assetsEl.appendChild(button);
  }
}

function createLabelTexture(text) {
  const c = document.createElement("canvas");
  c.width = 512;
  c.height = 256;
  const ctx = c.getContext("2d");
  ctx.fillStyle = "rgba(8,12,20,0.88)";
  ctx.fillRect(0, 0, c.width, c.height);
  ctx.fillStyle = "#1edcff";
  ctx.font = "700 42px Segoe UI";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText(text, c.width / 2, c.height / 2);
  return new THREE.CanvasTexture(c);
}

function createTextTexture(title, subtitle = "") {
  const c = document.createElement("canvas");
  c.width = 768;
  c.height = 432;
  const ctx = c.getContext("2d");
  ctx.fillStyle = "rgba(8,12,20,0.92)";
  ctx.fillRect(0, 0, c.width, c.height);
  ctx.fillStyle = "#1edcff";
  ctx.font = "700 44px Segoe UI";
  ctx.textAlign = "center";
  ctx.fillText(title, c.width / 2, 170);
  ctx.fillStyle = "white";
  ctx.font = "500 28px Segoe UI";
  ctx.fillText(subtitle, c.width / 2, 225);
  ctx.fillStyle = "rgba(255,255,255,0.68)";
  ctx.font = "400 22px Segoe UI";
  ctx.fillText("Toque em Fixar para manter na cena", c.width / 2, 285);
  return new THREE.CanvasTexture(c);
}

function getYoutubeEmbed(url) {
  const parsed = new URL(url);
  let id = "";
  if (parsed.hostname.includes("youtu.be")) {
    id = parsed.pathname.slice(1);
  } else if (parsed.hostname.includes("youtube.com")) {
    id = parsed.searchParams.get("v") || parsed.pathname.split("/").pop();
  }
  return id ? `https://www.youtube.com/embed/${id}` : null;
}

function createUrlAsset(rawUrl) {
  const url = new URL(rawUrl);
  const youtubeEmbed = getYoutubeEmbed(url.href);
  return {
    id: `url-${Date.now()}`,
    name: youtubeEmbed ? `YouTube: ${url.hostname}` : `Link: ${url.hostname}`,
    size: 0,
    type: youtubeEmbed ? "x-ar/youtube" : "x-ar/link",
    url: youtubeEmbed || url.href,
    sourceUrl: url.href,
  };
}

function placeAsset(asset) {
  const type = asset.type || "";
  let material;
  let width = 1.4;
  let height = 0.9;

  if (type.startsWith("image/")) {
    const texture = loader.load(asset.url);
    material = new THREE.MeshBasicMaterial({ map: texture, transparent: true });
  } else if (type.startsWith("video/")) {
    const media = document.createElement("video");
    media.src = asset.url;
    media.loop = true;
    media.muted = true;
    media.playsInline = true;
    media.play().catch(() => {});
    const texture = new THREE.VideoTexture(media);
    material = new THREE.MeshBasicMaterial({ map: texture });
  } else if (type.startsWith("audio/")) {
    const texture = createLabelTexture("AUDIO");
    material = new THREE.MeshBasicMaterial({ map: texture });
    width = 1.1;
    height = 0.55;
    const audio = new Audio(asset.url);
    audio.play().catch(() => {});
  } else if (type === "x-ar/youtube" || type === "x-ar/link") {
    const texture = createTextTexture(type === "x-ar/youtube" ? "YOUTUBE" : "LINK", asset.sourceUrl || asset.url);
    material = new THREE.MeshBasicMaterial({ map: texture });
    width = 1.6;
    height = 0.9;
  } else {
    const texture = createLabelTexture("ARQUIVO");
    material = new THREE.MeshBasicMaterial({ map: texture });
  }

  const geometry = new THREE.PlaneGeometry(width, height);
  const mesh = new THREE.Mesh(geometry, material);
  mesh.position.set((Math.random() - 0.5) * 0.8, (Math.random() - 0.5) * 0.5, -2.2);
  mesh.userData.asset = asset;
  mesh.userData.openUrl = asset.sourceUrl || asset.url;
  scene.add(mesh);
  objects.push(mesh);
  selectedObject = mesh;
  setStatus(`Fixado: ${assetLabel(asset)}`, true);
}

async function uploadFiles(files) {
  for (const file of files) {
    const body = new FormData();
    body.append("file", file);
    await fetch(`${apiBase}/api/assets`, { method: "POST", body });
  }
  await loadAssets();
}

function updateCloseButton() {
  if (!selectedObject) {
    closeButton.style.display = "none";
    return;
  }
  const position = selectedObject.position.clone().project(camera);
  const x = (position.x * 0.5 + 0.5) * innerWidth;
  const y = (-position.y * 0.5 + 0.5) * innerHeight;
  closeButton.style.display = "grid";
  closeButton.style.left = `${x + 42}px`;
  closeButton.style.top = `${y - 42}px`;
}

function animate() {
  requestAnimationFrame(animate);
  for (const object of objects) {
    object.lookAt(camera.position);
  }
  renderer.render(scene, camera);
  updateCloseButton();
}

function connectWs() {
  const ws = new WebSocket(wsUrl);
  ws.onopen = () => setStatus("Conectado ao PC", true);
  ws.onmessage = async (event) => {
    const message = JSON.parse(event.data);
    if (message.type === "asset-added") {
      await loadAssets();
      setStatus("Novo arquivo recebido do PC", true);
    }
  };
  ws.onclose = () => {
    setStatus("Reconectando ao PC...", false);
    setTimeout(connectWs, 1500);
  };
}

placeButton.onclick = () => {
  if (selectedAsset) placeAsset(selectedAsset);
};

uploadEl.onchange = () => uploadFiles(uploadEl.files);

urlForm.onsubmit = (event) => {
  event.preventDefault();
  if (!urlInput.value) return;
  try {
    selectedAsset = createUrlAsset(urlInput.value);
    placeAsset(selectedAsset);
    urlInput.value = "";
  } catch {
    setStatus("Link invalido", false);
  }
};

closeButton.onclick = () => {
  if (!selectedObject) return;
  scene.remove(selectedObject);
  const index = objects.indexOf(selectedObject);
  if (index >= 0) objects.splice(index, 1);
  selectedObject = objects.at(-1) || null;
};

addEventListener("resize", resize);
resize();
await startCamera();
await loadAssets();
connectWs();
animate();

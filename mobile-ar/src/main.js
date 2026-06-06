import * as THREE from "three";
import { FilesetResolver, HandLandmarker } from "@mediapipe/tasks-vision";
import "./styles.css";

const app = document.querySelector("#app");
app.innerHTML = `
  <video id="camera" autoplay playsinline muted></video>
  <canvas id="scene"></canvas>
  <canvas id="handLayer"></canvas>
  <div class="pinch-dot" id="pinchDot"></div>
  <button class="object-close" id="closeObject">x</button>
  <div class="hud">
    <div class="panel">
      <div class="status">
        <span class="dot" id="dot"></span>
        <span class="status-text" id="status">Inicializando camera...</span>
      </div>
      <div class="gesture-status" id="gestureStatus">Gestos: inicializando...</div>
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
      <button id="enableGestures">Gestos</button>
      <button id="enableSpace">360</button>
    </div>
  </div>
`;

const video = document.querySelector("#camera");
const canvas = document.querySelector("#scene");
const handCanvas = document.querySelector("#handLayer");
const handCtx = handCanvas.getContext("2d");
const statusEl = document.querySelector("#status");
const dotEl = document.querySelector("#dot");
const assetsEl = document.querySelector("#assets");
const uploadEl = document.querySelector("#upload");
const urlForm = document.querySelector("#urlForm");
const urlInput = document.querySelector("#urlInput");
const placeButton = document.querySelector("#place");
const enableGesturesButton = document.querySelector("#enableGestures");
const enableSpaceButton = document.querySelector("#enableSpace");
const closeButton = document.querySelector("#closeObject");
const pinchDot = document.querySelector("#pinchDot");
const gestureStatus = document.querySelector("#gestureStatus");

const apiBase = `${location.protocol}//${location.host}`;
const wsUrl = `${location.protocol === "https:" ? "wss" : "ws"}://${location.host}/ws`;

let selectedAsset = null;
let selectedObject = null;
let handLandmarker = null;
let lastHandVideoTime = -1;
let assetStore = [];
let gestureLoopStarted = false;
let spatialModeEnabled = false;
let orientationBaseline = null;
let orientationListenerAttached = false;
const deviceEuler = new THREE.Euler();
const deviceQuaternion = new THREE.Quaternion();
const relativeQuaternion = new THREE.Quaternion();
const screenOrientationQuaternion = new THREE.Quaternion();
const screenNormal = new THREE.Vector3(0, 0, 1);
const objects = [];
const gestureState = {
  mode: "idle",
  object: null,
  dragOffset: new THREE.Vector3(),
  scaleBaseDistance: 1,
  scaleBase: 1,
  touchStartDistance: 1,
  touchStartScale: 1,
  smoothedPinch: null,
};

const renderer = new THREE.WebGLRenderer({ canvas, alpha: true, antialias: true });
renderer.setPixelRatio(Math.min(devicePixelRatio, 2));

const scene = new THREE.Scene();
const camera = new THREE.PerspectiveCamera(55, innerWidth / innerHeight, 0.01, 100);
camera.position.z = 0;

const light = new THREE.HemisphereLight(0xffffff, 0x445566, 1.8);
scene.add(light);

const loader = new THREE.TextureLoader();
const raycaster = new THREE.Raycaster();
const DEFAULT_OBJECT_DISTANCE = 2.1;

function setStatus(text, online = false) {
  statusEl.textContent = text;
  dotEl.classList.toggle("online", online);
}

function setGestureStatus(text) {
  gestureStatus.textContent = `Gestos: ${text}`;
}

async function startCamera() {
  const stream = await navigator.mediaDevices.getUserMedia({
    video: {
      facingMode: { ideal: "environment" },
      width: { ideal: 1280 },
      height: { ideal: 720 },
    },
    audio: false,
  });
  video.srcObject = stream;
  setStatus("Camera ativa. Conectando ao PC...", false);
}

async function startHandTracking() {
  if (handLandmarker) return;
  setGestureStatus("carregando modelo local de maos...");
  const vision = await FilesetResolver.forVisionTasks("/mediapipe/wasm");
  const options = {
    baseOptions: {
      modelAssetPath: "/mediapipe/hand_landmarker.task",
      delegate: "GPU",
    },
    runningMode: "VIDEO",
    numHands: 2,
    minHandDetectionConfidence: 0.48,
    minHandPresenceConfidence: 0.48,
    minTrackingConfidence: 0.48,
  };

  try {
    handLandmarker = await HandLandmarker.createFromOptions(vision, options);
    setGestureStatus("camera ativa: pinça move, duas pinças dão zoom");
  } catch (gpuError) {
    console.warn("Hand tracking GPU failed, retrying CPU", gpuError);
    setGestureStatus("GPU falhou, tentando CPU...");
    handLandmarker = await HandLandmarker.createFromOptions(vision, {
      ...options,
      baseOptions: { ...options.baseOptions, delegate: "CPU" },
    });
    setGestureStatus("camera ativa em modo compatibilidade");
  }
}

async function enableCameraGestures() {
  try {
    if (!video.srcObject) {
      await startCamera();
    }
    await startHandTracking();
    if (!gestureLoopStarted) {
      gestureLoopStarted = true;
      processGestures();
    }
  } catch (error) {
    console.error("Camera gestures failed", error);
    setStatus("Gestos indisponiveis. Use toque na tela.", false);
    setGestureStatus(`erro: ${String(error?.message || error).slice(0, 90)}`);
  }
}

function resize() {
  renderer.setSize(innerWidth, innerHeight);
  renderer.setClearColor(0x000000, 0);
  const pixelRatio = Math.min(devicePixelRatio, 2);
  handCanvas.width = Math.round(innerWidth * pixelRatio);
  handCanvas.height = Math.round(innerHeight * pixelRatio);
  handCanvas.style.width = `${innerWidth}px`;
  handCanvas.style.height = `${innerHeight}px`;
  handCtx.setTransform(pixelRatio, 0, 0, pixelRatio, 0, 0);
  camera.aspect = innerWidth / innerHeight;
  camera.updateProjectionMatrix();
}

function assetLabel(asset) {
  const clean = asset.name.replace(/^[^-]+-/, "");
  return clean.length > 18 ? `${clean.slice(0, 16)}...` : clean;
}

function clamp(value, min, max) {
  return Math.max(min, Math.min(max, value));
}

function landmarkToScreen(landmark) {
  const videoWidth = video.videoWidth || innerWidth;
  const videoHeight = video.videoHeight || innerHeight;
  const scale = Math.max(innerWidth / videoWidth, innerHeight / videoHeight);
  const renderedWidth = videoWidth * scale;
  const renderedHeight = videoHeight * scale;
  const offsetX = (innerWidth - renderedWidth) / 2;
  const offsetY = (innerHeight - renderedHeight) / 2;
  return {
    x: offsetX + landmark.x * renderedWidth,
    y: offsetY + landmark.y * renderedHeight,
  };
}

function distance2d(a, b) {
  return Math.hypot(a.x - b.x, a.y - b.y);
}

function cross(origin, a, b) {
  return (a.x - origin.x) * (b.y - origin.y) - (a.y - origin.y) * (b.x - origin.x);
}

function convexHull(points) {
  const sorted = [...points].sort((a, b) => (a.x === b.x ? a.y - b.y : a.x - b.x));
  if (sorted.length <= 3) return sorted;

  const lower = [];
  for (const point of sorted) {
    while (lower.length >= 2 && cross(lower[lower.length - 2], lower[lower.length - 1], point) <= 0) {
      lower.pop();
    }
    lower.push(point);
  }

  const upper = [];
  for (let index = sorted.length - 1; index >= 0; index -= 1) {
    const point = sorted[index];
    while (upper.length >= 2 && cross(upper[upper.length - 2], upper[upper.length - 1], point) <= 0) {
      upper.pop();
    }
    upper.push(point);
  }

  upper.pop();
  lower.pop();
  return lower.concat(upper);
}

function expandedPoints(points, amount = 24) {
  const center = points.reduce((acc, point) => ({ x: acc.x + point.x, y: acc.y + point.y }), { x: 0, y: 0 });
  center.x /= points.length;
  center.y /= points.length;
  return points.map((point) => {
    const dx = point.x - center.x;
    const dy = point.y - center.y;
    const length = Math.hypot(dx, dy) || 1;
    return {
      x: point.x + (dx / length) * amount,
      y: point.y + (dy / length) * amount,
    };
  });
}

function drawVideoCover(ctx) {
  const videoWidth = video.videoWidth || innerWidth;
  const videoHeight = video.videoHeight || innerHeight;
  const scale = Math.max(innerWidth / videoWidth, innerHeight / videoHeight);
  const renderedWidth = videoWidth * scale;
  const renderedHeight = videoHeight * scale;
  const offsetX = (innerWidth - renderedWidth) / 2;
  const offsetY = (innerHeight - renderedHeight) / 2;
  ctx.drawImage(video, offsetX, offsetY, renderedWidth, renderedHeight);
}

function drawHandOcclusion(hands) {
  handCtx.clearRect(0, 0, innerWidth, innerHeight);
  if (!hands.length || video.readyState < 2) return;

  for (const hand of hands) {
    const points = hand.map(landmarkToScreen);
    const hull = expandedPoints(convexHull(points), 28);
    if (hull.length < 3) continue;

    handCtx.save();
    handCtx.beginPath();
    handCtx.moveTo(hull[0].x, hull[0].y);
    for (const point of hull.slice(1)) {
      handCtx.lineTo(point.x, point.y);
    }
    handCtx.closePath();
    handCtx.clip();
    drawVideoCover(handCtx);
    handCtx.restore();

    handCtx.save();
    handCtx.strokeStyle = "rgba(30, 220, 255, 0.75)";
    handCtx.lineWidth = 2;
    handCtx.fillStyle = "rgba(255, 255, 255, 0.85)";
    for (const point of points) {
      handCtx.beginPath();
      handCtx.arc(point.x, point.y, 2.5, 0, Math.PI * 2);
      handCtx.fill();
    }
    handCtx.restore();
  }
}

function setCameraQuaternionFromOrientation(alpha, beta, gamma, orient) {
  const alphaRad = THREE.MathUtils.degToRad(alpha || 0);
  const betaRad = THREE.MathUtils.degToRad(beta || 0);
  const gammaRad = THREE.MathUtils.degToRad(gamma || 0);
  const orientRad = THREE.MathUtils.degToRad(orient || 0);
  deviceEuler.set(betaRad, alphaRad, -gammaRad, "YXZ");
  deviceQuaternion.setFromEuler(deviceEuler);
  deviceQuaternion.multiply(new THREE.Quaternion(-Math.sqrt(0.5), 0, 0, Math.sqrt(0.5)));
  screenOrientationQuaternion.setFromAxisAngle(screenNormal, -orientRad);
  deviceQuaternion.multiply(screenOrientationQuaternion);

  if (!orientationBaseline) {
    orientationBaseline = deviceQuaternion.clone().invert();
  }

  relativeQuaternion.copy(orientationBaseline).multiply(deviceQuaternion);
  camera.quaternion.slerp(relativeQuaternion, 0.45);
}

async function enableSpatialMode() {
  try {
    if (
      typeof DeviceOrientationEvent !== "undefined" &&
      typeof DeviceOrientationEvent.requestPermission === "function"
    ) {
      const permission = await DeviceOrientationEvent.requestPermission();
      if (permission !== "granted") {
        setGestureStatus("sensor 360 negado pelo navegador");
        return;
      }
    }

    orientationBaseline = null;
    spatialModeEnabled = true;
    if (!orientationListenerAttached) {
      window.addEventListener(
        "deviceorientation",
        (event) => {
          if (!spatialModeEnabled) return;
          setCameraQuaternionFromOrientation(
            event.alpha,
            event.beta,
            event.gamma,
            window.orientation || screen.orientation?.angle || 0,
          );
        },
        true,
      );
      orientationListenerAttached = true;
    }
    setGestureStatus("360 ativo: objetos ficam ancorados no ambiente");
  } catch {
    setGestureStatus("360 indisponivel neste navegador");
  }
}

function getPinch(hand) {
  const thumb = hand[4];
  const index = hand[8];
  const thumbScreen = landmarkToScreen(thumb);
  const indexScreen = landmarkToScreen(index);
  const center = {
    x: (thumbScreen.x + indexScreen.x) / 2,
    y: (thumbScreen.y + indexScreen.y) / 2,
  };
  return {
    active: Math.hypot(thumb.x - index.x, thumb.y - index.y) < 0.085,
    center,
    distance: distance2d(thumbScreen, indexScreen),
  };
}

function smoothPoint(previous, next, amount = 0.35) {
  if (!previous) return next;
  return {
    x: previous.x + (next.x - previous.x) * amount,
    y: previous.y + (next.y - previous.y) * amount,
  };
}

function screenToWorldAtDistance(screenX, screenY, distance = DEFAULT_OBJECT_DISTANCE) {
  const ndc = new THREE.Vector3((screenX / innerWidth) * 2 - 1, -(screenY / innerHeight) * 2 + 1, 0.5);
  ndc.unproject(camera);
  const direction = ndc.sub(camera.position).normalize();
  return camera.position.clone().add(direction.multiplyScalar(distance));
}

function projectToScreen(object) {
  const projected = object.position.clone().project(camera);
  return {
    x: (projected.x * 0.5 + 0.5) * innerWidth,
    y: (-projected.y * 0.5 + 0.5) * innerHeight,
  };
}

function objectDistance(object) {
  return object?.userData?.distance || object?.position.distanceTo(camera.position) || DEFAULT_OBJECT_DISTANCE;
}

function selectObjectNear(screenPoint) {
  let best = null;
  let bestDistance = 170;
  for (const object of objects) {
    const projected = projectToScreen(object);
    const d = distance2d(projected, screenPoint);
    if (d < bestDistance) {
      bestDistance = d;
      best = object;
    }
  }
  if (best) selectedObject = best;
  return best;
}

function setManipulationOpacity(object, active) {
  if (!object?.material) return;
  object.material.transparent = true;
  object.material.opacity = active ? 0.68 : 1;
}

function endGesture() {
  if (gestureState.object) {
    setManipulationOpacity(gestureState.object, false);
  }
  gestureState.mode = "idle";
  gestureState.object = null;
  gestureState.smoothedPinch = null;
  pinchDot.style.display = "none";
}

async function loadAssets() {
  const response = await fetch(`${apiBase}/api/assets`);
  const assets = (await response.json()).filter((asset) => !asset.name.startsWith("."));
  assetStore = assets;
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
    const loadingTexture = createTextTexture("CARREGANDO", assetLabel(asset));
    material = new THREE.MeshBasicMaterial({
      map: loadingTexture,
      transparent: true,
      side: THREE.DoubleSide,
      depthTest: false,
    });
    loader.load(
      asset.url,
      (texture) => {
        texture.colorSpace = THREE.SRGBColorSpace;
        material.map = texture;
        material.needsUpdate = true;
        setStatus(`Imagem exibida: ${assetLabel(asset)}`, true);
      },
      undefined,
      () => {
        material.map = createTextTexture("ERRO", "Nao foi possivel carregar a imagem");
        material.needsUpdate = true;
        setStatus("Erro ao carregar imagem", false);
      },
    );
  } else if (type.startsWith("video/")) {
    const media = document.createElement("video");
    media.src = asset.url;
    media.loop = true;
    media.muted = true;
    media.playsInline = true;
    media.play().catch(() => {});
    const texture = new THREE.VideoTexture(media);
    material = new THREE.MeshBasicMaterial({ map: texture, side: THREE.DoubleSide, depthTest: false });
  } else if (type.startsWith("audio/")) {
    const texture = createLabelTexture("AUDIO");
    material = new THREE.MeshBasicMaterial({ map: texture, side: THREE.DoubleSide, depthTest: false });
    width = 1.1;
    height = 0.55;
    const audio = new Audio(asset.url);
    audio.play().catch(() => {});
  } else if (type === "x-ar/youtube" || type === "x-ar/link") {
    const texture = createTextTexture(type === "x-ar/youtube" ? "YOUTUBE" : "LINK", asset.sourceUrl || asset.url);
    material = new THREE.MeshBasicMaterial({ map: texture, side: THREE.DoubleSide, depthTest: false });
    width = 1.6;
    height = 0.9;
  } else {
    const texture = createLabelTexture("ARQUIVO");
    material = new THREE.MeshBasicMaterial({ map: texture, side: THREE.DoubleSide, depthTest: false });
  }

  const geometry = new THREE.PlaneGeometry(width, height);
  const mesh = new THREE.Mesh(geometry, material);
  mesh.position.copy(screenToWorldAtDistance(innerWidth / 2, innerHeight / 2, DEFAULT_OBJECT_DISTANCE));
  mesh.renderOrder = 10;
  mesh.userData.asset = asset;
  mesh.userData.openUrl = asset.sourceUrl || asset.url;
  mesh.userData.distance = DEFAULT_OBJECT_DISTANCE;
  const border = new THREE.LineSegments(
    new THREE.EdgesGeometry(geometry),
    new THREE.LineBasicMaterial({ color: 0x1edcff, transparent: true, opacity: 0.9, depthTest: false }),
  );
  border.position.z = 0.01;
  border.renderOrder = 11;
  mesh.add(border);
  scene.add(mesh);
  objects.push(mesh);
  selectedObject = mesh;
  setStatus(`Fixado: ${assetLabel(asset)}`, true);
}

async function uploadFiles(files) {
  let lastUploaded = null;
  for (const file of files) {
    const body = new FormData();
    body.append("file", file);
    const response = await fetch(`${apiBase}/api/assets`, { method: "POST", body });
    lastUploaded = await response.json();
  }
  await loadAssets();
  if (lastUploaded) {
    selectedAsset = lastUploaded;
    setStatus(`Selecionado: ${assetLabel(lastUploaded)}`, true);
  }
}

function updateCloseButton() {
  if (!selectedObject) {
    closeButton.style.display = "none";
    return;
  }
  const position = selectedObject.position.clone().project(camera);
  if (
    position.z < -1 ||
    position.z > 1 ||
    position.x < -1.2 ||
    position.x > 1.2 ||
    position.y < -1.2 ||
    position.y > 1.2
  ) {
    closeButton.style.display = "none";
    return;
  }
  const x = (position.x * 0.5 + 0.5) * innerWidth;
  const y = (-position.y * 0.5 + 0.5) * innerHeight;
  closeButton.style.display = "grid";
  closeButton.style.left = `${x + 42}px`;
  closeButton.style.top = `${y - 42}px`;
}

function updatePinchDot(pinch, visible = true) {
  if (!pinch || !visible) {
    pinchDot.style.display = "none";
    return;
  }
  gestureState.smoothedPinch = smoothPoint(gestureState.smoothedPinch, pinch.center);
  pinchDot.style.display = "block";
  pinchDot.classList.toggle("active", pinch.active);
  pinchDot.style.left = `${gestureState.smoothedPinch.x}px`;
  pinchDot.style.top = `${gestureState.smoothedPinch.y}px`;
}

function handleSinglePinch(pinch) {
  updatePinchDot(pinch);

  if (!pinch.active) {
    if (gestureState.mode === "drag") endGesture();
    setGestureStatus("mao detectada, feche polegar + indicador");
    return;
  }

  if (gestureState.mode !== "drag") {
    const object = selectObjectNear(pinch.center) || selectedObject || objects.at(-1);
    if (!object) {
      setGestureStatus("pinça detectada, sem imagem próxima");
      return;
    }
    selectedObject = object;
    const worldPoint = screenToWorldAtDistance(pinch.center.x, pinch.center.y, objectDistance(object));
    gestureState.mode = "drag";
    gestureState.object = object;
    gestureState.dragOffset.copy(object.position).sub(worldPoint);
    setManipulationOpacity(object, true);
  }

  const worldPoint = screenToWorldAtDistance(
    pinch.center.x,
    pinch.center.y,
    objectDistance(gestureState.object),
  );
  gestureState.object.position.copy(worldPoint.add(gestureState.dragOffset));
  setGestureStatus("movendo imagem");
}

function handleTwoHandScale(first, second) {
  if (!first.active || !second.active) {
    if (gestureState.mode === "scale") endGesture();
    return false;
  }

  const center = {
    x: (first.center.x + second.center.x) / 2,
    y: (first.center.y + second.center.y) / 2,
  };
  const currentDistance = Math.max(distance2d(first.center, second.center), 1);
  updatePinchDot({ active: true, center });

  if (gestureState.mode !== "scale") {
    const object = selectObjectNear(center) || selectedObject || objects.at(-1);
    if (!object) {
      setGestureStatus("duas pinças detectadas, sem imagem próxima");
      return true;
    }
    selectedObject = object;
    gestureState.mode = "scale";
    gestureState.object = object;
    gestureState.scaleBaseDistance = currentDistance;
    gestureState.scaleBase = object.scale.x;
    setManipulationOpacity(object, true);
  }

  const scale = clamp(
    gestureState.scaleBase * (currentDistance / gestureState.scaleBaseDistance),
    0.35,
    3.5,
  );
  gestureState.object.scale.setScalar(scale);
  const worldPoint = screenToWorldAtDistance(center.x, center.y, objectDistance(gestureState.object));
  gestureState.object.position.lerp(worldPoint, 0.18);
  setGestureStatus("redimensionando imagem");
  return true;
}

function processGestures() {
  if (!handLandmarker || video.readyState < 2) {
    requestAnimationFrame(processGestures);
    return;
  }

  if (video.currentTime !== lastHandVideoTime) {
    lastHandVideoTime = video.currentTime;
    const result = handLandmarker.detectForVideo(video, performance.now());
    const hands = result.landmarks || [];
    drawHandOcclusion(hands);
    if (hands.length >= 2) {
      const first = getPinch(hands[0]);
      const second = getPinch(hands[1]);
      if (!handleTwoHandScale(first, second)) {
        handleSinglePinch(first.active ? first : second);
      }
    } else if (hands.length === 1) {
      handleSinglePinch(getPinch(hands[0]));
    } else {
      endGesture();
      handCtx.clearRect(0, 0, innerWidth, innerHeight);
      setGestureStatus("aproxime a mao da camera");
    }
  }

  requestAnimationFrame(processGestures);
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
  const asset = selectedAsset || assetStore.find((item) => item.type?.startsWith("image/")) || assetStore[0];
  if (!asset) {
    setStatus("Nenhum arquivo para fixar", false);
    return;
  }
  selectedAsset = asset;
  placeAsset(asset);
};

enableGesturesButton.onclick = enableCameraGestures;
enableSpaceButton.onclick = enableSpatialMode;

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

function touchPoint(touch) {
  return { x: touch.clientX, y: touch.clientY };
}

function handleTouchStart(event) {
  if (event.target.closest(".hud") || event.target.closest(".object-close")) return;
  event.preventDefault();

  if (event.touches.length === 1) {
    const point = touchPoint(event.touches[0]);
    const object = selectObjectNear(point) || selectedObject;
    if (!object) return;
    selectedObject = object;
    const worldPoint = screenToWorldAtDistance(point.x, point.y, objectDistance(object));
    gestureState.mode = "touch-drag";
    gestureState.object = object;
    gestureState.dragOffset.copy(object.position).sub(worldPoint);
    setManipulationOpacity(object, true);
    setGestureStatus("toque movendo imagem");
  } else if (event.touches.length >= 2) {
    const first = touchPoint(event.touches[0]);
    const second = touchPoint(event.touches[1]);
    const center = { x: (first.x + second.x) / 2, y: (first.y + second.y) / 2 };
    const object = selectObjectNear(center) || selectedObject;
    if (!object) return;
    selectedObject = object;
    gestureState.mode = "touch-scale";
    gestureState.object = object;
    gestureState.touchStartDistance = distance2d(first, second);
    gestureState.touchStartScale = object.scale.x;
    setManipulationOpacity(object, true);
    setGestureStatus("toque redimensionando imagem");
  }
}

function handleTouchMove(event) {
  if (!gestureState.object || !gestureState.mode.startsWith("touch")) return;
  event.preventDefault();

  if (gestureState.mode === "touch-drag" && event.touches.length === 1) {
    const point = touchPoint(event.touches[0]);
    const worldPoint = screenToWorldAtDistance(point.x, point.y, objectDistance(gestureState.object));
    gestureState.object.position.copy(worldPoint.add(gestureState.dragOffset));
  }

  if (gestureState.mode === "touch-scale" && event.touches.length >= 2) {
    const first = touchPoint(event.touches[0]);
    const second = touchPoint(event.touches[1]);
    const scale = clamp(
      gestureState.touchStartScale * (distance2d(first, second) / gestureState.touchStartDistance),
      0.35,
      3.5,
    );
    gestureState.object.scale.setScalar(scale);
  }
}

function handleTouchEnd() {
  if (gestureState.mode.startsWith("touch")) {
    endGesture();
    setGestureStatus("pinça move, duas pinças dão zoom");
  }
}

canvas.addEventListener("touchstart", handleTouchStart, { passive: false });
canvas.addEventListener("touchmove", handleTouchMove, { passive: false });
canvas.addEventListener("touchend", handleTouchEnd);
canvas.addEventListener("touchcancel", handleTouchEnd);

addEventListener("resize", resize);
resize();
animate();
loadAssets().catch(() => {
  setStatus("Nao foi possivel carregar biblioteca", false);
});
connectWs();
enableCameraGestures();
enableSpatialMode();

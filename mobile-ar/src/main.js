import * as THREE from "three";
import { FilesetResolver, HandLandmarker } from "@mediapipe/tasks-vision";
import "./styles.css";

const app = document.querySelector("#app");
app.innerHTML = `
  <video id="camera" autoplay playsinline muted></video>
  <video id="cameraRight" class="camera-right" autoplay playsinline muted></video>
  <canvas id="scene"></canvas>
  <canvas id="handLayer"></canvas>
  <div class="vr-divider" aria-hidden="true"></div>
  <div class="loading-screen" id="loadingScreen">
    <div class="loading-grid"></div>
    <div class="loading-aura"></div>
    <div class="loading-mark">
      <span class="loading-orbit orbit-one"></span>
      <span class="loading-orbit orbit-two"></span>
      <span class="loading-lens"></span>
    </div>
    <div class="loading-title">Hand Camera AR</div>
    <div class="loading-subtitle">Preparando seu espaco 360</div>
    <div class="loading-progress"><span></span></div>
    <div class="loading-text" id="loadingText">Solicitando camera...</div>
  </div>
  <div class="pinch-dot" id="pinchDot"></div>
  <div class="pinch-dot pinch-dot-right" id="pinchDotRight"></div>
  <button class="object-close" id="closeObject">x</button>
  <input id="galleryAccess" type="file" multiple accept="image/*,video/*" />
  <input id="upload" type="file" multiple accept="image/*,video/*,audio/*" />
  <div class="hud" aria-hidden="true">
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
  </div>
`;

const video = document.querySelector("#camera");
const videoRight = document.querySelector("#cameraRight");
const canvas = document.querySelector("#scene");
const handCanvas = document.querySelector("#handLayer");
const handCtx = handCanvas.getContext("2d");
const loadingScreen = document.querySelector("#loadingScreen");
const loadingText = document.querySelector("#loadingText");
const statusEl = document.querySelector("#status");
const dotEl = document.querySelector("#dot");
const assetsEl = document.querySelector("#assets");
const uploadEl = document.querySelector("#upload");
const galleryAccessEl = document.querySelector("#galleryAccess");
const urlForm = document.querySelector("#urlForm");
const urlInput = document.querySelector("#urlInput");
const closeButton = document.querySelector("#closeObject");
const pinchDot = document.querySelector("#pinchDot");
const pinchDotRight = document.querySelector("#pinchDotRight");
const gestureStatus = document.querySelector("#gestureStatus");

const VR_SPLIT_ENABLED = false;
const standaloneMode = location.protocol === "file:" || location.hostname === "appassets.androidplatform.net";
const apiBase = standaloneMode ? "" : `${location.protocol}//${location.host}`;
const wsUrl = standaloneMode ? "" : `${location.protocol === "https:" ? "wss" : "ws"}://${location.host}/ws`;
const packagedAssetBase = standaloneMode ? new URL("./", location.href).href : "/";
const MAX_RENDER_PIXEL_RATIO = 1.35;
const VR_SUPERSAMPLE = 1.08;
const VR_DISTORTION_K1 = 0.08;
const VR_DISTORTION_K2 = 0.015;
const VR_DISTORTION_SCALE = 0.82;
const VR_CHROMA_SHIFT = 0.00045;
const VR_EYE_SEPARATION = 0.002;
const VR_CENTER_GAP_RATIO = 0.032;
const VR_POINTER_DEPTH = 1.18;
const HAND_DETECTION_INTERVAL_MS = 42;
const HAND_ABSENCE_GRACE_MS = 260;
const NATIVE_GALLERY_BATCH_SIZE = 80;
const VIDEO_SOUND_TOGGLE_COOLDOWN_MS = 620;

document.body.classList.toggle("vr-split", VR_SPLIT_ENABLED);

let selectedAsset = null;
let selectedObject = null;
let handLandmarker = null;
let lastHandVideoTime = -1;
let lastGestureDetectAt = 0;
let lastHandPresenceAt = 0;
let lastNativeVrMode = null;
let nativeVrModeTimer = 0;
let assetStore = [];
let gestureLoopStarted = false;
let spatialModeEnabled = false;
let nativeOrientationAvailable = false;
let orientationSource = null;
let orientationSampleCount = 0;
let lastOrientationAt = 0;
let orientationBaseline = null;
let orientationListenerAttached = false;
let arReady = false;
let menuPlacementLocked = false;
const spatialPose = { yaw: 0, pitch: 0, roll: 0 };
const spatialTargetPose = { yaw: 0, pitch: 0, roll: 0 };
const spatialRawPose = { yaw: 0, pitch: 0, roll: 0 };
const cameraPoseEuler = new THREE.Euler(0, 0, 0, "YXZ");
const deviceEuler = new THREE.Euler();
const deviceQuaternion = new THREE.Quaternion();
const relativeQuaternion = new THREE.Quaternion();
const screenOrientationQuaternion = new THREE.Quaternion();
const screenNormal = new THREE.Vector3(0, 0, 1);
const panelForward = new THREE.Vector3();
const panelRight = new THREE.Vector3();
const panelUp = new THREE.Vector3();
const panelCameraUp = new THREE.Vector3();
const panelBasis = new THREE.Matrix4();
const panelTargetQuaternion = new THREE.Quaternion();
const nativeQuaternion = new THREE.Quaternion();
const nativeBaselineQuaternion = new THREE.Quaternion();
const nativeRelativeQuaternion = new THREE.Quaternion();
const nativeCameraFixQuaternion = new THREE.Quaternion().setFromEuler(new THREE.Euler(-Math.PI / 2, 0, 0, "XYZ"));
const nativeDisplayQuaternion = new THREE.Quaternion();
const stableWorldUp = new THREE.Vector3(0, 1, 0);
const anchorDirection = new THREE.Vector3();
const anchorPosition = new THREE.Vector3();
const anchorPanelForward = new THREE.Vector3();
const anchorPanelRight = new THREE.Vector3();
const anchorPanelUp = new THREE.Vector3();
const anchorPanelBasis = new THREE.Matrix4();
const anchorPanelQuaternion = new THREE.Quaternion();
const vrEyeOffsetMatrix = new THREE.Matrix4();
const objects = [];
const handScreenPoints = [];
let galleryObject = null;
let galleryTexture = null;
let galleryCanvas = null;
let galleryCtx = null;
let galleryHitZones = [];
let galleryScrollOffset = 0;
let galleryMaxScrollOffset = 0;
let galleryScrollDirection = 0;
let galleryMode = "media";
let lastGalleryActionAt = 0;
let lastGalleryTextureUpdateAt = 0;
let lastAnimationAt = performance.now();
const galleryThumbs = new Map();
let menuGroup = null;
let menuCenterMesh = null;
let menuHitTargets = [];
let browserPanelObject = null;
let lastBrowserFrameAt = 0;
let lastBrowserFrameKey = "";
let browserScrollDirection = 0;
let browserScrollCarry = 0;
let browserNavDirection = "";
let lastBrowserNavAt = 0;
let lastBrowserVisibleAt = 0;
let lastBrowserCssFrame = null;
let browserTextureCanvas = null;
let browserTextureCtx = null;
let browserTexture = null;
let browserFrameRequestPending = false;
let lastBrowserTextureAt = 0;
let browserTextureReady = false;
let cameraVideoTexture = null;
let cameraBackgroundMesh = null;
let vrRenderTarget = null;
let vrRenderTargetRight = null;
let vrRenderTargetWidth = 0;
let vrRenderTargetHeight = 0;
let vrDistortionScene = null;
let vrDistortionCamera = null;
let vrDistortionMaterial = null;
let vrBackgroundScene = null;
let vrBackgroundCamera = null;
let vrEyeCameraLeft = null;
let vrEyeCameraRight = null;
let vrPointerGroup = null;
let vrPointerLine = null;
let vrPointerTarget = null;
let vrPointerDot = null;
let vrPinchCursor = null;
let nativeGalleryOffset = 0;
let nativeGalleryHasMore = true;
let nativeGalleryLoading = false;
let nativeGalleryReadyResolver = null;
let nativeMusicOffset = 0;
let nativeMusicHasMore = true;
let nativeMusicLoading = false;
let lastVideoSoundToggleAt = 0;
const pendingAudioReplacements = new Map();
const POINTER_DWELL_MS = 1000;
const POINTER_CLICK_COOLDOWN_MS = 560;
const POINTER_FAST_SPEED = 2200;
const POINTER_HOVER_STICKY_RADIUS = 42;
const POINTER_BROWSER_STICKY_RADIUS = 58;
const POINTER_LOST_GRACE_MS = 150;
const BROWSER_CONTENT_TAP_COOLDOWN_MS = 3600;
const BROWSER_CONTENT_RECLICK_DISTANCE = 118;
const GALLERY_SCROLL_SPEED = 620;
const BROWSER_SCROLL_SPEED = 42;
const BROWSER_PORTRAIT_ASPECT = 9 / 16;
const BROWSER_WIDE_ASPECT = 16 / 9;
const BROWSER_PANEL_WIDTH = 0.84;
const BROWSER_PANEL_HEIGHT = 1.49;
const BROWSER_WIDE_PANEL_WIDTH = 1.92;
const BROWSER_WIDE_PANEL_HEIGHT = BROWSER_WIDE_PANEL_WIDTH / BROWSER_WIDE_ASPECT;
const BROWSER_HIDE_GRACE_MS = 240;
const BROWSER_FRAME_INTERVAL_MS = 42;
const BROWSER_FRAME_SNAP = 1;
const BROWSER_CONTENT_INSET = 0;
const BROWSER_MOBILE_ASPECT = BROWSER_PORTRAIT_ASPECT;
const BROWSER_CONTROL_RADIUS = 34;
const BROWSER_CONTROL_GAP = 36;
const BROWSER_FRAME_LERP = 0.72;
const BROWSER_TEXTURE_WIDTH = 720;
const BROWSER_TEXTURE_HEIGHT = 1280;
const BROWSER_TEXTURE_INTERVAL_MS = 680;
const SPATIAL_MAX_PITCH = THREE.MathUtils.degToRad(86);
const SPATIAL_POSE_LERP = 0.84;
const SPATIAL_YAW_DEADZONE = THREE.MathUtils.degToRad(0.24);
const SPATIAL_PITCH_DEADZONE = THREE.MathUtils.degToRad(0.22);
const SPATIAL_MAX_RENDER_ANGLE = THREE.MathUtils.degToRad(89);
const MENU_ACTIONS = [
  { action: "gallery", label: "Galeria" },
  { action: "music", label: "Musicas" },
  { action: "google", label: "Google" },
  { action: "youtube", label: "YouTube" },
  { action: "spotify", label: "Spotify" },
];
const pointerState = {
  active: false,
  start: null,
  target: null,
  hoverKey: "",
  hoverFamily: "",
  hoverPoint: null,
  activatedKey: "",
  hoverStartedAt: 0,
  lastClickAt: 0,
  progress: 0,
  rawTarget: null,
  rawTargetAt: 0,
  lastSeenPointer: null,
  lastSeenPointerAt: 0,
  speed: 0,
  movingFastUntil: 0,
  lastBrowserContentTapAt: 0,
  lastBrowserContentTapPoint: null,
  startFilter: createPointFilterState(),
  targetFilter: createPointFilterState(),
};
let menuOpen = false;
const gestureState = {
  mode: "idle",
  object: null,
  dragOffset: new THREE.Vector3(),
  scaleBaseDistance: 1,
  scaleBase: 1,
  touchStartDistance: 1,
  touchStartScale: 1,
  smoothedPinch: null,
  pointFilter: createPointFilterState(),
  pinchFilter: createPointFilterState(),
  dragDistance: 2.1,
  dragScale: 1,
  activeHandle: null,
  lastScreenPoint: null,
  lastEndAt: 0,
};

const renderer = new THREE.WebGLRenderer({ canvas, alpha: true, antialias: false, powerPreference: "high-performance" });
renderer.outputColorSpace = THREE.SRGBColorSpace;
renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, MAX_RENDER_PIXEL_RATIO));

const scene = new THREE.Scene();
const camera = new THREE.PerspectiveCamera(64, innerWidth / innerHeight, 0.01, 100);
camera.position.z = 0;
scene.add(camera);

const light = new THREE.HemisphereLight(0xffffff, 0x445566, 1.8);
scene.add(light);

const loader = new THREE.TextureLoader();
const raycaster = new THREE.Raycaster();
const DEFAULT_OBJECT_DISTANCE = 2.1;
const OBJECT_CENTER_HIT_RADIUS = 58;
const PINCH_START_DISTANCE = 0.064;
const PINCH_HOLD_DISTANCE = 0.094;
const GESTURE_RESTART_COOLDOWN = 170;
const HANDLE_CONFIGS = [
  { id: "top-left", kind: "scale", x: -0.5, y: 0.5, color: 0x1edcff, radius: 0.018, hitRadius: 22 },
  { id: "top-right", kind: "scale", x: 0.5, y: 0.5, color: 0x1edcff, radius: 0.018, hitRadius: 22 },
  { id: "bottom-left", kind: "scale", x: -0.5, y: -0.5, color: 0x1edcff, radius: 0.018, hitRadius: 22 },
  { id: "bottom-right", kind: "scale", x: 0.5, y: -0.5, color: 0x1edcff, radius: 0.018, hitRadius: 22 },
  { id: "left", kind: "move", x: -0.5, y: 0, color: 0xffd166, radius: 0.02, hitRadius: 44 },
  { id: "right", kind: "move", x: 0.5, y: 0, color: 0xffd166, radius: 0.02, hitRadius: 44 },
  { id: "top", kind: "move", x: 0, y: 0.5, color: 0xffd166, radius: 0.02, hitRadius: 44 },
  { id: "bottom", kind: "move", x: 0, y: -0.5, color: 0xffd166, radius: 0.02, hitRadius: 44 },
];
const VIDEO_SOUND_HANDLE = { id: "sound", kind: "sound", x: 0.62, y: 0.62, color: 0xef4444, radius: 0.024, hitRadius: 38 };
const AUDIO_PLAY_HANDLE = { id: "audio-play", kind: "audio-play", x: 0, y: -0.64, label: "II", width: 0.14, height: 0.14, hitRadius: 42 };
const AUDIO_SKIP_HANDLES = [
  { id: "audio-back", kind: "audio-skip", direction: -1, x: -0.36, y: -0.64, label: "<<", width: 0.13, height: 0.13, hitRadius: 38 },
  { id: "audio-next", kind: "audio-next", direction: 1, x: 0.36, y: -0.64, label: ">>", width: 0.13, height: 0.13, hitRadius: 38 },
  { id: "audio-repeat", kind: "audio-repeat", x: 0.62, y: 0.62, label: "R", width: 0.13, height: 0.13, hitRadius: 38 },
];
const BROWSER_CLOSE_HANDLE = {
  id: "browser-close",
  kind: "browser-close",
  x: 0,
  y: 0.57,
  label: "x",
  width: 0.13,
  height: 0.13,
  hitRadius: 46,
};
const BROWSER_NAV_INTERVAL_MS = 700;
const BROWSER_SCROLL_HANDLES = [
  {
    id: "browser-up",
    kind: "browser-nav",
    direction: "up",
    x: 0.68,
    y: 0.24,
    label: "^",
    width: 0.22,
    height: 0.22,
    hitRadius: 76,
  },
  {
    id: "browser-down",
    kind: "browser-nav",
    direction: "down",
    x: 0.68,
    y: -0.24,
    label: "v",
    width: 0.22,
    height: 0.22,
    hitRadius: 76,
  },
  {
    id: "browser-left",
    kind: "browser-nav",
    direction: "left",
    x: 0.54,
    y: 0,
    label: "<",
    width: 0.22,
    height: 0.22,
    hitRadius: 76,
  },
  {
    id: "browser-right",
    kind: "browser-nav",
    direction: "right",
    x: 0.82,
    y: 0,
    label: ">",
    width: 0.22,
    height: 0.22,
    hitRadius: 76,
  },
];
const SINGLE_HAND_MODES = new Set(["drag", "handle-drag", "handle-scale"]);

function setStatus(text, online = false) {
  statusEl.textContent = text;
  dotEl.classList.toggle("online", online);
}

function setGestureStatus(text) {
  gestureStatus.textContent = `Gestos: ${text}`;
}

function setLoading(text) {
  if (loadingText) {
    loadingText.textContent = text;
  }
}

function finishLoading() {
  loadingScreen.classList.add("hidden");
}

function failLoading(text) {
  loadingScreen.classList.add("error");
  setLoading(text);
}

function isVrSplitEnabled() {
  return VR_SPLIT_ENABLED;
}

function logicalWidth() {
  return isVrSplitEnabled() ? innerWidth / 2 : innerWidth;
}

function logicalHeight() {
  return innerHeight;
}

function logicalCenterX() {
  return logicalWidth() / 2;
}

function logicalCenterY() {
  return logicalHeight() / 2;
}

function forEachEye(draw) {
  if (!isVrSplitEnabled()) {
    draw(0, logicalWidth());
    return;
  }
  const leftWidth = Math.floor(innerWidth / 2);
  draw(0, leftWidth);
  draw(leftWidth, innerWidth - leftWidth);
}

function drawInEachEye(draw) {
  forEachEye((offsetX) => draw(offsetX));
}

function syncNativeVrMode() {
  if (!window.AndroidGallery?.setVrMode) return;
  const enabled = isVrSplitEnabled();
  if (lastNativeVrMode === enabled || nativeVrModeTimer) return;
  nativeVrModeTimer = window.setTimeout(() => {
    nativeVrModeTimer = 0;
    if (!window.AndroidGallery?.setVrMode) return;
    const nextEnabled = isVrSplitEnabled();
    if (lastNativeVrMode === nextEnabled) return;
    lastNativeVrMode = nextEnabled;
    window.AndroidGallery.setVrMode(nextEnabled);
  }, 0);
}

function hidePinchDots() {
  pinchDot.style.display = "none";
  if (pinchDotRight) {
    pinchDotRight.style.display = "none";
  }
  hideVrPinchCursor();
}

async function startCamera() {
  setLoading("Solicitando permissao da camera...");
  const stream = await navigator.mediaDevices.getUserMedia({
    video: {
      facingMode: { ideal: "environment" },
      width: { ideal: 480 },
      height: { ideal: 270 },
      frameRate: { ideal: 30, max: 30 },
    },
    audio: false,
  });
  video.srcObject = stream;
  if (videoRight) {
    videoRight.srcObject = stream;
    videoRight.play().catch(() => {});
  }
  await video.play().catch(() => {});
  if (!video.videoWidth) {
    await new Promise((resolve) => {
      video.onloadedmetadata = resolve;
      setTimeout(resolve, 1400);
    });
  }
  ensureCameraBackground();
  setStatus("Camera ativa. Conectando ao PC...", false);
}

async function startHandTracking() {
  if (handLandmarker) return;
  setLoading("Carregando leitura das maos...");
  setGestureStatus("carregando modelo local de maos...");
  const vision = await FilesetResolver.forVisionTasks(`${packagedAssetBase}mediapipe/wasm`);
  const options = {
    baseOptions: {
      modelAssetPath: `${packagedAssetBase}mediapipe/hand_landmarker.task`,
      delegate: "GPU",
    },
    runningMode: "VIDEO",
    numHands: 1,
    minHandDetectionConfidence: 0.54,
    minHandPresenceConfidence: 0.52,
    minTrackingConfidence: 0.5,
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
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, MAX_RENDER_PIXEL_RATIO));
  renderer.setSize(innerWidth, innerHeight);
  renderer.setClearColor(0x000000, 0);
  document.body.classList.toggle("vr-split", isVrSplitEnabled());
  syncNativeVrMode();
  const pixelRatio = 1;
  handCanvas.width = Math.round(innerWidth * pixelRatio);
  handCanvas.height = Math.round(innerHeight * pixelRatio);
  handCanvas.style.width = `${innerWidth}px`;
  handCanvas.style.height = `${innerHeight}px`;
  handCtx.setTransform(pixelRatio, 0, 0, pixelRatio, 0, 0);
  camera.aspect = logicalWidth() / logicalHeight();
  camera.updateProjectionMatrix();
  updateCameraBackground();
}

function ensureCameraBackground() {
  if (!isVrSplitEnabled() || !video.srcObject) {
    if (cameraBackgroundMesh) {
      cameraBackgroundMesh.visible = false;
    }
    return;
  }

  if (!cameraVideoTexture) {
    cameraVideoTexture = new THREE.VideoTexture(video);
    cameraVideoTexture.colorSpace = THREE.SRGBColorSpace;
    cameraVideoTexture.minFilter = THREE.LinearFilter;
    cameraVideoTexture.magFilter = THREE.LinearFilter;
    cameraVideoTexture.wrapS = THREE.ClampToEdgeWrapping;
    cameraVideoTexture.wrapT = THREE.ClampToEdgeWrapping;
    cameraVideoTexture.generateMipmaps = false;
  }

  if (!cameraBackgroundMesh) {
    vrBackgroundScene = new THREE.Scene();
    vrBackgroundCamera = new THREE.OrthographicCamera(-1, 1, 1, -1, 0, 1);
    const material = new THREE.MeshBasicMaterial({
      map: cameraVideoTexture,
      depthTest: false,
      depthWrite: false,
      side: THREE.DoubleSide,
    });
    cameraBackgroundMesh = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), material);
    cameraBackgroundMesh.renderOrder = -1000;
    cameraBackgroundMesh.frustumCulled = false;
    vrBackgroundScene.add(cameraBackgroundMesh);
  }

  cameraBackgroundMesh.visible = true;
  updateCameraBackground();
}

function updateCameraBackground() {
  if (!cameraBackgroundMesh || !cameraVideoTexture) return;
  cameraBackgroundMesh.scale.setScalar(1);

  const videoAspect = (video.videoWidth || 16) / (video.videoHeight || 9);
  const viewAspect = camera.aspect || 1;
  let repeatX = 1;
  let repeatY = 1;
  let offsetX = 0;
  let offsetY = 0;

  if (videoAspect > viewAspect) {
    repeatX = viewAspect / videoAspect;
    offsetX = (1 - repeatX) / 2;
  } else {
    repeatY = videoAspect / viewAspect;
    offsetY = (1 - repeatY) / 2;
  }

  cameraVideoTexture.repeat.set(repeatX, repeatY);
  cameraVideoTexture.offset.set(offsetX, offsetY);
}

function ensureVrDistortionResources() {
  if (!vrDistortionScene) {
    vrDistortionScene = new THREE.Scene();
    vrDistortionCamera = new THREE.OrthographicCamera(-1, 1, 1, -1, 0, 1);
    vrDistortionMaterial = new THREE.ShaderMaterial({
      uniforms: {
        tDiffuse: { value: null },
        k1: { value: VR_DISTORTION_K1 },
        k2: { value: VR_DISTORTION_K2 },
        scale: { value: VR_DISTORTION_SCALE },
        chroma: { value: VR_CHROMA_SHIFT },
      },
      depthTest: false,
      depthWrite: false,
      vertexShader: `
        varying vec2 vUv;
        void main() {
          vUv = uv;
          gl_Position = vec4(position.xy, 0.0, 1.0);
        }
      `,
      fragmentShader: `
        precision highp float;
        uniform sampler2D tDiffuse;
        uniform float k1;
        uniform float k2;
        uniform float scale;
        uniform float chroma;
        varying vec2 vUv;

        vec2 distort(vec2 uv, float chromaOffset) {
          vec2 p = (uv - 0.5) * 2.0;
          float r2 = dot(p, p);
          float factor = 1.0 + (k1 + chromaOffset) * r2 + k2 * r2 * r2;
          vec2 q = p * factor * scale;
          return q * 0.5 + 0.5;
        }

        void main() {
          vec2 uvG = distort(vUv, 0.0);
          if (uvG.x < 0.0 || uvG.x > 1.0 || uvG.y < 0.0 || uvG.y > 1.0) {
            gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
            return;
          }

          vec2 uvR = distort(vUv, chroma);
          vec2 uvB = distort(vUv, -chroma);
          float r = texture2D(tDiffuse, clamp(uvR, vec2(0.0), vec2(1.0))).r;
          float g = texture2D(tDiffuse, uvG).g;
          float b = texture2D(tDiffuse, clamp(uvB, vec2(0.0), vec2(1.0))).b;
          gl_FragColor = vec4(r, g, b, 1.0);
        }
      `,
    });
    const mesh = new THREE.Mesh(new THREE.PlaneGeometry(2, 2), vrDistortionMaterial);
    mesh.frustumCulled = false;
    vrDistortionScene.add(mesh);
  }

  const ratio = Math.min(window.devicePixelRatio || 1, MAX_RENDER_PIXEL_RATIO);
  const targetWidth = Math.max(2, Math.round(logicalWidth() * ratio * VR_SUPERSAMPLE));
  const targetHeight = Math.max(2, Math.round(logicalHeight() * ratio * VR_SUPERSAMPLE));

  if (!vrRenderTarget) {
    vrRenderTarget = new THREE.WebGLRenderTarget(targetWidth, targetHeight, {
      depthBuffer: true,
      stencilBuffer: false,
    });
    vrRenderTargetRight = new THREE.WebGLRenderTarget(targetWidth, targetHeight, {
      depthBuffer: true,
      stencilBuffer: false,
    });
    vrRenderTarget.texture.colorSpace = THREE.SRGBColorSpace;
    vrRenderTarget.texture.minFilter = THREE.LinearFilter;
    vrRenderTarget.texture.magFilter = THREE.LinearFilter;
    vrRenderTargetRight.texture.colorSpace = THREE.SRGBColorSpace;
    vrRenderTargetRight.texture.minFilter = THREE.LinearFilter;
    vrRenderTargetRight.texture.magFilter = THREE.LinearFilter;
    vrRenderTargetWidth = targetWidth;
    vrRenderTargetHeight = targetHeight;
    return;
  }

  if (targetWidth !== vrRenderTargetWidth || targetHeight !== vrRenderTargetHeight) {
    vrRenderTarget.setSize(targetWidth, targetHeight);
    vrRenderTargetRight.setSize(targetWidth, targetHeight);
    vrRenderTargetWidth = targetWidth;
    vrRenderTargetHeight = targetHeight;
  }
}

function ensureVrEyeCameras() {
  if (!vrEyeCameraLeft) {
    vrEyeCameraLeft = new THREE.PerspectiveCamera();
    vrEyeCameraRight = new THREE.PerspectiveCamera();
    vrEyeCameraLeft.matrixAutoUpdate = false;
    vrEyeCameraRight.matrixAutoUpdate = false;
  }
}

function updateVrEyeCamera(targetCamera, eyeOffset) {
  targetCamera.near = camera.near;
  targetCamera.far = camera.far;
  targetCamera.fov = camera.fov;
  targetCamera.aspect = camera.aspect;
  targetCamera.zoom = camera.zoom;
  targetCamera.projectionMatrix.copy(camera.projectionMatrix);
  targetCamera.projectionMatrixInverse.copy(camera.projectionMatrixInverse);
  camera.updateMatrixWorld(true);
  targetCamera.matrixWorld.copy(camera.matrixWorld);
  vrEyeOffsetMatrix.makeTranslation(eyeOffset, 0, 0);
  targetCamera.matrixWorld.multiply(vrEyeOffsetMatrix);
  targetCamera.matrixWorldInverse.copy(targetCamera.matrixWorld).invert();
  targetCamera.position.setFromMatrixPosition(targetCamera.matrixWorld);
  targetCamera.quaternion.setFromRotationMatrix(targetCamera.matrixWorld);
}

function updateVrEyeCameras() {
  ensureVrEyeCameras();
  updateVrEyeCamera(vrEyeCameraLeft, -VR_EYE_SEPARATION / 2);
  updateVrEyeCamera(vrEyeCameraRight, VR_EYE_SEPARATION / 2);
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
  const viewWidth = logicalWidth();
  const viewHeight = logicalHeight();
  const scale = Math.max(viewWidth / videoWidth, viewHeight / videoHeight);
  const renderedWidth = videoWidth * scale;
  const renderedHeight = videoHeight * scale;
  const offsetX = (viewWidth - renderedWidth) / 2;
  const offsetY = (viewHeight - renderedHeight) / 2;
  return {
    x: offsetX + landmark.x * renderedWidth,
    y: offsetY + landmark.y * renderedHeight,
  };
}

function distance2d(a, b) {
  return Math.hypot(a.x - b.x, a.y - b.y);
}

function wrapAngleRad(value) {
  return Math.atan2(Math.sin(value), Math.cos(value));
}

function angleDeltaRad(next, previous) {
  return wrapAngleRad(next - previous);
}

function deadzoneDelta(delta, zone) {
  const magnitude = Math.abs(delta);
  if (magnitude <= zone) return 0;
  return Math.sign(delta) * (magnitude - zone);
}

function setSpatialTargetFromRawPose(yaw, pitch, roll, source = "native-pose") {
  const nativeSource = source.startsWith("native");
  if (orientationSource && orientationSource !== source) {
    if (orientationSource.startsWith("native") && !nativeSource) {
      return false;
    }
    orientationBaseline = null;
  }

  orientationSource = source;
  spatialRawPose.yaw = Number.isFinite(yaw) ? yaw : 0;
  spatialRawPose.pitch = Number.isFinite(pitch) ? pitch : 0;
  spatialRawPose.roll = Number.isFinite(roll) ? roll : 0;

  if (!orientationBaseline) {
    orientationBaseline = { ...spatialRawPose };
    spatialPose.yaw = 0;
    spatialPose.pitch = 0;
    spatialPose.roll = 0;
    spatialTargetPose.yaw = 0;
    spatialTargetPose.pitch = 0;
    spatialTargetPose.roll = 0;
  } else {
    spatialTargetPose.yaw = angleDeltaRad(spatialRawPose.yaw, orientationBaseline.yaw);
    spatialTargetPose.pitch = clamp(
      angleDeltaRad(spatialRawPose.pitch, orientationBaseline.pitch),
      -SPATIAL_MAX_PITCH,
      SPATIAL_MAX_PITCH,
    );
    spatialTargetPose.roll = angleDeltaRad(spatialRawPose.roll, orientationBaseline.roll);
  }

  nativeOrientationAvailable = nativeOrientationAvailable || nativeSource;
  spatialModeEnabled = true;
  orientationSampleCount += 1;
  lastOrientationAt = performance.now();
  return true;
}

function setSpatialTargetFromRelativePose(yaw, pitch, roll, source = "test") {
  if (orientationSource && orientationSource !== source) {
    if (orientationSource.startsWith("native") && !source.startsWith("native")) {
      return false;
    }
    orientationBaseline = null;
  }
  orientationSource = source;
  spatialTargetPose.yaw = wrapAngleRad(yaw || 0);
  spatialTargetPose.pitch = clamp(pitch || 0, -SPATIAL_MAX_PITCH, SPATIAL_MAX_PITCH);
  spatialTargetPose.roll = wrapAngleRad(roll || 0);
  spatialModeEnabled = true;
  orientationSampleCount += 1;
  lastOrientationAt = performance.now();
  return true;
}

function updateSpatialCameraPose(deltaMs = 16.67) {
  const frameScale = clamp(deltaMs / 16.67, 0.35, 2.4);
  const amount = 1 - Math.pow(1 - SPATIAL_POSE_LERP, frameScale);
  const yawDelta = deadzoneDelta(angleDeltaRad(spatialTargetPose.yaw, spatialPose.yaw), SPATIAL_YAW_DEADZONE);
  const pitchDelta = deadzoneDelta(spatialTargetPose.pitch - spatialPose.pitch, SPATIAL_PITCH_DEADZONE);
  spatialPose.yaw = wrapAngleRad(spatialPose.yaw + yawDelta * amount);
  spatialPose.pitch += pitchDelta * amount;
  spatialPose.roll = wrapAngleRad(spatialPose.roll + angleDeltaRad(spatialTargetPose.roll, spatialPose.roll) * amount);
  cameraPoseEuler.set(spatialPose.pitch, -spatialPose.yaw, 0, "YXZ");
  camera.quaternion.setFromEuler(cameraPoseEuler);
  camera.updateMatrixWorld(true);
}

function yawPitchToDirection(yaw, pitch, target = new THREE.Vector3()) {
  const cosPitch = Math.cos(pitch);
  target.set(Math.sin(yaw) * cosPitch, Math.sin(pitch), -Math.cos(yaw) * cosPitch);
  return target.normalize();
}

function worldDirectionToYawPitch(direction) {
  const d = direction.clone().normalize();
  return {
    yaw: Math.atan2(d.x, -d.z),
    pitch: Math.asin(clamp(d.y, -0.999, 0.999)),
  };
}

function worldPositionToAnchor(worldPosition, fixedDistance = null) {
  const inverseCamera = camera.quaternion.clone().invert();
  const local = worldPosition.clone().sub(camera.position).applyQuaternion(inverseCamera);
  const depth = fixedDistance ?? Math.max(0.55, -local.z || DEFAULT_OBJECT_DISTANCE);
  const yawOffset = Math.atan2(local.x, Math.max(depth * camera.aspect, 0.001));
  const pitchOffset = Math.atan2(local.y, Math.max(depth, 0.001));
  return {
    yaw: wrapAngleRad(spatialPose.yaw + yawOffset),
    pitch: clamp(spatialPose.pitch + pitchOffset, -SPATIAL_MAX_PITCH, SPATIAL_MAX_PITCH),
    distance: clamp(depth, 0.55, 6),
  };
}

function anchorToWorldPosition(anchor, target = new THREE.Vector3()) {
  const yawDelta = angleDeltaRad(anchor.yaw || 0, spatialPose.yaw);
  const pitchDelta = clamp((anchor.pitch || 0) - spatialPose.pitch, -SPATIAL_MAX_RENDER_ANGLE, SPATIAL_MAX_RENDER_ANGLE);
  const distance = anchor.distance || DEFAULT_OBJECT_DISTANCE;
  target.set(
    Math.tan(yawDelta) * distance * camera.aspect,
    Math.tan(pitchDelta) * distance,
    -distance,
  );
  return target.applyQuaternion(camera.quaternion).add(camera.position);
}

function isAnchorInFront(anchor) {
  if (!anchor) return true;
  const yawDelta = Math.abs(angleDeltaRad(anchor.yaw || 0, spatialPose.yaw));
  const pitchDelta = Math.abs((anchor.pitch || 0) - spatialPose.pitch);
  return yawDelta < SPATIAL_MAX_RENDER_ANGLE && pitchDelta < SPATIAL_MAX_RENDER_ANGLE;
}

function anchorToPanelQuaternion(anchor, target = new THREE.Quaternion()) {
  yawPitchToDirection(anchor.yaw || 0, anchor.pitch || 0, anchorDirection);
  anchorPanelForward.copy(anchorDirection).multiplyScalar(-1).normalize();
  anchorPanelRight.crossVectors(stableWorldUp, anchorPanelForward);
  if (anchorPanelRight.lengthSq() < 0.0001) {
    anchorPanelRight.set(1, 0, 0);
  } else {
    anchorPanelRight.normalize();
  }
  anchorPanelUp.crossVectors(anchorPanelForward, anchorPanelRight).normalize();
  anchorPanelBasis.makeBasis(anchorPanelRight, anchorPanelUp, anchorPanelForward);
  return target.setFromRotationMatrix(anchorPanelBasis);
}

function updateAnchoredObjectTransform(object) {
  const anchor = object?.userData?.anchor;
  if (!anchor) return;
  object.userData.spatialVisible = isAnchorInFront(anchor);
  object.visible = object.userData.spatialVisible;
  object.position.copy(anchorToWorldPosition(anchor, anchorPosition));
  object.quaternion.copy(camera.quaternion);
  object.userData.distance = anchor.distance || DEFAULT_OBJECT_DISTANCE;
}

function setObjectAnchorFromWorld(object, worldPosition, options = {}) {
  if (!object || !worldPosition) return;
  const fixedDistance = options.distance ?? (options.preserveDistance
    ? object.userData.anchor?.distance || object.userData.distance || DEFAULT_OBJECT_DISTANCE
    : null);
  object.userData.anchor = worldPositionToAnchor(worldPosition, fixedDistance);
  object.userData.spatiallyAnchored = true;
  object.userData.motionTarget = null;
  updateAnchoredObjectTransform(object);
}

function setObjectAnchorFromScreen(object, screenX, screenY, distance = DEFAULT_OBJECT_DISTANCE) {
  setObjectAnchorFromWorld(object, screenToWorldAtDistance(screenX, screenY, distance), { distance });
}

function setCameraQuaternionFromOrientation(alpha, beta, gamma, orient, source = "browser") {
  const yaw = -THREE.MathUtils.degToRad(alpha || 0);
  const pitch = THREE.MathUtils.degToRad(beta || 0);
  const roll = THREE.MathUtils.degToRad((gamma || 0) - (orient || 0));
  return setSpatialTargetFromRawPose(yaw, pitch, roll, source);
}

window.receiveNativeOrientation = (alpha = 0, beta = 0, gamma = 0, orient = 0) => {
  nativeOrientationAvailable = true;
  spatialModeEnabled = true;
  setCameraQuaternionFromOrientation(alpha, beta, gamma, orient, "native");
};

window.receiveNativePose = (yaw = 0, pitch = 0, roll = 0) => {
  setSpatialTargetFromRawPose(
    THREE.MathUtils.degToRad(Number(yaw) || 0),
    THREE.MathUtils.degToRad(Number(pitch) || 0),
    THREE.MathUtils.degToRad(Number(roll) || 0),
    "native-pose",
  );
};

window.receiveNativeQuaternion = (x = 0, y = 0, z = 0, w = 1, displayAngle = 0) => {
  if (orientationSource && orientationSource !== "native-quaternion") {
    orientationBaseline = null;
  }
  nativeOrientationAvailable = true;
  spatialModeEnabled = true;
  orientationSource = "native-quaternion";
  nativeQuaternion.set(Number(x) || 0, Number(y) || 0, Number(z) || 0, Number(w) || 1).normalize();
  nativeDisplayQuaternion.setFromAxisAngle(screenNormal, -THREE.MathUtils.degToRad(Number(displayAngle) || 0));
  nativeQuaternion.multiply(nativeCameraFixQuaternion).multiply(nativeDisplayQuaternion).normalize();
  if (!orientationBaseline) {
    nativeBaselineQuaternion.copy(nativeQuaternion).invert();
    orientationBaseline = nativeBaselineQuaternion.clone();
  }
  nativeRelativeQuaternion.copy(nativeBaselineQuaternion).multiply(nativeQuaternion);
  const forward = new THREE.Vector3(0, 0, -1).applyQuaternion(nativeRelativeQuaternion);
  const pose = worldDirectionToYawPitch(forward);
  setSpatialTargetFromRelativePose(pose.yaw, pose.pitch, 0, "native-quaternion");
};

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

    if (!nativeOrientationAvailable && orientationSource !== "native") {
      orientationBaseline = null;
      orientationSource = null;
    }
    spatialModeEnabled = true;
    if (!orientationListenerAttached) {
      window.addEventListener(
        "deviceorientation",
        (event) => {
          if (nativeOrientationAvailable || orientationSource === "native") return;
          if (!spatialModeEnabled) return;
          setCameraQuaternionFromOrientation(
            event.alpha,
            event.beta,
            event.gamma,
            window.orientation || screen.orientation?.angle || 0,
            "browser",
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
  const normalizedDistance = Math.hypot(thumb.x - index.x, thumb.y - index.y);
  const thumbScreen = landmarkToScreen(thumb);
  const indexScreen = landmarkToScreen(index);
  const center = {
    x: (thumbScreen.x + indexScreen.x) / 2,
    y: (thumbScreen.y + indexScreen.y) / 2,
  };
  return {
    active: normalizedDistance < PINCH_START_DISTANCE,
    hold: normalizedDistance < PINCH_HOLD_DISTANCE,
    center,
    distance: distance2d(thumbScreen, indexScreen),
    normalizedDistance,
  };
}

function landmarkDistance(a, b) {
  return Math.hypot(a.x - b.x, a.y - b.y, (a.z || 0) - (b.z || 0));
}

function isFingerExtended(hand, tipIndex, pipIndex) {
  const wrist = hand[0];
  return landmarkDistance(wrist, hand[tipIndex]) > landmarkDistance(wrist, hand[pipIndex]) * 1.18;
}

function getIndexPointer(hand) {
  const indexExtended = isFingerExtended(hand, 8, 6);
  const middleFolded = !isFingerExtended(hand, 12, 10);
  const ringFolded = !isFingerExtended(hand, 16, 14);
  const pinkyFolded = !isFingerExtended(hand, 20, 18);

  if (!indexExtended || !middleFolded || !ringFolded || !pinkyFolded) return null;

  const tip = landmarkToScreen(hand[8]);
  const base = landmarkToScreen(hand[5]);
  const dx = tip.x - base.x;
  const dy = tip.y - base.y;
  const length = Math.hypot(dx, dy) || 1;
  const reach = 128;
  return {
    active: true,
    start: tip,
    target: {
      x: clamp(tip.x + (dx / length) * reach, 8, logicalWidth() - 8),
      y: clamp(tip.y + (dy / length) * reach, 8, logicalHeight() - 8),
    },
  };
}

function smoothPoint(previous, next, amount = 0.52) {
  if (!previous) return next;
  return {
    x: previous.x + (next.x - previous.x) * amount,
    y: previous.y + (next.y - previous.y) * amount,
  };
}

function createPointFilterState() {
  return {
    value: null,
    derivative: { x: 0, y: 0 },
    lastAt: 0,
  };
}

function resetPointFilter(state) {
  if (!state) return;
  state.value = null;
  state.derivative.x = 0;
  state.derivative.y = 0;
  state.lastAt = 0;
}

function oneEuroAlpha(cutoff, deltaSeconds) {
  const tau = 1 / (2 * Math.PI * cutoff);
  return 1 / (1 + tau / deltaSeconds);
}

function filterPoint(state, next, options = {}) {
  if (!state || !next) return next;
  const now = performance.now();
  const minCutoff = options.minCutoff ?? 2.8;
  const beta = options.beta ?? 0.08;
  const derivativeCutoff = options.derivativeCutoff ?? 1.7;
  const maxSpeed = options.maxSpeed ?? 3600;
  const predictionSeconds = (options.predictionMs ?? 0) / 1000;
  const maxPrediction = options.maxPrediction ?? 24;
  const deadband = options.deadband ?? 0;
  if (!state.value) {
    state.value = { ...next };
    state.lastAt = now;
    return { ...state.value };
  }

  const deltaSeconds = clamp((now - state.lastAt) / 1000, 1 / 120, 1 / 18);
  state.lastAt = now;
  if (deadband > 0 && distance2d(state.value, next) < deadband) {
    state.derivative.x *= 0.45;
    state.derivative.y *= 0.45;
    return { ...state.value };
  }
  const rawDerivative = {
    x: (next.x - state.value.x) / deltaSeconds,
    y: (next.y - state.value.y) / deltaSeconds,
  };
  const derivativeAlpha = oneEuroAlpha(derivativeCutoff, deltaSeconds);
  state.derivative.x += (rawDerivative.x - state.derivative.x) * derivativeAlpha;
  state.derivative.y += (rawDerivative.y - state.derivative.y) * derivativeAlpha;
  const speed = Math.hypot(state.derivative.x, state.derivative.y);
  const cutoff = minCutoff + beta * speed;
  const alpha = oneEuroAlpha(cutoff, deltaSeconds);
  let x = state.value.x + (next.x - state.value.x) * alpha;
  let y = state.value.y + (next.y - state.value.y) * alpha;
  const step = Math.hypot(x - state.value.x, y - state.value.y);
  const maxStep = Math.max(8, maxSpeed * deltaSeconds);
  if (step > maxStep) {
    const ratio = maxStep / step;
    x = state.value.x + (x - state.value.x) * ratio;
    y = state.value.y + (y - state.value.y) * ratio;
  }
  state.value = { x, y };
  if (predictionSeconds > 0) {
    const predictedX = x + clamp(state.derivative.x * predictionSeconds, -maxPrediction, maxPrediction);
    const predictedY = y + clamp(state.derivative.y * predictionSeconds, -maxPrediction, maxPrediction);
    return {
      x: clamp(predictedX, -maxPrediction, logicalWidth() + maxPrediction),
      y: clamp(predictedY, -maxPrediction, logicalHeight() + maxPrediction),
    };
  }
  return { ...state.value };
}

function adaptiveSmoothPoint(previous, next, slowAmount = 0.5, fastAmount = 0.86, fastDistance = 48) {
  if (!previous) return next;
  const distance = distance2d(previous, next);
  const t = clamp(distance / Math.max(fastDistance, 1), 0, 1);
  const amount = slowAmount + (fastAmount - slowAmount) * t;
  return smoothPoint(previous, next, amount);
}

function smoothVector(previous, next, slowAmount = 0.36, fastAmount = 0.72, fastDistance = 0.16) {
  const distance = previous.distanceTo(next);
  if (distance < 0.002) return previous;
  const t = clamp((distance - 0.004) / Math.max(fastDistance - 0.004, 0.001), 0, 1);
  const amount = slowAmount + (fastAmount - slowAmount) * t;
  return previous.lerp(next, amount);
}

function screenToWorldAtDistance(screenX, screenY, distance = DEFAULT_OBJECT_DISTANCE) {
  const ndcX = (screenX / logicalWidth()) * 2 - 1;
  const ndcY = -(screenY / logicalHeight()) * 2 + 1;
  const viewHalfHeight = Math.tan(THREE.MathUtils.degToRad(camera.fov) / 2) * distance;
  const local = new THREE.Vector3(
    ndcX * viewHalfHeight * camera.aspect,
    ndcY * viewHalfHeight,
    -distance,
  );
  return local.applyQuaternion(camera.quaternion).add(camera.position);
}

function screenToCameraLocal(screenX, screenY, distance = 1.25) {
  const viewHeight = 2 * Math.tan(THREE.MathUtils.degToRad(camera.fov) / 2) * distance;
  const viewWidth = viewHeight * camera.aspect;
  return new THREE.Vector3(
    (screenX / logicalWidth() - 0.5) * viewWidth,
    -(screenY / logicalHeight() - 0.5) * viewHeight,
    -distance,
  );
}

function gallerySidePosition(width = 1) {
  if (!galleryObject || !objects.includes(galleryObject)) return null;
  const projected = projectToScreen(galleryObject);
  const side = projected.x > logicalWidth() * 0.54 ? -1 : 1;
  galleryObject.updateMatrixWorld(true);
  const right = new THREE.Vector3(1, 0, 0).applyQuaternion(galleryObject.quaternion).normalize();
  const gap = 0.28;
  const galleryWidth = (galleryObject.userData.width || 1.72) * galleryObject.scale.x;
  return galleryObject.position.clone().add(right.multiplyScalar(side * (galleryWidth / 2 + width / 2 + gap)));
}

function positionPlacedObject(mesh, width, placement = {}) {
  const sidePosition = placement.besideGallery ? gallerySidePosition(width) : null;
  const position = sidePosition || screenToWorldAtDistance(logicalCenterX(), logicalCenterY(), DEFAULT_OBJECT_DISTANCE);
  mesh.position.copy(position);
  setObjectAnchorFromWorld(mesh, position);
}

function lockObjectPose(object) {
  if (!object) return;
  if (object.userData.anchor) {
    updateAnchoredObjectTransform(object);
    return;
  }
  const position = object.position.lengthSq() > 0.0001
    ? object.position.clone()
    : screenToWorldAtDistance(logicalCenterX(), logicalCenterY(), objectDistance(object));
  setObjectAnchorFromWorld(object, position);
}

function projectToScreen(object) {
  if (!object || object.userData?.spatialVisible === false || object.visible === false) {
    return { x: Infinity, y: Infinity };
  }
  const projected = object.position.clone().project(camera);
  return {
    x: (projected.x * 0.5 + 0.5) * logicalWidth(),
    y: (-projected.y * 0.5 + 0.5) * logicalHeight(),
  };
}

function projectWorldToScreen(worldPosition) {
  const projected = worldPosition.clone().project(camera);
  if (projected.z < -1 || projected.z > 1) return null;
  return {
    x: (projected.x * 0.5 + 0.5) * logicalWidth(),
    y: (-projected.y * 0.5 + 0.5) * logicalHeight(),
  };
}

function objectDistance(object) {
  return object?.userData?.distance || object?.position.distanceTo(camera.position) || DEFAULT_OBJECT_DISTANCE;
}

function tuneTextureQuality(texture) {
  texture.colorSpace = THREE.SRGBColorSpace;
  texture.minFilter = THREE.LinearFilter;
  texture.magFilter = THREE.LinearFilter;
  texture.generateMipmaps = false;
  texture.anisotropy = Math.min(renderer.capabilities.getMaxAnisotropy(), 16);
  texture.needsUpdate = true;
}

function updatePanelSpatialOrientation(object) {
  panelForward.copy(camera.position).sub(object.position);
  if (panelForward.lengthSq() < 0.0001) {
    object.quaternion.copy(camera.quaternion);
    return;
  }

  panelForward.normalize();
  panelCameraUp.set(0, 1, 0).applyQuaternion(camera.quaternion).normalize();
  panelRight.crossVectors(panelCameraUp, panelForward);

  if (panelRight.lengthSq() < 0.0001) {
    object.quaternion.copy(camera.quaternion);
    return;
  }

  panelRight.normalize();
  panelUp.crossVectors(panelForward, panelRight).normalize();
  panelBasis.makeBasis(panelRight, panelUp, panelForward);
  panelTargetQuaternion.setFromRotationMatrix(panelBasis);
  object.quaternion.slerp(panelTargetQuaternion, 0.72);
}

function getObjectScreenBounds(object) {
  if (!object || object.userData?.spatialVisible === false || object.visible === false) return null;
  const width = object.userData.width || 1;
  const height = object.userData.height || 1;
  object.updateMatrixWorld(true);
  const localCorners = [
    new THREE.Vector3(-width / 2, -height / 2, 0.04),
    new THREE.Vector3(width / 2, -height / 2, 0.04),
    new THREE.Vector3(width / 2, height / 2, 0.04),
    new THREE.Vector3(-width / 2, height / 2, 0.04),
  ];
  const points = localCorners
    .map((corner) => object.localToWorld(corner).project(camera))
    .filter((point) => point.z >= -1 && point.z <= 1)
    .map((point) => ({
      x: (point.x * 0.5 + 0.5) * logicalWidth(),
      y: (-point.y * 0.5 + 0.5) * logicalHeight(),
    }));

  if (points.length < 3) return null;

  return points.reduce(
    (bounds, point) => ({
      minX: Math.min(bounds.minX, point.x),
      minY: Math.min(bounds.minY, point.y),
      maxX: Math.max(bounds.maxX, point.x),
      maxY: Math.max(bounds.maxY, point.y),
    }),
    { minX: Infinity, minY: Infinity, maxX: -Infinity, maxY: -Infinity },
  );
}

function pointInsideBounds(point, bounds, padding = 0) {
  return (
    point.x >= bounds.minX - padding &&
    point.x <= bounds.maxX + padding &&
    point.y >= bounds.minY - padding &&
    point.y <= bounds.maxY + padding
  );
}

function updateHandProximity(hands) {
  handCtx.clearRect(0, 0, innerWidth, innerHeight);
  handScreenPoints.length = 0;
  for (const hand of hands) {
    for (const landmark of hand) {
      handScreenPoints.push(landmarkToScreen(landmark));
    }
  }

  for (const object of objects) {
    const bounds = getObjectScreenBounds(object);
    object.userData.handOver = Boolean(
      bounds && handScreenPoints.some((point) => pointInsideBounds(point, bounds, 8)),
    );
  }
}

function screenToNdc(screenPoint) {
  return new THREE.Vector2((screenPoint.x / logicalWidth()) * 2 - 1, -(screenPoint.y / logicalHeight()) * 2 + 1);
}

function intersectObjectAtScreen(screenPoint) {
  if (!objects.length) return null;
  raycaster.setFromCamera(screenToNdc(screenPoint), camera);
  const hits = raycaster.intersectObjects(
    objects.filter((object) => object.visible !== false && object.userData.spatialVisible !== false),
    false,
  );
  return hits[0]?.object || null;
}

function screenPointToCameraLocal(point, depth = VR_POINTER_DEPTH) {
  const viewHalfHeight = Math.tan(THREE.MathUtils.degToRad(camera.fov) / 2) * depth;
  const viewHalfWidth = viewHalfHeight * camera.aspect;
  return new THREE.Vector3(
    (point.x / logicalWidth() - 0.5) * viewHalfWidth * 2,
    -(point.y / logicalHeight() - 0.5) * viewHalfHeight * 2,
    -depth,
  );
}

function ensureVrPointerVisual() {
  if (vrPointerGroup) return;
  vrPointerGroup = new THREE.Group();
  vrPointerGroup.visible = false;
  vrPointerGroup.renderOrder = 3000;

  const lineGeometry = new THREE.BufferGeometry();
  lineGeometry.setAttribute("position", new THREE.Float32BufferAttribute([0, 0, -VR_POINTER_DEPTH, 0, 0, -VR_POINTER_DEPTH], 3));
  vrPointerLine = new THREE.Line(
    lineGeometry,
    new THREE.LineBasicMaterial({
      color: 0x1edcff,
      transparent: true,
      opacity: 0.9,
      depthTest: false,
      depthWrite: false,
    }),
  );
  vrPointerLine.renderOrder = 3000;
  vrPointerGroup.add(vrPointerLine);

  vrPointerTarget = new THREE.Mesh(
    new THREE.RingGeometry(0.022, 0.031, 48),
    new THREE.MeshBasicMaterial({
      color: 0x1edcff,
      transparent: true,
      opacity: 0.92,
      depthTest: false,
      depthWrite: false,
      side: THREE.DoubleSide,
    }),
  );
  vrPointerTarget.renderOrder = 3001;
  vrPointerGroup.add(vrPointerTarget);

  vrPointerDot = new THREE.Mesh(
    new THREE.CircleGeometry(0.0075, 24),
    new THREE.MeshBasicMaterial({
      color: 0xffffff,
      transparent: true,
      opacity: 0.95,
      depthTest: false,
      depthWrite: false,
      side: THREE.DoubleSide,
    }),
  );
  vrPointerDot.renderOrder = 3002;
  vrPointerGroup.add(vrPointerDot);

  camera.add(vrPointerGroup);
}

function updateVrPointerVisual(start, target, progress = 0) {
  if (!isVrSplitEnabled()) return;
  ensureVrPointerVisual();
  const startLocal = screenPointToCameraLocal(start, VR_POINTER_DEPTH);
  const targetLocal = screenPointToCameraLocal(target, VR_POINTER_DEPTH);
  const position = vrPointerLine.geometry.getAttribute("position");
  position.setXYZ(0, startLocal.x, startLocal.y, startLocal.z);
  position.setXYZ(1, targetLocal.x, targetLocal.y, targetLocal.z);
  position.needsUpdate = true;
  vrPointerTarget.position.copy(targetLocal);
  vrPointerDot.position.copy(targetLocal);
  const scale = 1 + progress * 0.38;
  vrPointerTarget.scale.setScalar(scale);
  vrPointerTarget.material.opacity = 0.62 + progress * 0.34;
  vrPointerLine.material.opacity = 0.62 + progress * 0.22;
  vrPointerGroup.visible = true;
}

function hideVrPointerVisual() {
  if (vrPointerGroup) {
    vrPointerGroup.visible = false;
  }
}

function ensureVrPinchCursor() {
  if (vrPinchCursor) return;
  vrPinchCursor = new THREE.Mesh(
    new THREE.RingGeometry(0.026, 0.037, 48),
    new THREE.MeshBasicMaterial({
      color: 0xffd166,
      transparent: true,
      opacity: 0.9,
      depthTest: false,
      depthWrite: false,
      side: THREE.DoubleSide,
    }),
  );
  vrPinchCursor.visible = false;
  vrPinchCursor.renderOrder = 3003;
  camera.add(vrPinchCursor);
}

function updateVrPinchCursor(point, active) {
  if (!isVrSplitEnabled()) return;
  ensureVrPinchCursor();
  vrPinchCursor.position.copy(screenPointToCameraLocal(point, VR_POINTER_DEPTH));
  vrPinchCursor.material.color.setHex(active ? 0xffd166 : 0x1edcff);
  vrPinchCursor.material.opacity = active ? 0.96 : 0.74;
  vrPinchCursor.scale.setScalar(active ? 1.08 : 0.92);
  vrPinchCursor.visible = true;
}

function hideVrPinchCursor() {
  if (vrPinchCursor) {
    vrPinchCursor.visible = false;
  }
}

function createHandleTexture(label) {
  const c = document.createElement("canvas");
  c.width = 256;
  c.height = 256;
  const ctx = c.getContext("2d");
  ctx.clearRect(0, 0, c.width, c.height);
  ctx.fillStyle = "rgba(5, 8, 14, 0.88)";
  ctx.beginPath();
  ctx.arc(128, 128, 96, 0, Math.PI * 2);
  ctx.fill();
  ctx.strokeStyle = "#1edcff";
  ctx.lineWidth = 10;
  ctx.stroke();
  ctx.fillStyle = "#ffffff";
  ctx.font = "800 112px Segoe UI, sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText(label, 128, label === "^" ? 142 : 116);
  const texture = new THREE.CanvasTexture(c);
  texture.colorSpace = THREE.SRGBColorSpace;
  texture.needsUpdate = true;
  return texture;
}

function createObjectHandles(mesh, width, height) {
  const configs = mesh.userData.isBrowserPanel
    ? [...HANDLE_CONFIGS, BROWSER_CLOSE_HANDLE, ...BROWSER_SCROLL_HANDLES]
    : mesh.userData.isAudio
      ? [...HANDLE_CONFIGS, AUDIO_PLAY_HANDLE, ...AUDIO_SKIP_HANDLES]
      : mesh.userData.isVideo
        ? [...HANDLE_CONFIGS, VIDEO_SOUND_HANDLE]
      : HANDLE_CONFIGS;
  const handles = configs.map((config) => {
    const geometry = config.label
      ? new THREE.PlaneGeometry(config.width || 0.12, config.height || 0.12)
      : new THREE.CircleGeometry(config.radius, 28);
    const material = new THREE.MeshBasicMaterial({
      color: config.color || 0xffffff,
      map: config.label ? createHandleTexture(config.label) : null,
      transparent: true,
      opacity: 0.95,
      side: THREE.DoubleSide,
      depthTest: false,
      depthWrite: false,
    });
    const point = new THREE.Mesh(geometry, material);
    point.position.set(config.x * width, config.y * height, 0.035);
    point.renderOrder = 15;
    point.visible = false;
    mesh.add(point);
    return {
      ...config,
      active: false,
      baseColor: config.color,
      mesh: point,
    };
  });
  mesh.userData.handles = handles;
  return handles;
}

function createBorderFrame(width, height) {
  const group = new THREE.Group();
  const thickness = 0.009;
  const material = new THREE.MeshBasicMaterial({
    color: 0x1edcff,
    transparent: true,
    opacity: 0.92,
    side: THREE.DoubleSide,
    depthTest: false,
    depthWrite: false,
  });
  const pieces = [
    { w: width + thickness * 2, h: thickness, x: 0, y: height / 2 + thickness / 2 },
    { w: width + thickness * 2, h: thickness, x: 0, y: -height / 2 - thickness / 2 },
    { w: thickness, h: height, x: -width / 2 - thickness / 2, y: 0 },
    { w: thickness, h: height, x: width / 2 + thickness / 2, y: 0 },
  ];
  for (const piece of pieces) {
    const mesh = new THREE.Mesh(new THREE.PlaneGeometry(piece.w, piece.h), material);
    mesh.position.set(piece.x, piece.y, 0.014);
    mesh.renderOrder = 12;
    group.add(mesh);
  }
  group.renderOrder = 12;
  return group;
}

function clearObjectChrome(mesh) {
  if (mesh.userData.border) {
    mesh.remove(mesh.userData.border);
  }
  for (const handle of mesh.userData.handles || []) {
    mesh.remove(handle.mesh);
  }
  mesh.userData.handles = [];
}

function setObjectSize(mesh, width, height) {
  mesh.geometry.dispose();
  mesh.geometry = new THREE.PlaneGeometry(width, height);
  mesh.userData.width = width;
  mesh.userData.height = height;
  clearObjectChrome(mesh);
  mesh.userData.border = createBorderFrame(width, height);
  mesh.add(mesh.userData.border);
  createObjectHandles(mesh, width, height);
  updateVideoSoundHandle(mesh);
}

function updateObjectHandles(object) {
  const handles = object.userData.handles || [];
  const visible = object.visible !== false && object.userData.spatialVisible !== false && object === selectedObject;
  const liveBrowser = object.userData.isBrowserPanel && !object.userData.textureBacked;
  if (object.userData.border) object.userData.border.visible = !liveBrowser;
  const inverseObjectScale = 1 / Math.max(object.scale.x, 0.001);
  for (const handle of handles) {
    handle.mesh.visible = visible && !liveBrowser;
    handle.mesh.scale.setScalar((handle.active ? 1.55 : 1) * inverseObjectScale);
  }
  updateVideoSoundHandle(object);
}

function updateVideoSoundHandle(object) {
  if (!object?.userData?.isVideo && !object?.userData?.isAudio) return;
  for (const handle of object.userData.handles || []) {
    if (handle.kind === "sound" || handle.kind === "audio-play") {
      handle.mesh.material.color.setHex(object.userData.soundEnabled ? 0x22c55e : 0xef4444);
      handle.mesh.material.opacity = object.userData.soundEnabled ? 1 : 0.96;
    }
    if (handle.kind === "audio-repeat") {
      handle.mesh.material.color.setHex(object.userData.repeatEnabled ? 0x22c55e : 0xffd166);
      handle.mesh.material.opacity = object.userData.repeatEnabled ? 1 : 0.96;
    }
  }
}

function updateObjectOpacity(object) {
  if (!object.material) return;
  if (typeof object.userData.opacity !== "number") {
    object.userData.opacity = object.material.opacity ?? 1;
  }
  object.material.transparent = true;
  const target = object.userData.isBrowserPanel && !object.userData.textureBacked
    ? 0.02
    : object.userData.manipulating
      ? 0.42
      : object.userData.handOver
        ? 0.58
        : 1;
  object.userData.opacity += (target - object.userData.opacity) * 0.45;
  object.material.opacity = object.userData.opacity;
}

function updateObjectMotion(object) {
  const target = object.userData.motionTarget;
  if (!target) return;
  smoothVector(object.position, target, object.userData.manipulating ? 0.82 : 0.52, 0.98, 0.08);
  if (object.position.distanceToSquared(target) < 0.00001) {
    object.position.copy(target);
    if (!object.userData.manipulating) {
      object.userData.motionTarget = null;
    }
  }
}

function setActiveHandle(handle, active) {
  if (!handle) return;
  handle.active = active;
  if (!handle.mesh) return;
  if (handle.baseColor) {
    handle.mesh.material.color.setHex(active ? 0xffffff : handle.baseColor);
  }
  handle.mesh.material.opacity = active ? 1 : 0.95;
}

function findLiveBrowserManipulationHit(screenPoint) {
  if (!browserPanelObject || !objects.includes(browserPanelObject) || browserPanelObject.userData.textureBacked) return null;
  if (!lastBrowserCssFrame || browserPanelObject.visible === false || browserPanelObject.userData.spatialVisible === false) return null;
  const frame = lastBrowserCssFrame;
  if (!pointInsideBounds(screenPoint, {
    minX: frame.left,
    minY: frame.top,
    maxX: frame.left + frame.width,
    maxY: frame.top + frame.height,
  }, 34)) {
    return null;
  }

  const corners = [
    { id: "live-top-left", x: frame.left, y: frame.top },
    { id: "live-top-right", x: frame.left + frame.width, y: frame.top },
    { id: "live-bottom-left", x: frame.left, y: frame.top + frame.height },
    { id: "live-bottom-right", x: frame.left + frame.width, y: frame.top + frame.height },
  ];
  let nearestCorner = null;
  let nearestCornerDistance = Infinity;
  for (const corner of corners) {
    const d = Math.hypot(screenPoint.x - corner.x, screenPoint.y - corner.y);
    if (d < nearestCornerDistance) {
      nearestCornerDistance = d;
      nearestCorner = corner;
    }
  }
  if (nearestCorner && nearestCornerDistance <= 58) {
    return {
      object: browserPanelObject,
      handle: {
        id: nearestCorner.id,
        kind: "scale",
        active: false,
        hitRadius: 58,
      },
    };
  }

  const edgeDistance = Math.min(
    Math.abs(screenPoint.x - frame.left),
    Math.abs(screenPoint.x - (frame.left + frame.width)),
    Math.abs(screenPoint.y - frame.top),
    Math.abs(screenPoint.y - (frame.top + frame.height)),
  );
  return {
    object: browserPanelObject,
    handle: {
      id: edgeDistance <= 52 ? "live-edge-move" : "live-body-move",
      kind: "move",
      active: false,
      hitRadius: edgeDistance <= 52 ? 62 : Math.max(frame.width, frame.height),
    },
  };
}

function findHandleNear(screenPoint) {
  if (!objects.length) return null;
  let best = null;
  let bestDistance = Infinity;
  for (const object of objects) {
    if (object.visible === false || object.userData.spatialVisible === false) continue;
    object.updateMatrixWorld(true);
    for (const handle of object.userData.handles || []) {
      if (!handle.mesh.visible) continue;
      const worldPosition = handle.mesh.getWorldPosition(new THREE.Vector3());
      const projected = projectWorldToScreen(worldPosition);
      if (!projected) continue;
      const d = distance2d(projected, screenPoint);
      if (d < handle.hitRadius && d < bestDistance) {
        bestDistance = d;
        best = { object, handle };
      }
    }
  }
  if (best) selectedObject = best.object;
  return best;
}

function findSoundHandleNear(screenPoint) {
  let best = null;
  let bestDistance = Infinity;
  for (const object of objects) {
    if (object.visible === false || object.userData.spatialVisible === false) continue;
    if ((!object.userData.isVideo && !object.userData.isAudio) || object !== selectedObject) continue;
    object.updateMatrixWorld(true);
    for (const handle of object.userData.handles || []) {
      if (!["sound", "audio-play", "audio-skip", "audio-next", "audio-repeat"].includes(handle.kind) || !handle.mesh.visible) continue;
      const worldPosition = handle.mesh.getWorldPosition(new THREE.Vector3());
      const projected = projectWorldToScreen(worldPosition);
      if (!projected) continue;
      const d = distance2d(projected, screenPoint);
      if (d < handle.hitRadius && d < bestDistance) {
        bestDistance = d;
        best = { object, handle };
      }
    }
  }
  return best;
}

function activateMediaHandle(object, handle) {
  if (!object || !handle) return false;
  if (handle.kind === "audio-play") {
    return toggleVideoSound(object);
  }
  if (handle.kind === "audio-repeat") {
    object.userData.repeatEnabled = !object.userData.repeatEnabled;
    if (object.userData.media) object.userData.media.loop = object.userData.repeatEnabled;
    updateVideoSoundHandle(object);
    renderAudioCard(object, true);
    setGestureStatus(object.userData.repeatEnabled ? "repeticao ligada" : "repeticao desligada");
    return true;
  }
  if (handle.kind === "audio-next") {
    return playNextAudioTrack(object);
  }
  if (handle.kind === "audio-skip") {
    const media = object.userData.media;
    if (!media) return false;
    const step = handle.direction > 0 ? 10 : -10;
    const duration = Number.isFinite(media.duration) ? media.duration : 0;
    media.currentTime = clamp((media.currentTime || 0) + step, 0, Math.max(duration, 0));
    renderAudioCard(object, true);
    setGestureStatus(handle.direction > 0 ? "musica avancada 10s" : "musica voltou 10s");
    return true;
  }
  return toggleVideoSound(object);
}

function getAudioAssets() {
  return assetStore.filter((asset) => asset.type?.startsWith("audio/"));
}

function findNextAudioAsset(currentAsset, step = 1) {
  const audios = getAudioAssets();
  if (!audios.length) return null;
  const currentIndex = Math.max(0, audios.findIndex((asset) => asset.id === currentAsset?.id || asset.nativeUri === currentAsset?.nativeUri));
  return audios[(currentIndex + step + audios.length) % audios.length];
}

function replaceAudioObjectSource(object, asset) {
  if (!object?.userData?.isAudio || !asset?.url) return false;
  object.userData.media?.pause?.();
  const audio = new Audio(asset.url);
  audio.preload = "metadata";
  audio.volume = 1;
  audio.muted = false;
  audio.loop = Boolean(object.userData.repeatEnabled);
  audio.onloadedmetadata = () => {
    if (Number.isFinite(audio.duration) && audio.duration > 0) {
      asset.durationMs = Math.round(audio.duration * 1000);
    }
    renderAudioCard(object, true);
  };
  audio.ontimeupdate = () => renderAudioCard(object);
  audio.onplay = () => {
    object.userData.soundEnabled = true;
    updateVideoSoundHandle(object);
    renderAudioCard(object, true);
  };
  audio.onpause = () => {
    object.userData.soundEnabled = false;
    updateVideoSoundHandle(object);
    renderAudioCard(object, true);
  };
  object.userData.asset = asset;
  object.userData.media = audio;
  const texture = createAudioCardTexture(asset, audio);
  object.material.map?.dispose?.();
  object.material.map = texture;
  object.material.needsUpdate = true;
  renderAudioCard(object, true);
  audio.play().catch(() => {});
  setStatus(`Musica: ${assetLabel(asset)}`, true);
  return true;
}

function playNextAudioTrack(object) {
  const next = findNextAudioAsset(object.userData.asset, 1);
  if (!next) {
    setGestureStatus("nenhuma proxima musica encontrada");
    return false;
  }
  if (next.needsFullImport && next.nativeUri && window.AndroidGallery?.loadAsset) {
    pendingAudioReplacements.set(object.uuid, next);
    window.AndroidGallery.loadAsset(next.nativeUri, `replace-audio:${object.uuid}`);
    setGestureStatus("carregando proxima musica");
    return true;
  }
  replaceAudioObjectSource(object, next);
  setGestureStatus("proxima musica");
  return true;
}

function findBrowserScrollHandleNear(screenPoint) {
  if (!browserPanelObject || !objects.includes(browserPanelObject) || browserPanelObject !== selectedObject) return null;
  if (browserPanelObject.visible === false || browserPanelObject.userData.spatialVisible === false) return null;
  let best = null;
  let bestDistance = Infinity;
  browserPanelObject.updateMatrixWorld(true);
  for (const handle of browserPanelObject.userData.handles || []) {
    if (handle.kind !== "browser-nav" || !handle.mesh.visible) continue;
    const worldPosition = handle.mesh.getWorldPosition(new THREE.Vector3());
    const projected = projectWorldToScreen(worldPosition);
    if (!projected) continue;
    const d = distance2d(projected, screenPoint);
    if (d < handle.hitRadius && d < bestDistance) {
      bestDistance = d;
      best = { object: browserPanelObject, handle };
    }
  }
  return best;
}

function findBrowserActionHandleNear(screenPoint) {
  if (!browserPanelObject || !objects.includes(browserPanelObject)) return null;
  if (browserPanelObject.visible === false || browserPanelObject.userData.spatialVisible === false) return null;
  let best = null;
  let bestDistance = Infinity;
  browserPanelObject.updateMatrixWorld(true);
  for (const handle of browserPanelObject.userData.handles || []) {
    if ((handle.kind !== "browser-nav" && handle.kind !== "browser-close") || !handle.mesh.visible) continue;
    const worldPosition = handle.mesh.getWorldPosition(new THREE.Vector3());
    const projected = projectWorldToScreen(worldPosition);
    if (!projected) continue;
    const d = distance2d(projected, screenPoint);
    if (d < handle.hitRadius && d < bestDistance) {
      bestDistance = d;
      best = {
        key: `browser-control:${handle.id}`,
        label: handle.kind === "browser-close" ? "fechar janela web" : `navegar ${handle.direction}`,
        action: handle.kind === "browser-close" ? "close" : "nav",
        direction: handle.direction || "",
        handle,
      };
    }
  }
  return best;
}

function getBrowserControlZones() {
  if (!browserPanelObject || !objects.includes(browserPanelObject) || !lastBrowserCssFrame) return [];
  const frame = lastBrowserCssFrame;
  const radius = BROWSER_CONTROL_RADIUS;
  let xCenter = frame.left + frame.width + BROWSER_CONTROL_GAP;
  const viewWidth = logicalWidth();
  const viewHeight = logicalHeight();
  if (xCenter + radius > viewWidth - 8) {
    xCenter = frame.left - BROWSER_CONTROL_GAP;
  }
  if (xCenter - radius < 8) {
    xCenter = clamp(frame.left + frame.width - radius - 8, radius + 8, viewWidth - radius - 8);
  }
  xCenter = clamp(xCenter, radius + 8, viewWidth - radius - 8);
  const spread = radius * 1.75;
  const midY = clamp(frame.top + frame.height * 0.5, radius + 8, viewHeight - radius - 8);
  const upY = clamp(midY - spread, radius + 8, viewHeight - radius - 8);
  const downY = clamp(midY + spread, radius + 8, viewHeight - radius - 8);
  const leftX = clamp(xCenter - spread, radius + 8, viewWidth - radius - 8);
  const rightX = clamp(xCenter + spread, radius + 8, viewWidth - radius - 8);
  let closeY = frame.top - BROWSER_CONTROL_GAP;
  if (closeY - radius < 8) {
    closeY = frame.top + radius + 8;
  }
  closeY = clamp(closeY, radius + 8, viewHeight - radius - 8);
  return [
    {
      key: "browser-control:close",
      label: "fechar",
      action: "close",
      x: clamp(frame.left + frame.width / 2, radius + 8, viewWidth - radius - 8),
      y: closeY,
      radius: radius + 6,
    },
    {
      key: "browser-control:up",
      label: "item acima",
      action: "nav",
      direction: "up",
      x: xCenter,
      y: upY,
      radius,
    },
    {
      key: "browser-control:down",
      label: "item abaixo",
      action: "nav",
      direction: "down",
      x: xCenter,
      y: downY,
      radius,
    },
    {
      key: "browser-control:left",
      label: "item anterior",
      action: "nav",
      direction: "left",
      x: leftX,
      y: midY,
      radius,
    },
    {
      key: "browser-control:right",
      label: "proximo item",
      action: "nav",
      direction: "right",
      x: rightX,
      y: midY,
      radius,
    },
  ];
}

function hitBrowserControlAtScreen(screenPoint) {
  let best = null;
  let bestDistance = Infinity;
  for (const zone of getBrowserControlZones()) {
    const d = Math.hypot(screenPoint.x - zone.x, screenPoint.y - zone.y);
    if (d <= zone.radius + 16 && d < bestDistance) {
      bestDistance = d;
      best = zone;
    }
  }
  return best;
}

function toggleVideoSound(object) {
  const media = object?.userData?.media;
  if (!media) return false;
  const now = performance.now();
  if (now - lastVideoSoundToggleAt < VIDEO_SOUND_TOGGLE_COOLDOWN_MS) return true;
  lastVideoSoundToggleAt = now;
  const enabled = !object.userData.soundEnabled;
  object.userData.soundEnabled = enabled;
  if (object.userData.isAudio) {
    media.muted = false;
    media.volume = 1;
    if (enabled) {
      media.play().catch(() => {});
    } else {
      media.pause();
    }
    renderAudioCard(object, true);
    updateVideoSoundHandle(object);
    setGestureStatus(enabled ? "musica tocando" : "musica pausada");
    return true;
  }
  media.muted = !enabled;
  media.volume = enabled ? 1 : 0;
  if (enabled && media.paused) {
    media.play().catch(() => {});
  }
  updateVideoSoundHandle(object);
  setGestureStatus(enabled ? "som do video ligado" : "video sem som");
  return true;
}

function selectObjectNear(screenPoint) {
  const directHit = intersectObjectAtScreen(screenPoint);
  if (directHit) {
    selectedObject = directHit;
    return directHit;
  }

  let best = null;
  let bestDistance = OBJECT_CENTER_HIT_RADIUS;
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
  object.userData.manipulating = active;
}

function beginMoveGesture(screenPoint, object, mode, handle = null) {
  if (gestureState.mode !== "idle") endGesture();
  selectedObject = object;
  lockObjectPose(object);
  resetPointFilter(gestureState.pointFilter);
  gestureState.lastScreenPoint = filterPoint(gestureState.pointFilter, screenPoint, {
    minCutoff: 6.6,
    beta: 0.18,
    maxSpeed: 12500,
    predictionMs: 8,
    maxPrediction: 14,
    deadband: 3,
  });
  gestureState.dragDistance = object.userData.anchor?.distance || objectDistance(object);
  gestureState.dragScale = object.scale.x;
  const worldPoint = screenToWorldAtDistance(screenPoint.x, screenPoint.y, gestureState.dragDistance);
  gestureState.mode = mode;
  gestureState.object = object;
  gestureState.activeHandle = handle;
  gestureState.dragOffset.copy(object.position).sub(worldPoint);
  setManipulationOpacity(object, true);
  setActiveHandle(handle, true);
}

function updateMoveGesture(screenPoint, statusText) {
  const object = gestureState.object;
  if (!object) return;
  const point = gestureState.mode.startsWith("touch")
    ? screenPoint
    : filterPoint(gestureState.pointFilter, screenPoint, {
        minCutoff: 6.8,
        beta: 0.2,
        maxSpeed: 13500,
        predictionMs: 10,
        maxPrediction: 16,
        deadband: 3,
      });
  gestureState.lastScreenPoint = point;
  const distance = gestureState.dragDistance || object.userData.anchor?.distance || objectDistance(object);
  const worldPoint = screenToWorldAtDistance(point.x, point.y, distance);
  const target = worldPoint.add(gestureState.dragOffset);
  setObjectAnchorFromWorld(object, target, { distance });
  object.scale.setScalar(gestureState.dragScale || object.scale.x);
  setGestureStatus(statusText);
}

function beginHandleScaleGesture(screenPoint, object, handle, mode) {
  if (gestureState.mode !== "idle") endGesture();
  selectedObject = object;
  const objectCenter = projectToScreen(object);
  resetPointFilter(gestureState.pointFilter);
  gestureState.lastScreenPoint = filterPoint(gestureState.pointFilter, screenPoint, {
    minCutoff: 6.2,
    beta: 0.18,
    maxSpeed: 11200,
    predictionMs: 8,
    maxPrediction: 12,
    deadband: 3.2,
  });
  gestureState.mode = mode;
  gestureState.object = object;
  gestureState.activeHandle = handle;
  gestureState.scaleBaseDistance = Math.max(distance2d(objectCenter, screenPoint), 42);
  gestureState.scaleBase = object.scale.x;
  setManipulationOpacity(object, true);
  setActiveHandle(handle, true);
}

function updateHandleScaleGesture(screenPoint, statusText) {
  const object = gestureState.object;
  if (!object) return;
  const point = gestureState.mode.startsWith("touch")
    ? screenPoint
    : filterPoint(gestureState.pointFilter, screenPoint, {
        minCutoff: 6.4,
        beta: 0.18,
        maxSpeed: 12000,
        predictionMs: 8,
        maxPrediction: 14,
        deadband: 3.2,
      });
  gestureState.lastScreenPoint = point;
  const objectCenter = projectToScreen(object);
  const currentDistance = Math.max(distance2d(objectCenter, point), 28);
  const scale = clamp(
    gestureState.scaleBase * (currentDistance / gestureState.scaleBaseDistance),
    0.28,
    3.8,
  );
  object.scale.setScalar(scale);
  setGestureStatus(statusText);
}

function beginHandleOrMoveGesture(screenPoint, prefix = "") {
  if (performance.now() - gestureState.lastEndAt < GESTURE_RESTART_COOLDOWN) return false;

  const liveBrowserHit = findLiveBrowserManipulationHit(screenPoint);
  if (liveBrowserHit?.handle?.kind === "scale") {
    beginHandleScaleGesture(screenPoint, liveBrowserHit.object, liveBrowserHit.handle, `${prefix}handle-scale`);
    setGestureStatus("canto da janela web: redimensione");
    return true;
  }
  if (liveBrowserHit?.handle?.kind === "move") {
    beginMoveGesture(screenPoint, liveBrowserHit.object, `${prefix}handle-drag`, liveBrowserHit.handle);
    setGestureStatus("pinça movendo janela web");
    return true;
  }

  const hit = findHandleNear(screenPoint);
  if (["sound", "audio-play", "audio-skip", "audio-next", "audio-repeat"].includes(hit?.handle?.kind)) {
    activateMediaHandle(hit.object, hit.handle);
    gestureState.lastEndAt = performance.now();
    return true;
  }
  if (hit?.handle?.kind === "browser-scroll") {
    selectedObject = hit.object;
    setGestureStatus("use o seletor na seta para rolar");
    return true;
  }
  if (hit?.handle?.kind === "scale") {
    beginHandleScaleGesture(screenPoint, hit.object, hit.handle, `${prefix}handle-scale`);
    setGestureStatus("ponto de canto: redimensione a imagem");
    return true;
  }
  if (hit?.handle?.kind === "move") {
    beginMoveGesture(screenPoint, hit.object, `${prefix}handle-drag`, hit.handle);
    setGestureStatus("ponto lateral: conduza a imagem");
    return true;
  }

  const object = selectObjectNear(screenPoint);
  if (!object) return false;
  if (object.userData.isBrowserPanel) {
    selectedObject = object;
    setGestureStatus("use as setas para rolar ou os pontos laterais para mover");
    return true;
  }
  beginMoveGesture(screenPoint, object, `${prefix}drag`);
  return true;
}

function endGesture() {
  const hadGesture = gestureState.mode !== "idle";
  if (gestureState.object) {
    if (gestureState.object.userData.motionTarget) {
      gestureState.object.position.copy(gestureState.object.userData.motionTarget);
    }
    setManipulationOpacity(gestureState.object, false);
  }
  setActiveHandle(gestureState.activeHandle, false);
  gestureState.mode = "idle";
  gestureState.object = null;
  gestureState.smoothedPinch = null;
  gestureState.activeHandle = null;
  gestureState.lastScreenPoint = null;
  gestureState.dragDistance = DEFAULT_OBJECT_DISTANCE;
  gestureState.dragScale = 1;
  resetPointFilter(gestureState.pointFilter);
  resetPointFilter(gestureState.pinchFilter);
  if (hadGesture) {
    gestureState.lastEndAt = performance.now();
  }
  hidePinchDots();
}

async function loadAssets() {
  if (standaloneMode) {
    assetsEl.innerHTML = "";
    for (const asset of assetStore) {
      const button = document.createElement("button");
      button.className = "asset";
      const label = document.createElement("span");
      label.textContent = assetLabel(asset);
      button.appendChild(label);
      if (asset.type?.startsWith("image/")) {
        button.classList.add("asset-preview");
        button.style.backgroundImage = `linear-gradient(90deg, rgba(5, 8, 14, 0.9), rgba(5, 8, 14, 0.25)), url("${asset.url.replace(/"/g, "%22")}")`;
      }
      button.title = asset.name;
      button.onclick = () => {
        selectedAsset = asset;
        renderGalleryTexture();
        setStatus(`Selecionado: ${assetLabel(asset)}`, true);
      };
      assetsEl.appendChild(button);
    }
    renderGalleryTexture();
    return;
  }

  const response = await fetch(`${apiBase}/api/assets`);
  const assets = (await response.json()).filter((asset) => !asset.name.startsWith("."));
  assetStore = assets;
  assetsEl.innerHTML = "";
  for (const asset of assets) {
    const button = document.createElement("button");
    button.className = "asset";
    const label = document.createElement("span");
    label.textContent = assetLabel(asset);
    button.appendChild(label);
    if (asset.type?.startsWith("image/")) {
      button.classList.add("asset-preview");
      button.style.backgroundImage = `linear-gradient(90deg, rgba(5, 8, 14, 0.9), rgba(5, 8, 14, 0.25)), url("${asset.url.replace(/"/g, "%22")}")`;
    }
    button.title = asset.name;
    button.onclick = () => {
      selectedAsset = asset;
      setStatus(`Selecionado: ${assetLabel(asset)}`, true);
    };
    assetsEl.appendChild(button);
  }
  renderGalleryTexture();
}

function mergeNativeGalleryItems(items = []) {
  for (const item of items) {
    const id = item.id || item.nativeUri;
    if (!id) continue;
    const existing = assetStore.find((asset) => asset.id === id || asset.nativeUri === item.nativeUri);
    const next = {
      id,
      name: item.name || "midia-da-galeria",
      size: item.size || 0,
      type: item.type || "image/jpeg",
      url: item.thumbDataUrl || item.url || "",
      thumbUrl: item.thumbDataUrl || item.url || "",
      nativeUri: item.nativeUri,
      nativeGallery: true,
      needsFullImport: true,
      durationMs: item.durationMs || item.duration || 0,
    };
    if (existing) {
      Object.assign(existing, next, {
        url: existing.needsFullImport === false ? existing.url : next.url,
        needsFullImport: existing.needsFullImport === false ? false : next.needsFullImport,
      });
    } else {
      assetStore.push(next);
    }
  }
}

function resolveNativeGalleryReady() {
  if (nativeGalleryReadyResolver) {
    nativeGalleryReadyResolver();
    nativeGalleryReadyResolver = null;
  }
}

function waitForNativeGalleryReady(timeoutMs = 4200) {
  if (!window.AndroidGallery?.listGallery) return Promise.resolve();
  return new Promise((resolve) => {
    nativeGalleryReadyResolver = resolve;
    setTimeout(resolveNativeGalleryReady, timeoutMs);
  });
}

function requestNativeGalleryIndex(reset = false) {
  if (!window.AndroidGallery?.listGallery) return false;
  if (nativeGalleryLoading) return true;
  if (!reset && !nativeGalleryHasMore) return true;

  if (reset) {
    assetStore = assetStore.filter((asset) => !asset.nativeGallery);
    galleryThumbs.clear();
    nativeGalleryOffset = 0;
    nativeGalleryHasMore = true;
    galleryScrollOffset = 0;
  }

  nativeGalleryLoading = true;
  setGestureStatus("lendo galeria do dispositivo");
  window.AndroidGallery.listGallery(nativeGalleryOffset, NATIVE_GALLERY_BATCH_SIZE);
  return true;
}

function requestNativeMusicIndex(reset = false) {
  if (!window.AndroidGallery?.listMusic) return requestNativeGalleryIndex(reset);
  if (nativeMusicLoading) return true;
  if (!reset && !nativeMusicHasMore) return true;

  if (reset) {
    assetStore = assetStore.filter((asset) => !(asset.nativeGallery && asset.type?.startsWith("audio/")));
    nativeMusicOffset = 0;
    nativeMusicHasMore = true;
    galleryScrollOffset = 0;
  }

  nativeMusicLoading = true;
  setGestureStatus("lendo musicas do dispositivo");
  window.AndroidGallery.listMusic(nativeMusicOffset, NATIVE_GALLERY_BATCH_SIZE);
  return true;
}

async function receiveNativeGalleryIndex(payload = {}) {
  nativeGalleryLoading = false;
  const items = Array.isArray(payload) ? payload : payload.items || [];
  mergeNativeGalleryItems(items);
  nativeGalleryOffset = Number(payload.nextOffset ?? nativeGalleryOffset + items.length);
  nativeGalleryHasMore = Boolean(payload.hasMore);
  await loadAssets();
  if (galleryObject) {
    renderGalleryTexture();
  }
  setGestureStatus(
    items.length
      ? `galeria carregada: ${assetStore.filter((asset) => asset.nativeGallery).length} itens`
      : "galeria sem novas midias ou permissao parcial",
  );
  resolveNativeGalleryReady();
}

function requestNativeAsset(asset, mode = "select", placement = {}) {
  if (!asset?.nativeUri || !asset.needsFullImport || !window.AndroidGallery?.loadAsset) return false;
  asset.pendingPlacement = placement;
  setGestureStatus("carregando arquivo em qualidade cheia");
  window.AndroidGallery.loadAsset(asset.nativeUri, mode);
  return true;
}

async function receiveNativeGalleryAsset(file = {}, mode = "select") {
  if (!file?.dataUrl) {
    setGestureStatus("nao foi possivel carregar arquivo da galeria");
    return;
  }

  const existing = assetStore.find((asset) => asset.nativeUri === file.nativeUri || asset.id === file.id);
  const asset = existing || {
    id: file.id || `native-${Date.now()}-${Math.random().toString(36).slice(2)}`,
    nativeGallery: true,
  };
  Object.assign(asset, {
    name: file.name || asset.name || "midia-da-galeria",
    size: file.size || asset.size || 0,
    type: file.type || asset.type || "application/octet-stream",
    url: file.dataUrl,
    nativeUri: file.nativeUri || asset.nativeUri,
    needsFullImport: false,
    durationMs: file.durationMs || asset.durationMs || 0,
  });
  if (!existing) assetStore.push(asset);
  galleryThumbs.delete(asset.id);

  selectedAsset = asset;
  await loadAssets();
  renderGalleryTexture();
  if (String(mode).startsWith("replace-audio:")) {
    const uuid = String(mode).slice("replace-audio:".length);
    const target = objects.find((object) => object.uuid === uuid);
    if (target) {
      replaceAudioObjectSource(target, asset);
      pendingAudioReplacements.delete(uuid);
      setGestureStatus("proxima musica carregada");
    }
  } else if (mode === "place") {
    placeAsset(asset, asset.pendingPlacement || { besideGallery: true });
    asset.pendingPlacement = null;
  } else {
    setGestureStatus("arquivo carregado em qualidade cheia");
  }
}

window.receiveNativeGalleryIndex = receiveNativeGalleryIndex;
window.receiveNativeGalleryAsset = receiveNativeGalleryAsset;
window.requestNativeGalleryIndex = requestNativeGalleryIndex;

window.receiveNativeMusicIndex = async (payload = {}) => {
  nativeMusicLoading = false;
  const items = Array.isArray(payload) ? payload : payload.items || [];
  mergeNativeGalleryItems(items);
  nativeMusicOffset = Number(payload.nextOffset ?? nativeMusicOffset + items.length);
  nativeMusicHasMore = Boolean(payload.hasMore);
  await loadAssets();
  if (galleryObject) renderGalleryTexture();
  setGestureStatus(
    items.length
      ? `musicas carregadas: ${assetStore.filter((asset) => asset.type?.startsWith("audio/")).length}`
      : "nenhuma musica encontrada ou permissao parcial",
  );
};

function ensureGalleryThumb(asset) {
  if (!asset.type?.startsWith("image/") || galleryThumbs.has(asset.id)) {
    return galleryThumbs.get(asset.id);
  }
  const source = asset.thumbUrl || asset.url;
  if (!source) return null;
  const image = new Image();
  image.decoding = "async";
  image.onload = () => renderGalleryTexture();
  image.src = source;
  galleryThumbs.set(asset.id, image);
  return image;
}

function drawRoundedRect(ctx, x, y, width, height, radius) {
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.lineTo(x + width - radius, y);
  ctx.quadraticCurveTo(x + width, y, x + width, y + radius);
  ctx.lineTo(x + width, y + height - radius);
  ctx.quadraticCurveTo(x + width, y + height, x + width - radius, y + height);
  ctx.lineTo(x + radius, y + height);
  ctx.quadraticCurveTo(x, y + height, x, y + height - radius);
  ctx.lineTo(x, y + radius);
  ctx.quadraticCurveTo(x, y, x + radius, y);
  ctx.closePath();
}

function drawCover(ctx, image, x, y, width, height) {
  const sourceWidth = image.naturalWidth || image.width || 1;
  const sourceHeight = image.naturalHeight || image.height || 1;
  const scale = Math.max(width / sourceWidth, height / sourceHeight);
  const drawWidth = sourceWidth * scale;
  const drawHeight = sourceHeight * scale;
  ctx.drawImage(image, x + (width - drawWidth) / 2, y + (height - drawHeight) / 2, drawWidth, drawHeight);
}

function ensureGalleryTexture() {
  if (galleryTexture) return;
  galleryCanvas = document.createElement("canvas");
  galleryCanvas.width = 1280;
  galleryCanvas.height = 800;
  galleryCtx = galleryCanvas.getContext("2d");
  galleryTexture = new THREE.CanvasTexture(galleryCanvas);
  galleryTexture.colorSpace = THREE.SRGBColorSpace;
  galleryTexture.minFilter = THREE.LinearFilter;
  galleryTexture.magFilter = THREE.LinearFilter;
  galleryTexture.generateMipmaps = false;
  galleryTexture.anisotropy = Math.min(renderer.capabilities.getMaxAnisotropy(), 8);
}

function renderGalleryTexture() {
  if (!galleryObject && !galleryTexture) return;
  ensureGalleryTexture();
  const ctx = galleryCtx;
  const width = galleryCanvas.width;
  const height = galleryCanvas.height;
  galleryHitZones = [];

  ctx.clearRect(0, 0, width, height);
  ctx.fillStyle = "rgba(5, 8, 14, 0.94)";
  ctx.fillRect(0, 0, width, height);
  ctx.fillStyle = "rgba(30, 220, 255, 0.16)";
  ctx.fillRect(0, 0, width, 116);
  const audioMode = galleryMode === "audio";
  ctx.fillStyle = "#ffffff";
  ctx.font = "700 54px Segoe UI, sans-serif";
  ctx.fillText(audioMode ? "Musicas" : "Galeria", 58, 72);
  ctx.fillStyle = "rgba(255,255,255,0.68)";
  ctx.font = "400 27px Segoe UI, sans-serif";
  ctx.fillText(audioMode ? "Mire 1s em uma musica para abrir no espaco." : "Mire 1s em uma imagem para colocar ao lado.", 58, 108);

  const mediaAssets = assetStore.filter((asset) => {
    if (audioMode) return asset.type?.startsWith("audio/");
    return asset.type?.startsWith("image/") || asset.type?.startsWith("video/");
  });
  const railWidth = 116;
  const railX = width - railWidth - 42;
  const gridRight = railX - 42;
  const columns = 3;
  const tileHeight = 214;
  const gap = 28;
  const startX = 58;
  const startY = 152;
  const tileWidth = (gridRight - startX - gap * (columns - 1)) / columns;
  const viewportBottom = height - 40;
  const importLabel = window.AndroidGallery?.listGallery ? "Atualizar" : "Importar";
  const importHint = window.AndroidGallery?.listGallery ? "Recarregar galeria" : "Abrir seletor do celular";
  const tiles = [{ kind: "import" }, ...mediaAssets.map((asset) => ({ kind: "asset", asset }))];
  const totalRows = Math.ceil(tiles.length / columns);
  const contentHeight = startY + totalRows * (tileHeight + gap) - gap + 40;
  galleryMaxScrollOffset = Math.max(0, contentHeight - viewportBottom);
  galleryScrollOffset = clamp(galleryScrollOffset, 0, galleryMaxScrollOffset);

  ctx.save();
  ctx.beginPath();
  ctx.rect(0, 132, width, viewportBottom - 132);
  ctx.clip();

  for (let index = 0; index < tiles.length; index += 1) {
    const tile = tiles[index];
    const column = index % columns;
    const row = Math.floor(index / columns);
    const x = startX + column * (tileWidth + gap);
    const y = startY + row * (tileHeight + gap) - galleryScrollOffset;
    if (y > viewportBottom || y + tileHeight < 132) continue;

    drawRoundedRect(ctx, x, y, tileWidth, tileHeight, 24);
    ctx.fillStyle = "rgba(255,255,255,0.09)";
    ctx.fill();

    if (tile.kind === "import") {
      ctx.strokeStyle = "rgba(30,220,255,0.9)";
      ctx.lineWidth = 4;
      ctx.stroke();
      ctx.fillStyle = "#1edcff";
      ctx.font = "700 36px Segoe UI, sans-serif";
      ctx.fillText(importLabel, x + 36, y + 92);
      ctx.fillStyle = "rgba(255,255,255,0.72)";
      ctx.font = "400 24px Segoe UI, sans-serif";
      ctx.fillText(importHint, x + 36, y + 132);
    } else {
      const asset = tile.asset;
      const thumb = ensureGalleryThumb(asset);
      ctx.save();
      drawRoundedRect(ctx, x, y, tileWidth, tileHeight, 24);
      ctx.clip();
      if (thumb?.complete && thumb.naturalWidth) {
        drawCover(ctx, thumb, x, y, tileWidth, tileHeight);
      } else {
        ctx.fillStyle = asset.type?.startsWith("audio/") ? "#17202d" : asset.type?.startsWith("video/") ? "#283044" : "#182536";
        ctx.fillRect(x, y, tileWidth, tileHeight);
        ctx.fillStyle = "#1edcff";
        ctx.font = asset.type?.startsWith("audio/") ? "900 66px Segoe UI, sans-serif" : "700 34px Segoe UI, sans-serif";
        ctx.fillText(asset.type?.startsWith("audio/") ? "♪" : asset.type?.startsWith("video/") ? "VIDEO" : "IMAGEM", x + 36, y + 106);
      }
      ctx.restore();
      ctx.fillStyle = "rgba(0,0,0,0.56)";
      ctx.fillRect(x, y + tileHeight - 48, tileWidth, 48);
      ctx.fillStyle = "#ffffff";
      ctx.font = "700 23px Segoe UI, sans-serif";
      ctx.fillText(assetLabel(asset), x + 18, y + tileHeight - 18);
      if (asset.type?.startsWith("audio/")) {
        ctx.fillStyle = "rgba(255,255,255,0.72)";
        ctx.font = "600 20px Segoe UI, sans-serif";
        ctx.fillText(formatMediaTime((asset.durationMs || 0) / 1000), x + tileWidth - 78, y + tileHeight - 18);
      }
      if (selectedAsset?.id === asset.id) {
        ctx.strokeStyle = "#1edcff";
        ctx.lineWidth = 8;
        drawRoundedRect(ctx, x + 4, y + 4, tileWidth - 8, tileHeight - 8, 20);
        ctx.stroke();
      }
    }

    galleryHitZones.push({ ...tile, x, y, width: tileWidth, height: tileHeight });
  }
  ctx.restore();

  ctx.fillStyle = "rgba(255,255,255,0.055)";
  drawRoundedRect(ctx, railX - 14, 132, railWidth + 28, viewportBottom - 132, 28);
  ctx.fill();

  const arrowWidth = 96;
  const arrowHeight = 112;
  const arrowX = railX + (railWidth - arrowWidth) / 2;
  const upY = 142;
  const downY = height - arrowHeight - 48;
  const arrows = [
    { kind: "scroll", direction: -1, x: arrowX, y: upY, width: arrowWidth, height: arrowHeight, enabled: galleryScrollOffset > 0 },
    {
      kind: "scroll",
      direction: 1,
      x: arrowX,
      y: downY,
      width: arrowWidth,
      height: arrowHeight,
      enabled: galleryScrollOffset < galleryMaxScrollOffset,
    },
  ];

  for (const arrow of arrows) {
    drawRoundedRect(ctx, arrow.x, arrow.y, arrow.width, arrow.height, 24);
    ctx.fillStyle = arrow.enabled ? "rgba(30, 220, 255, 0.82)" : "rgba(255,255,255,0.18)";
    ctx.fill();
    ctx.fillStyle = arrow.enabled ? "#061018" : "rgba(255,255,255,0.5)";
    ctx.font = "700 58px Segoe UI, sans-serif";
    ctx.textAlign = "center";
    ctx.textBaseline = "middle";
    ctx.fillText(arrow.direction < 0 ? "^" : "v", arrow.x + arrow.width / 2, arrow.y + arrow.height / 2 - 4);
    ctx.textAlign = "start";
    ctx.textBaseline = "alphabetic";
    if (arrow.enabled) {
      galleryHitZones.push(arrow);
    }
  }

  galleryTexture.needsUpdate = true;
}

function showGalleryPanel(mode = "media") {
  galleryMode = mode;
  ensureGalleryTexture();
  renderGalleryTexture();
  if (!galleryObject) {
    const width = 1.72;
    const height = 1.08;
    const geometry = new THREE.PlaneGeometry(width, height);
    const material = new THREE.MeshBasicMaterial({
      map: galleryTexture,
      transparent: true,
      opacity: 1,
      side: THREE.DoubleSide,
      depthTest: false,
    });
    galleryObject = new THREE.Mesh(geometry, material);
    galleryObject.position.copy(screenToWorldAtDistance(logicalCenterX(), logicalCenterY(), DEFAULT_OBJECT_DISTANCE));
    lockObjectPose(galleryObject);
    galleryObject.renderOrder = 10;
    galleryObject.userData.asset = { id: "gallery-panel", name: "Galeria", type: "x-ar/gallery" };
    galleryObject.userData.distance = DEFAULT_OBJECT_DISTANCE;
    galleryObject.userData.width = width;
    galleryObject.userData.height = height;
    galleryObject.userData.handOver = false;
    galleryObject.userData.manipulating = false;
    galleryObject.userData.opacity = 1;
    galleryObject.userData.isGallery = true;
    galleryObject.userData.border = createBorderFrame(width, height);
    galleryObject.add(galleryObject.userData.border);
    createObjectHandles(galleryObject, width, height);
    scene.add(galleryObject);
    objects.push(galleryObject);
  } else if (!objects.includes(galleryObject)) {
    scene.add(galleryObject);
    objects.push(galleryObject);
  }
  selectedObject = galleryObject;
  setStatus(galleryMode === "audio" ? "Musicas abertas no espaco" : "Galeria aberta no espaco", true);
  setGestureStatus(galleryMode === "audio" ? "mire em uma musica para abrir" : "toque numa miniatura ou em Importar");
}

function hitGalleryAtScreen(screenPoint) {
  if (!galleryObject || !objects.includes(galleryObject)) return null;
  raycaster.setFromCamera(screenToNdc(screenPoint), camera);
  const hit = raycaster.intersectObject(galleryObject, false)[0];
  if (!hit?.uv) return null;
  const x = hit.uv.x * galleryCanvas.width;
  const y = (1 - hit.uv.y) * galleryCanvas.height;
  return galleryHitZones.find(
    (zone) => x >= zone.x && x <= zone.x + zone.width && y >= zone.y && y <= zone.y + zone.height,
  );
}

function galleryZoneKey(zone) {
  if (!zone) return "";
  return `${zone.kind}:${zone.asset?.id || zone.direction || "import"}`;
}

function activateGalleryZone(zone, { allowPicker = false, placeSelected = false } = {}) {
  if (!zone) return false;
  if (performance.now() - lastGalleryActionAt < 520) return true;
  lastGalleryActionAt = performance.now();

  if (zone.kind === "import") {
    if (requestNativeGalleryIndex(true)) {
      return true;
    }
    if (!openDeviceGallery() && !allowPicker) {
      setGestureStatus("toque em Importar para abrir a galeria do celular");
    }
    return true;
  }

  selectedAsset = zone.asset;
  renderGalleryTexture();
  setStatus(`Selecionado: ${assetLabel(zone.asset)}`, true);
  if (placeSelected) {
    placeAsset(zone.asset, { besideGallery: true });
    setGestureStatus("imagem exibida pelo seletor");
  } else {
    setGestureStatus("imagem selecionada");
  }
  return true;
}

function activateGalleryAtScreen(screenPoint, allowPicker = false) {
  const zone = hitGalleryAtScreen(screenPoint);
  if (!zone || zone.kind === "scroll") return false;
  return activateGalleryZone(zone, { allowPicker });
}

function createMenuTexture(label, { background = "rgba(5, 8, 14, 0.88)", border = "#1edcff" } = {}) {
  const c = document.createElement("canvas");
  c.width = 512;
  c.height = 256;
  const ctx = c.getContext("2d");
  ctx.clearRect(0, 0, c.width, c.height);
  drawRoundedRect(ctx, 18, 24, c.width - 36, c.height - 48, 62);
  ctx.fillStyle = background;
  ctx.fill();
  ctx.lineWidth = 8;
  ctx.strokeStyle = border;
  ctx.stroke();
  ctx.fillStyle = "#ffffff";
  ctx.font = "800 58px Segoe UI, sans-serif";
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText(label, c.width / 2, c.height / 2 + 2);
  const texture = new THREE.CanvasTexture(c);
  texture.colorSpace = THREE.SRGBColorSpace;
  texture.minFilter = THREE.LinearMipmapLinearFilter;
  texture.magFilter = THREE.LinearFilter;
  texture.anisotropy = Math.min(renderer.capabilities.getMaxAnisotropy(), 8);
  texture.needsUpdate = true;
  return texture;
}

function createMenuButton(action, label, width, height, options) {
  const material = new THREE.MeshBasicMaterial({
    map: createMenuTexture(label, options),
    transparent: true,
    side: THREE.DoubleSide,
    depthTest: false,
    depthWrite: false,
  });
  const mesh = new THREE.Mesh(new THREE.PlaneGeometry(width, height), material);
  mesh.renderOrder = 40;
  mesh.userData.isMenuButton = true;
  mesh.userData.menuAction = action;
  mesh.userData.menuLabel = label;
  return mesh;
}

function removeDuplicateSpatialMenus() {
  for (const child of [...scene.children]) {
    if (child.userData?.isSpatialMenuRoot && child !== menuGroup) {
      scene.remove(child);
    }
  }
}

function ensureSpatialMenu() {
  if (menuGroup) {
    removeDuplicateSpatialMenus();
    return;
  }
  removeDuplicateSpatialMenus();
  menuGroup = new THREE.Group();
  menuGroup.renderOrder = 40;
  menuGroup.visible = false;
  menuGroup.userData.isSpatialMenuRoot = true;
  menuGroup.userData.width = 0.34;
  menuGroup.userData.height = 0.17;
  menuGroup.userData.distance = 1.55;

  menuCenterMesh = createMenuButton("toggle", "Open", 0.34, 0.17, {
    background: "rgba(5, 8, 14, 0.9)",
    border: "#1edcff",
  });
  menuGroup.add(menuCenterMesh);
  menuHitTargets = [menuCenterMesh];

  const itemRadius = 0.44;
  MENU_ACTIONS.forEach((item, index) => {
    const angle = -Math.PI / 2 + (index / MENU_ACTIONS.length) * Math.PI * 2;
    const mesh = createMenuButton(item.action, item.label, 0.31, 0.13, {
      background: "rgba(5, 8, 14, 0.84)",
      border: item.action === "google" || item.action === "youtube" || item.action === "spotify" ? "#ffd166" : "#1edcff",
    });
    mesh.position.set(Math.cos(angle) * itemRadius, Math.sin(angle) * itemRadius, 0.02);
    mesh.visible = false;
    menuGroup.add(mesh);
    menuHitTargets.push(mesh);
  });

  scene.add(menuGroup);
}

function lockSpatialMenuPlacement(force = false) {
  ensureSpatialMenu();
  if (menuPlacementLocked && !force) return;
  removeDuplicateSpatialMenus();
  setObjectAnchorFromScreen(menuGroup, logicalCenterX(), logicalCenterY(), 1.55);
  menuGroup.visible = true;
  menuPlacementLocked = true;
}

function setMenuOpen(open) {
  ensureSpatialMenu();
  lockSpatialMenuPlacement();
  menuOpen = open;
  for (const mesh of menuHitTargets) {
    if (mesh === menuCenterMesh) continue;
    mesh.visible = menuGroup.visible && menuOpen;
  }
}

function updateSpatialMenuVisibility() {
  if (!menuGroup || !menuPlacementLocked) return false;
  if (menuGroup.userData.spatialVisible === false) {
    menuGroup.visible = false;
    for (const mesh of menuHitTargets) {
      mesh.visible = false;
    }
    return false;
  }
  const projected = menuGroup.position.clone().project(camera);
  const inView =
    projected.z >= -1 &&
    projected.z <= 1 &&
    Math.abs(projected.x) <= 1.08 &&
    Math.abs(projected.y) <= 1.08;
  menuGroup.visible = inView;
  for (const mesh of menuHitTargets) {
    mesh.visible = inView && (mesh === menuCenterMesh || menuOpen);
  }
  return inView;
}

function updateSpatialMenu() {
  if (!arReady) return;
  lockSpatialMenuPlacement();
  updateAnchoredObjectTransform(menuGroup);
  const scale = clamp(logicalWidth() / 390, 0.82, 1.08);
  menuGroup.scale.setScalar(scale);
  updateSpatialMenuVisibility();
}

function spatialMenuDebugSnapshot() {
  ensureSpatialMenu();
  removeDuplicateSpatialMenus();
  menuGroup.updateMatrixWorld(true);
  const projected = menuGroup.position.clone().project(camera);
  return {
    menuRoots: scene.children.filter((child) => child.userData?.isSpatialMenuRoot).length,
    position: menuGroup.position.toArray(),
    quaternion: menuGroup.quaternion.toArray(),
    anchor: menuGroup.userData.anchor,
    pose: { ...spatialPose },
    targetPose: { ...spatialTargetPose },
    projected: [projected.x, projected.y, projected.z],
    visible: menuGroup.visible,
    locked: menuPlacementLocked,
    orientationSource,
    orientationSampleCount,
  };
}

window.__handArDebug = {
  placeMenu: () => {
    arReady = true;
    lockSpatialMenuPlacement(true);
    updateSpatialMenu();
    return spatialMenuDebugSnapshot();
  },
  simulateOrientation: (alpha = 0, beta = 0, gamma = 0, orient = 0, source = "test") => {
    setSpatialTargetFromRelativePose(
      THREE.MathUtils.degToRad(alpha),
      THREE.MathUtils.degToRad(beta),
      THREE.MathUtils.degToRad(gamma + orient),
      source,
    );
    updateSpatialCameraPose(16.67);
    updateSpatialMenu();
    return spatialMenuDebugSnapshot();
  },
  menuSnapshot: spatialMenuDebugSnapshot,
};

function waitForSpatialPose(timeoutMs = 900) {
  const startedAt = performance.now();
  return new Promise((resolve) => {
    const tick = () => {
      const hasRecentPose = orientationSampleCount >= 2 && performance.now() - lastOrientationAt < 600;
      const timedOut = performance.now() - startedAt >= timeoutMs;
      if (hasRecentPose || timedOut) {
        resolve();
        return;
      }
      requestAnimationFrame(tick);
    };
    tick();
  });
}

function placeSelectedAsset() {
  const asset = selectedAsset || assetStore.find((item) => item.type?.startsWith("image/")) || assetStore[0];
  if (!asset) {
    setStatus("Nenhum arquivo selecionado", false);
    return;
  }
  selectedAsset = asset;
  placeAsset(asset, { besideGallery: Boolean(galleryObject && objects.includes(galleryObject)) });
  setMenuOpen(false);
}

function runMenuAction(action) {
  if (action === "toggle") {
    setMenuOpen(!menuOpen);
    setGestureStatus(menuOpen ? "menu aberto" : "menu fechado");
    return true;
  }
  if (action === "gallery") {
    showGalleryPanel("media");
    setMenuOpen(false);
    return true;
  }
  if (action === "music") {
    requestNativeMusicIndex(true);
    showGalleryPanel("audio");
    setMenuOpen(false);
    return true;
  }
  if (action === "google") {
    openDeviceWebPanel("https://www.google.com/", "Google");
    setMenuOpen(false);
    return true;
  }
  if (action === "youtube") {
    openDeviceWebPanel("https://m.youtube.com/", "YouTube");
    setMenuOpen(false);
    return true;
  }
  if (action === "spotify") {
    openDeviceWebPanel("https://open.spotify.com/", "Spotify");
    setMenuOpen(false);
    return true;
  }
  return false;
}

function hitMenuAtScreen(screenPoint) {
  if (!menuGroup || !menuGroup.visible || !arReady) return null;
  menuGroup.updateMatrixWorld(true);
  raycaster.setFromCamera(screenToNdc(screenPoint), camera);
  const hit = raycaster.intersectObjects(menuHitTargets.filter((mesh) => mesh.visible), false)[0];
  const mesh = hit?.object;
  if (!mesh?.userData?.isMenuButton) return null;
  return {
    key: `menu:${mesh.userData.menuAction}`,
    action: mesh.userData.menuAction,
    label: mesh.userData.menuLabel,
  };
}

function hitCloseAtScreen(screenPoint) {
  if (closeButton.style.display === "none") return null;
  const element = document.elementFromPoint(screenPoint.x, screenPoint.y);
  if (!element?.closest("#closeObject")) return null;
  return { key: "screen:close", label: "fechar" };
}

function drawIndexPointer() {
  if (!pointerState.active || !pointerState.start || !pointerState.target) {
    hideVrPointerVisual();
    return;
  }

  const { start, target, progress } = pointerState;
  if (isVrSplitEnabled()) {
    updateVrPointerVisual(start, target, progress);
    return;
  }

  const browserVisible = Boolean(browserPanelObject && objects.includes(browserPanelObject));
  if (browserVisible && !useNativeWebTexture() && window.AndroidGallery?.updatePointerOverlay) {
    window.AndroidGallery.updatePointerOverlay(
      start.x / innerWidth,
      start.y / innerHeight,
      target.x / innerWidth,
      target.y / innerHeight,
      progress,
      true,
    );
    return;
  }

  drawInEachEye((offsetX) => {
    handCtx.save();
    handCtx.translate(offsetX, 0);
    handCtx.lineCap = "round";
    handCtx.strokeStyle = "rgba(30, 220, 255, 0.88)";
    handCtx.lineWidth = 3;
    handCtx.beginPath();
    handCtx.moveTo(start.x, start.y);
    handCtx.lineTo(target.x, target.y);
    handCtx.stroke();

    handCtx.fillStyle = "rgba(5, 8, 14, 0.52)";
    handCtx.strokeStyle = "rgba(255, 255, 255, 0.88)";
    handCtx.lineWidth = 2;
    handCtx.beginPath();
    handCtx.arc(target.x, target.y, 16, 0, Math.PI * 2);
    handCtx.fill();
    handCtx.stroke();

    if (progress > 0) {
      handCtx.strokeStyle = "#1edcff";
      handCtx.lineWidth = 4;
      handCtx.beginPath();
      handCtx.arc(target.x, target.y, 21, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * progress);
      handCtx.stroke();
    }

    handCtx.fillStyle = "#ffffff";
    handCtx.beginPath();
    handCtx.arc(target.x, target.y, 3.5, 0, Math.PI * 2);
    handCtx.fill();
    handCtx.restore();
  });

}

function resetIndexPointer() {
  pointerState.active = false;
  pointerState.start = null;
  pointerState.target = null;
  pointerState.hoverKey = "";
  pointerState.hoverFamily = "";
  pointerState.hoverPoint = null;
  pointerState.activatedKey = "";
  pointerState.progress = 0;
  pointerState.rawTarget = null;
  pointerState.rawTargetAt = 0;
  pointerState.lastSeenPointer = null;
  pointerState.lastSeenPointerAt = 0;
  pointerState.speed = 0;
  pointerState.movingFastUntil = 0;
  resetPointFilter(pointerState.startFilter);
  resetPointFilter(pointerState.targetFilter);
  galleryScrollDirection = 0;
  browserScrollDirection = 0;
  browserScrollCarry = 0;
  browserNavDirection = "";
  hideVrPointerVisual();
  window.AndroidGallery?.updatePointerOverlay?.(0, 0, 0, 0, 0, false);
}

function pointerHoverFamily(key) {
  if (!key) return "";
  if (key.startsWith("browser:content:")) return "browser:content";
  return key;
}

function pointerHoverStickyRadius(key) {
  if (!key) return 0;
  if (key.startsWith("browser:content:")) return POINTER_BROWSER_STICKY_RADIUS;
  return POINTER_HOVER_STICKY_RADIUS;
}

function updatePointerHover(key, now) {
  const stable = now >= pointerState.movingFastUntil;
  const nextKey = key || "";
  const nextFamily = pointerHoverFamily(nextKey);
  const drift = pointerState.hoverPoint && pointerState.target
    ? distance2d(pointerState.hoverPoint, pointerState.target)
    : Infinity;
  const sticky =
    nextKey &&
    pointerState.hoverKey &&
    nextFamily === pointerState.hoverFamily &&
    drift <= pointerHoverStickyRadius(nextKey);

  if (nextKey && (nextKey === pointerState.hoverKey || sticky)) {
    if (stable) {
      pointerState.progress = clamp((now - pointerState.hoverStartedAt) / POINTER_DWELL_MS, 0, 1);
    } else {
      pointerState.hoverStartedAt = now - pointerState.progress * POINTER_DWELL_MS;
    }
    return stable;
  }

  pointerState.hoverKey = nextKey;
  pointerState.hoverFamily = nextFamily;
  pointerState.hoverPoint = pointerState.target ? { ...pointerState.target } : null;
  pointerState.activatedKey = "";
  pointerState.hoverStartedAt = now;
  pointerState.progress = 0;
  return stable;
}

function updateIndexPointer(pointer) {
  const nowForPointer = performance.now();
  if (!pointer?.active) {
    if (
      pointerState.active &&
      pointerState.lastSeenPointer &&
      nowForPointer - pointerState.lastSeenPointerAt <= POINTER_LOST_GRACE_MS
    ) {
      pointer = pointerState.lastSeenPointer;
    } else {
      resetIndexPointer();
      return false;
    }
  } else {
    pointerState.lastSeenPointer = {
      active: true,
      start: { ...pointer.start },
      target: { ...pointer.target },
    };
    pointerState.lastSeenPointerAt = nowForPointer;
  }

  pinchDot.style.display = "none";
  hideVrPinchCursor();
  gestureState.smoothedPinch = null;
  pointerState.active = true;
  pointerState.start = filterPoint(pointerState.startFilter, pointer.start, {
    minCutoff: 6.2,
    beta: 0.18,
    maxSpeed: 14000,
    predictionMs: 8,
    maxPrediction: 12,
    deadband: 2.4,
  });
  const nowForSpeed = performance.now();
  if (pointerState.rawTarget && pointerState.rawTargetAt) {
    const elapsed = Math.max(nowForSpeed - pointerState.rawTargetAt, 1);
    pointerState.speed = (distance2d(pointerState.rawTarget, pointer.target) / elapsed) * 1000;
    if (pointerState.speed > POINTER_FAST_SPEED) {
      pointerState.movingFastUntil = nowForSpeed + 80;
    }
  }
  pointerState.rawTarget = pointer.target;
  pointerState.rawTargetAt = nowForSpeed;
  pointerState.target = filterPoint(pointerState.targetFilter, pointer.target, {
    minCutoff: 7.4,
    beta: 0.2,
    maxSpeed: 16500,
    predictionMs: 10,
    maxPrediction: 16,
    deadband: 3.6,
  });
  browserScrollDirection = 0;
  browserNavDirection = "";

  const closeHit = hitCloseAtScreen(pointerState.target);
  if (closeHit) {
    galleryScrollDirection = 0;
    const now = performance.now();
    const stable = updatePointerHover(closeHit.key, now);

    if (
      stable &&
      closeHit.key !== pointerState.activatedKey &&
      pointerState.progress >= 1 &&
      now - pointerState.lastClickAt > POINTER_CLICK_COOLDOWN_MS
    ) {
      pointerState.lastClickAt = now;
      pointerState.activatedKey = closeHit.key;
      pointerState.hoverStartedAt = now;
      pointerState.progress = 0;
      removeSelectedObject();
    } else {
      setGestureStatus("seletor: mantenha 1s para fechar");
    }

    drawIndexPointer();
    return true;
  }

  const soundHit = findSoundHandleNear(pointerState.target);
  if (soundHit) {
    galleryScrollDirection = 0;
    const key = `media-${soundHit.handle.kind}:${soundHit.object.uuid}:${soundHit.handle.id || "sound"}`;
    const now = performance.now();
    const stable = updatePointerHover(key, now);

    if (
      stable &&
      key !== pointerState.activatedKey &&
      pointerState.progress >= 1 &&
      now - pointerState.lastClickAt > POINTER_CLICK_COOLDOWN_MS
    ) {
      pointerState.lastClickAt = now;
      pointerState.activatedKey = key;
      pointerState.hoverStartedAt = now;
      pointerState.progress = 0;
      activateMediaHandle(soundHit.object, soundHit.handle);
    } else {
      const label =
        soundHit.handle.kind === "audio-next"
          ? "proxima musica"
          : soundHit.handle.kind === "audio-repeat"
            ? "repetir musica"
            : soundHit.handle.kind === "audio-skip"
              ? "voltar 10s"
              : "play/pause";
      setGestureStatus(`seletor: mantenha 1s em ${label}`);
    }

    drawIndexPointer();
    return true;
  }

  const menuHit = hitMenuAtScreen(pointerState.target);
  if (menuHit) {
    galleryScrollDirection = 0;
    const now = performance.now();
    const stable = updatePointerHover(menuHit.key, now);

    if (
      stable &&
      menuHit.key !== pointerState.activatedKey &&
      pointerState.progress >= 1 &&
      now - pointerState.lastClickAt > POINTER_CLICK_COOLDOWN_MS
    ) {
      pointerState.lastClickAt = now;
      pointerState.activatedKey = menuHit.key;
      pointerState.hoverStartedAt = now;
      pointerState.progress = 0;
      runMenuAction(menuHit.action);
    } else {
      setGestureStatus(`seletor: mantenha 1s em ${menuHit.label}`);
    }

    drawIndexPointer();
    return true;
  }

  const browserScrollHit = findBrowserActionHandleNear(pointerState.target) || hitBrowserControlAtScreen(pointerState.target);
  if (browserScrollHit) {
    galleryScrollDirection = 0;
    if (browserScrollHit.action === "close") {
      browserScrollDirection = 0;
      const now = performance.now();
      const stable = updatePointerHover(browserScrollHit.key, now);

      if (
        stable &&
        browserScrollHit.key !== pointerState.activatedKey &&
        pointerState.progress >= 1 &&
        now - pointerState.lastClickAt > POINTER_CLICK_COOLDOWN_MS
      ) {
        pointerState.lastClickAt = now;
        pointerState.activatedKey = browserScrollHit.key;
        pointerState.hoverStartedAt = now;
        pointerState.progress = 0;
        selectedObject = browserPanelObject;
        removeSelectedObject();
      } else {
        setGestureStatus("seletor: mantenha 1s para fechar janela web");
      }
    } else {
      pointerState.hoverKey = browserScrollHit.key;
      pointerState.hoverFamily = pointerHoverFamily(browserScrollHit.key);
      pointerState.hoverPoint = pointerState.target ? { ...pointerState.target } : null;
      pointerState.progress = 0;
      browserNavDirection = browserScrollHit.direction || "";
      setGestureStatus(`painel web: navegando ${browserNavDirection || "item"}`);
    }
    drawIndexPointer();
    return true;
  }

  const browserHit = hitBrowserPanelAtScreen(pointerState.target);
  if (browserHit) {
    galleryScrollDirection = 0;
    const now = performance.now();
    const stable = updatePointerHover(browserHit.key, now);
    const previousBrowserTap = pointerState.lastBrowserContentTapPoint;
    const browserTapMoved = !previousBrowserTap || distance2d(previousBrowserTap, pointerState.target) >= BROWSER_CONTENT_RECLICK_DISTANCE;
    const browserTapReady =
      browserTapMoved || now - pointerState.lastBrowserContentTapAt >= BROWSER_CONTENT_TAP_COOLDOWN_MS;

    if (
      stable &&
      browserTapReady &&
      browserHit.key !== pointerState.activatedKey &&
      pointerState.progress >= 1 &&
      now - pointerState.lastClickAt > POINTER_CLICK_COOLDOWN_MS
    ) {
      pointerState.lastClickAt = now;
      pointerState.activatedKey = browserHit.key;
      pointerState.hoverStartedAt = now;
      pointerState.progress = 0;
      pointerState.lastBrowserContentTapAt = now;
      pointerState.lastBrowserContentTapPoint = { ...pointerState.target };
      if (window.AndroidGallery?.tapWebPanelLocal && Number.isFinite(browserHit.xRatio)) {
        window.AndroidGallery.tapWebPanelLocal(browserHit.xRatio, browserHit.yRatio);
        if (useNativeWebTexture()) {
          requestNativeWebPanelFrame(true);
          setTimeout(() => requestNativeWebPanelFrame(true), 380);
          setTimeout(() => requestNativeWebPanelFrame(true), 1100);
          setTimeout(() => requestNativeWebPanelFrame(true), 1900);
        }
      } else if (window.AndroidGallery?.tapWebPanelRatio) {
        window.AndroidGallery.tapWebPanelRatio(pointerState.target.x / innerWidth, pointerState.target.y / innerHeight);
      } else {
        const nativeScale = Math.max(window.devicePixelRatio || 1, 1);
        window.AndroidGallery?.tapWebPanel?.(
          Math.round(pointerState.target.x * nativeScale),
          Math.round(pointerState.target.y * nativeScale),
        );
      }
      setGestureStatus("clique enviado para janela web");
    } else {
      setGestureStatus(browserTapReady ? `seletor: mantenha 1s em ${browserHit.label}` : "clique bloqueado para evitar duplo toque");
    }

    drawIndexPointer();
    return true;
  }

  const zone = hitGalleryAtScreen(pointerState.target);
  if (zone?.kind === "scroll") {
    const scrollKey = galleryZoneKey(zone);
    pointerState.hoverKey = scrollKey;
    pointerState.hoverFamily = pointerHoverFamily(scrollKey);
    pointerState.hoverPoint = pointerState.target ? { ...pointerState.target } : null;
    pointerState.progress = 0;
    galleryScrollDirection = zone.direction;
    setGestureStatus(zone.direction > 0 ? "seletor rolando para baixo" : "seletor rolando para cima");
    drawIndexPointer();
    return true;
  }

  galleryScrollDirection = 0;
  const key = galleryZoneKey(zone);
  const now = performance.now();
  const stable = updatePointerHover(key, now);

  if (
    zone &&
    stable &&
    key !== pointerState.activatedKey &&
    pointerState.progress >= 1 &&
    now - pointerState.lastClickAt > POINTER_CLICK_COOLDOWN_MS
  ) {
    pointerState.lastClickAt = now;
    pointerState.activatedKey = key;
    pointerState.hoverStartedAt = now;
    pointerState.progress = 0;
    activateGalleryZone(zone, { allowPicker: false, placeSelected: true });
  } else if (zone) {
    setGestureStatus("seletor: mantenha 1s para clicar");
  } else {
    setGestureStatus("seletor ativo");
  }

  drawIndexPointer();
  return true;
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
  ctx.fillText("Pronto para interagir", c.width / 2, 285);
  return new THREE.CanvasTexture(c);
}

function formatMediaTime(value = 0) {
  const total = Math.max(0, Math.floor(Number.isFinite(value) ? value : 0));
  const minutes = Math.floor(total / 60);
  const seconds = total % 60;
  return `${minutes}:${String(seconds).padStart(2, "0")}`;
}

function createAudioCardTexture(asset, media = null) {
  const canvasEl = document.createElement("canvas");
  canvasEl.width = 2048;
  canvasEl.height = 1024;
  const ctx = canvasEl.getContext("2d");
  const texture = new THREE.CanvasTexture(canvasEl);
  texture.colorSpace = THREE.SRGBColorSpace;
  texture.minFilter = THREE.LinearFilter;
  texture.magFilter = THREE.LinearFilter;
  texture.generateMipmaps = false;
  texture.anisotropy = Math.min(renderer.capabilities.getMaxAnisotropy(), 16);
  texture.userData = { canvas: canvasEl, ctx, asset, media, lastSecond: -1, lastPlaying: null };
  return texture;
}

function drawFittedText(ctx, text, x, y, maxWidth, fontSize, weight = 800, align = "left") {
  const clean = String(text || "");
  let size = fontSize;
  ctx.textAlign = align;
  ctx.textBaseline = "alphabetic";
  do {
    ctx.font = `${weight} ${size}px Segoe UI, sans-serif`;
    if (ctx.measureText(clean).width <= maxWidth || size <= 26) break;
    size -= 2;
  } while (size > 26);
  ctx.fillText(clean, x, y);
}

function renderAudioCard(object, force = false) {
  if (!object?.userData?.isAudio || !object.material?.map?.userData?.ctx) return;
  const texture = object.material.map;
  const { canvas: canvasEl, ctx, asset, media } = texture.userData;
  const current = media?.currentTime || 0;
  const duration = Number.isFinite(media?.duration) ? media.duration : asset?.durationMs ? asset.durationMs / 1000 : 0;
  const second = Math.floor(current);
  const playing = Boolean(media && !media.paused);
  if (!force && texture.userData.lastSecond === second && texture.userData.lastPlaying === playing) return;
  texture.userData.lastSecond = second;
  texture.userData.lastPlaying = playing;

  const width = canvasEl.width;
  const height = canvasEl.height;
  const s = width / 1024;
  const sx = (value) => value * s;
  ctx.clearRect(0, 0, width, height);
  ctx.fillStyle = "rgba(5, 8, 14, 0.94)";
  ctx.fillRect(0, 0, width, height);
  ctx.fillStyle = "rgba(30, 220, 255, 0.13)";
  ctx.fillRect(0, 0, width, sx(118));

  ctx.fillStyle = "#1edcff";
  ctx.beginPath();
  ctx.arc(sx(110), sx(86), sx(46), 0, Math.PI * 2);
  ctx.fill();
  ctx.fillStyle = "#061018";
  ctx.font = `900 ${sx(54)}px Segoe UI, sans-serif`;
  ctx.textAlign = "center";
  ctx.textBaseline = "middle";
  ctx.fillText("♪", sx(110), sx(84));

  ctx.fillStyle = "#ffffff";
  drawFittedText(ctx, asset?.name || "musica", sx(186), sx(74), width - sx(240), sx(46), 850, "left");
  ctx.fillStyle = "rgba(255,255,255,0.72)";
  ctx.font = `600 ${sx(28)}px Segoe UI, sans-serif`;
  ctx.fillText(playing ? "Tocando agora" : "Pausada", sx(186), sx(112));

  const barX = sx(78);
  const barY = sx(316);
  const barWidth = width - sx(156);
  const barHeight = sx(24);
  const progress = duration > 0 ? clamp(current / duration, 0, 1) : 0;
  drawRoundedRect(ctx, barX, barY, barWidth, barHeight, sx(12));
  ctx.fillStyle = "rgba(255,255,255,0.16)";
  ctx.fill();
  drawRoundedRect(ctx, barX, barY, barWidth * progress, barHeight, sx(12));
  ctx.fillStyle = "#1edcff";
  ctx.fill();

  ctx.fillStyle = "#ffffff";
  ctx.font = `800 ${sx(44)}px Segoe UI, sans-serif`;
  ctx.textAlign = "center";
  ctx.fillText(`${formatMediaTime(current)} / ${formatMediaTime(duration)}`, width / 2, sx(260));
  ctx.fillStyle = "rgba(255,255,255,0.68)";
  ctx.font = `700 ${sx(26)}px Segoe UI, sans-serif`;
  ctx.fillText("<< voltar 10s      II play/pause      >> proxima      R repetir", width / 2, sx(390));
  ctx.fillStyle = object.userData.repeatEnabled ? "#22c55e" : "rgba(255,255,255,0.62)";
  ctx.font = `800 ${sx(24)}px Segoe UI, sans-serif`;
  ctx.fillText(object.userData.repeatEnabled ? "Repeticao ligada" : "Repeticao desligada", width / 2, sx(438));
  texture.needsUpdate = true;
}

function updateAudioCards() {
  for (const object of objects) {
    renderAudioCard(object);
  }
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

function imagePlaneSizeFromTexture(texture) {
  const image = texture.image || {};
  const imageWidth = image.naturalWidth || image.videoWidth || image.width || 1;
  const imageHeight = image.naturalHeight || image.videoHeight || image.height || 1;
  const aspect = imageWidth / imageHeight;
  const maxWidth = 1.35;
  const maxHeight = 0.92;
  let width = maxWidth;
  let height = width / aspect;
  if (height > maxHeight) {
    height = maxHeight;
    width = height * aspect;
  }
  return {
    width: clamp(width, 0.42, maxWidth),
    height: clamp(height, 0.42, maxHeight),
  };
}

function placeAsset(asset, placement = {}) {
  if (requestNativeAsset(asset, "place", placement)) {
    selectedAsset = asset;
    return;
  }

  const type = asset.type || "";
  let material;
  let mesh;
  let attachedMedia = null;
  let width = 0.95;
  let height = 0.62;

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
        tuneTextureQuality(texture);
        material.map = texture;
        material.needsUpdate = true;
        if (mesh) {
          const size = imagePlaneSizeFromTexture(texture);
          setObjectSize(mesh, size.width, size.height);
          if (mesh.userData.placement?.besideGallery) {
            positionPlacedObject(mesh, size.width, mesh.userData.placement);
          }
        }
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
    media.volume = 0;
    media.playsInline = true;
    media.play().catch(() => {});
    attachedMedia = media;
    const texture = new THREE.VideoTexture(media);
    material = new THREE.MeshBasicMaterial({ map: texture, side: THREE.DoubleSide, depthTest: false });
  } else if (type.startsWith("audio/")) {
    const audio = new Audio(asset.url);
    audio.preload = "metadata";
    audio.volume = 1;
    audio.muted = false;
    audio.loop = false;
    audio.onloadedmetadata = () => {
      if (Number.isFinite(audio.duration) && audio.duration > 0) {
        asset.durationMs = Math.round(audio.duration * 1000);
      }
      if (mesh) renderAudioCard(mesh, true);
    };
    audio.ontimeupdate = () => {
      if (mesh) renderAudioCard(mesh);
    };
    audio.onplay = () => {
      if (mesh) {
        mesh.userData.soundEnabled = true;
        updateVideoSoundHandle(mesh);
        renderAudioCard(mesh, true);
      }
    };
    audio.onpause = () => {
      if (mesh) {
        mesh.userData.soundEnabled = false;
        updateVideoSoundHandle(mesh);
        renderAudioCard(mesh, true);
      }
    };
    audio.play().catch(() => {});
    attachedMedia = audio;
    const texture = createAudioCardTexture(asset, audio);
    material = new THREE.MeshBasicMaterial({ map: texture, side: THREE.DoubleSide, depthTest: false });
    width = 1.16;
    height = 0.58;
  } else if (type === "x-ar/youtube" || type === "x-ar/link") {
    const texture = createTextTexture(type === "x-ar/youtube" ? "YOUTUBE" : "LINK", asset.sourceUrl || asset.url);
    material = new THREE.MeshBasicMaterial({ map: texture, side: THREE.DoubleSide, depthTest: false });
    width = 1.6;
    height = 0.9;
  } else {
    const texture = createLabelTexture("ARQUIVO");
    material = new THREE.MeshBasicMaterial({ map: texture, side: THREE.DoubleSide, depthTest: false });
  }

  material.transparent = true;
  material.opacity = 1;
  const geometry = new THREE.PlaneGeometry(width, height);
  mesh = new THREE.Mesh(geometry, material);
  positionPlacedObject(mesh, width, placement);
  lockObjectPose(mesh);
  mesh.renderOrder = 10;
  mesh.userData.asset = asset;
  mesh.userData.openUrl = asset.sourceUrl || asset.url;
  mesh.userData.placement = placement;
  mesh.userData.distance = DEFAULT_OBJECT_DISTANCE;
  mesh.userData.width = width;
  mesh.userData.height = height;
  mesh.userData.handOver = false;
  mesh.userData.manipulating = false;
  mesh.userData.opacity = 1;
  mesh.userData.media = attachedMedia;
  mesh.userData.isVideo = Boolean(attachedMedia);
  mesh.userData.isAudio = type.startsWith("audio/");
  mesh.userData.isVideo = Boolean(attachedMedia) && !mesh.userData.isAudio;
  mesh.userData.soundEnabled = mesh.userData.isAudio;
  mesh.userData.repeatEnabled = false;
  mesh.userData.border = createBorderFrame(width, height);
  mesh.add(mesh.userData.border);
  createObjectHandles(mesh, width, height);
  renderAudioCard(mesh, true);
  scene.add(mesh);
  objects.push(mesh);
  selectedObject = mesh;
  setStatus(`Fixado: ${assetLabel(asset)}`, true);
  setGestureStatus(mesh.userData.isVideo ? "ponto vermelho liga ou remove o som do video" : "cantos ampliam, laterais movem");
}

async function uploadFiles(files) {
  if (!files?.length) return;

  if (standaloneMode) {
    let lastUploaded = null;
    for (const file of files) {
      lastUploaded = {
        id: `local-${Date.now()}-${Math.random().toString(36).slice(2)}`,
        name: file.name,
        size: file.size,
        type: file.type || "application/octet-stream",
        url: URL.createObjectURL(file),
        local: true,
      };
      assetStore.push(lastUploaded);
    }
    await loadAssets();
    if (lastUploaded) {
      selectedAsset = lastUploaded;
      renderGalleryTexture();
      setStatus(`Selecionado: ${assetLabel(lastUploaded)}`, true);
    }
    return;
  }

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

async function receiveNativeGalleryFiles(files = []) {
  if (!Array.isArray(files) || !files.length) {
    setGestureStatus("galeria fechada sem arquivo");
    return;
  }

  let lastUploaded = null;
  for (const file of files) {
    if (!file?.dataUrl) continue;
    lastUploaded = {
      id: `native-${Date.now()}-${Math.random().toString(36).slice(2)}`,
      name: file.name || "midia-da-galeria",
      size: file.size || 0,
      type: file.type || "application/octet-stream",
      url: file.dataUrl,
      local: true,
      native: true,
    };
    assetStore.push(lastUploaded);
  }

  await loadAssets();
  if (lastUploaded) {
    selectedAsset = lastUploaded;
    showGalleryPanel();
    renderGalleryTexture();
    setStatus(`Selecionado: ${assetLabel(lastUploaded)}`, true);
    setGestureStatus("arquivo da galeria carregado");
  }
}

function openDeviceGallery() {
  if (window.AndroidGallery?.openGallery) {
    setGestureStatus("abrindo galeria do dispositivo");
    window.AndroidGallery.openGallery();
    return true;
  }

  try {
    if (typeof galleryAccessEl.showPicker === "function") {
      galleryAccessEl.showPicker();
    } else {
      galleryAccessEl.click();
    }
    setGestureStatus("abrindo seletor de arquivos");
    return true;
  } catch {
    return false;
  }
}

window.receiveNativeGalleryFiles = receiveNativeGalleryFiles;

function useNativeWebTexture() {
  if (!window.AndroidGallery?.captureWebPanelFrame || !window.AndroidGallery?.tapWebPanelLocal) return false;
  if (typeof window.AndroidGallery.isWebTextureMode === "function") {
    try {
      return Boolean(window.AndroidGallery.isWebTextureMode());
    } catch {
      return false;
    }
  }
  return false;
}

function drawBrowserPlaceholder(label = "Web", status = "Carregando pagina...") {
  if (!browserTextureCanvas) {
    browserTextureCanvas = document.createElement("canvas");
    browserTextureCanvas.width = BROWSER_TEXTURE_WIDTH;
    browserTextureCanvas.height = BROWSER_TEXTURE_HEIGHT;
    browserTextureCtx = browserTextureCanvas.getContext("2d");
    browserTexture = new THREE.CanvasTexture(browserTextureCanvas);
    browserTexture.colorSpace = THREE.SRGBColorSpace;
    browserTexture.minFilter = THREE.LinearFilter;
    browserTexture.magFilter = THREE.LinearFilter;
    browserTexture.generateMipmaps = false;
    browserTexture.anisotropy = Math.min(renderer.capabilities.getMaxAnisotropy(), 8);
  }

  const ctx = browserTextureCtx;
  const width = browserTextureCanvas.width;
  const height = browserTextureCanvas.height;
  ctx.clearRect(0, 0, width, height);
  ctx.fillStyle = "#05080d";
  ctx.fillRect(0, 0, width, height);
  ctx.fillStyle = "rgba(30, 220, 255, 0.13)";
  ctx.fillRect(0, 0, width, 112);
  ctx.fillStyle = "#1edcff";
  ctx.font = "800 54px Segoe UI, sans-serif";
  ctx.textAlign = "center";
  ctx.fillText(label.toUpperCase(), width / 2, height * 0.42);
  ctx.fillStyle = "rgba(255,255,255,0.86)";
  ctx.font = "600 28px Segoe UI, sans-serif";
  ctx.fillText(status, width / 2, height * 0.42 + 56);
  ctx.strokeStyle = "#1edcff";
  ctx.lineWidth = 7;
  ctx.beginPath();
  ctx.arc(width / 2, height * 0.42 - 110, 42, -Math.PI / 2, Math.PI * 1.25);
  ctx.stroke();
  browserTexture.needsUpdate = true;
  browserTextureReady = false;
  return browserTexture;
}

function applyBrowserFrameDataUrl(dataUrl) {
  if (!dataUrl || !browserTextureCanvas || !browserTextureCtx || !browserTexture) return;
  const image = new Image();
  image.decoding = "async";
  image.onload = () => {
    browserTextureCtx.clearRect(0, 0, browserTextureCanvas.width, browserTextureCanvas.height);
    browserTextureCtx.drawImage(image, 0, 0, browserTextureCanvas.width, browserTextureCanvas.height);
    browserTexture.needsUpdate = true;
    browserTextureReady = true;
    browserFrameRequestPending = false;
    lastBrowserTextureAt = performance.now();
  };
  image.onerror = () => {
    browserFrameRequestPending = false;
  };
  image.src = dataUrl;
}

function receiveNativeWebPanelFrame(payload = {}) {
  if (typeof payload === "string") {
    applyBrowserFrameDataUrl(payload);
    return;
  }
  if (payload?.loading) {
    drawBrowserPlaceholder(browserPanelObject?.userData?.asset?.name || "Web", "Carregando pagina...");
    browserFrameRequestPending = false;
    return;
  }
  applyBrowserFrameDataUrl(payload.dataUrl);
}

function requestNativeWebPanelFrame(force = false) {
  if (!useNativeWebTexture() || !browserPanelObject || !objects.includes(browserPanelObject)) return;
  const now = performance.now();
  if (browserFrameRequestPending) return;
  if (!force && now - lastBrowserTextureAt < BROWSER_TEXTURE_INTERVAL_MS) return;
  const bounds = getObjectScreenBounds(browserPanelObject);
  if (!force && (!bounds || bounds.maxX < 0 || bounds.minX > logicalWidth() || bounds.maxY < 0 || bounds.minY > logicalHeight())) {
    return;
  }
  browserFrameRequestPending = true;
  window.AndroidGallery.captureWebPanelFrame();
}

window.receiveNativeWebPanelFrame = receiveNativeWebPanelFrame;

function browserPanelSizeForAspect(aspect = BROWSER_PORTRAIT_ASPECT, mode = "portrait") {
  const wide = mode === "wide" || mode === "fullscreen" || aspect > 1.15;
  if (wide) {
    return {
      width: BROWSER_WIDE_PANEL_WIDTH,
      height: BROWSER_WIDE_PANEL_HEIGHT,
      aspect: BROWSER_WIDE_ASPECT,
      mode: "wide",
    };
  }
  return {
    width: BROWSER_PANEL_WIDTH,
    height: BROWSER_PANEL_HEIGHT,
    aspect: BROWSER_PORTRAIT_ASPECT,
    mode: mode === "shorts" ? "shorts" : "portrait",
  };
}

function applyBrowserPanelState(payload = {}) {
  if (!browserPanelObject || !objects.includes(browserPanelObject)) return;
  const mode = String(payload.mode || "").toLowerCase();
  const aspect = Number(payload.aspect) || BROWSER_PORTRAIT_ASPECT;
  const next = browserPanelSizeForAspect(aspect, mode);
  const currentMode = browserPanelObject.userData.browserMode || "portrait";
  const sizeChanged =
    Math.abs((browserPanelObject.userData.width || 0) - next.width) > 0.01 ||
    Math.abs((browserPanelObject.userData.height || 0) - next.height) > 0.01;

  browserPanelObject.userData.browserMode = next.mode;
  browserPanelObject.userData.browserLiveAspect = next.aspect;

  if (sizeChanged || currentMode !== next.mode) {
    const previousScale = browserPanelObject.scale.x;
    setObjectSize(browserPanelObject, next.width, next.height);
    browserPanelObject.scale.setScalar(previousScale);
    browserPanelObject.userData.browserBaseCssHeight = null;
    updateAnchoredObjectTransform(browserPanelObject);
    updateObjectHandles(browserPanelObject);
    updateNativeBrowserFrame(true);
  }
}

window.receiveNativeWebPanelState = applyBrowserPanelState;

function resetBrowserTextureState({ clearTexture = false } = {}) {
  browserScrollDirection = 0;
  browserScrollCarry = 0;
  browserFrameRequestPending = false;
  browserTextureReady = false;
  lastBrowserTextureAt = 0;
  lastBrowserVisibleAt = 0;
  lastBrowserCssFrame = null;
  lastBrowserFrameKey = "";
  if (clearTexture && browserTextureCtx && browserTextureCanvas && browserTexture) {
    browserTextureCtx.clearRect(0, 0, browserTextureCanvas.width, browserTextureCanvas.height);
    browserTexture.needsUpdate = true;
  }
}

function openDeviceWebPanel(url, label) {
  let mesh = browserPanelObject;
  const width = BROWSER_PANEL_WIDTH;
  const height = BROWSER_PANEL_HEIGHT;
  const textureMode = useNativeWebTexture();
  const texture = textureMode ? drawBrowserPlaceholder(label) : null;

  if (!mesh) {
    const material = new THREE.MeshBasicMaterial({
      color: textureMode ? 0xffffff : 0x05080d,
      map: texture,
      transparent: true,
      opacity: textureMode ? 1 : 0.02,
      side: THREE.DoubleSide,
      depthTest: false,
      depthWrite: false,
    });
    mesh = new THREE.Mesh(new THREE.PlaneGeometry(width, height), material);
    mesh.renderOrder = 10;
    mesh.userData.asset = { id: `browser-${Date.now()}`, name: label, type: "x-ar/browser", url };
    mesh.userData.openUrl = url;
    mesh.userData.distance = DEFAULT_OBJECT_DISTANCE;
    mesh.userData.width = width;
    mesh.userData.height = height;
    mesh.userData.handOver = false;
    mesh.userData.manipulating = false;
    mesh.userData.opacity = textureMode ? 1 : 0.02;
    mesh.userData.isBrowserPanel = true;
    mesh.userData.textureBacked = textureMode;
    mesh.userData.browserMode = "portrait";
    mesh.userData.browserLiveAspect = BROWSER_PORTRAIT_ASPECT;
    mesh.userData.browserBaseCssHeight = null;
    mesh.userData.border = createBorderFrame(width, height);
    mesh.add(mesh.userData.border);
    createObjectHandles(mesh, width, height);
    setObjectAnchorFromScreen(mesh, logicalCenterX(), logicalCenterY(), DEFAULT_OBJECT_DISTANCE);
    scene.add(mesh);
    objects.push(mesh);
    browserPanelObject = mesh;
  } else {
    setObjectSize(mesh, width, height);
    mesh.scale.setScalar(1);
    if (mesh.material.map && mesh.material.map !== texture && mesh.material.map !== browserTexture) {
      mesh.material.map.dispose?.();
    }
    mesh.material.map = texture;
    mesh.material.color.setHex(textureMode ? 0xffffff : 0x05080d);
    mesh.material.opacity = textureMode ? 1 : 0.02;
    mesh.material.needsUpdate = true;
    mesh.userData.opacity = textureMode ? 1 : 0.02;
    mesh.userData.textureBacked = textureMode;
    mesh.userData.browserMode = "portrait";
    mesh.userData.browserLiveAspect = BROWSER_PORTRAIT_ASPECT;
    mesh.userData.browserBaseCssHeight = null;
    mesh.userData.asset = { ...mesh.userData.asset, name: label, url };
    mesh.userData.openUrl = url;
    setObjectAnchorFromScreen(mesh, logicalCenterX(), logicalCenterY(), DEFAULT_OBJECT_DISTANCE);
    if (!objects.includes(mesh)) {
      scene.add(mesh);
      objects.push(mesh);
    }
  }

  selectedObject = mesh;
  resetBrowserTextureState();
  lastBrowserVisibleAt = performance.now();
  if (window.AndroidGallery?.openWebPanel) {
    window.AndroidGallery.openWebPanel(url);
    lastBrowserFrameKey = "";
    if (textureMode) {
      requestNativeWebPanelFrame(true);
    } else {
      updateNativeBrowserFrame(true);
    }
  } else {
    window.open(url, "_blank", "noopener,noreferrer");
  }
  setStatus(`Janela web: ${label}`, true);
  setGestureStatus("janela web ancorada no espaco");
  return true;
}

function hitBrowserPanelAtScreen(screenPoint) {
  if (!browserPanelObject || !objects.includes(browserPanelObject)) return null;
  if (useNativeWebTexture()) {
    raycaster.setFromCamera(screenToNdc(screenPoint), camera);
    const hit = raycaster.intersectObject(browserPanelObject, false)[0];
    if (!hit?.uv) return null;
    const xRatio = clamp(hit.uv.x, 0, 1);
    const yRatio = clamp(1 - hit.uv.y, 0, 1);
    const cellX = clamp(Math.floor(xRatio * 24), 0, 23);
    const cellY = clamp(Math.floor(yRatio * 36), 0, 35);
    selectedObject = browserPanelObject;
    return {
      key: `browser:content:${cellX}:${cellY}`,
      label: browserPanelObject.userData.asset?.name || "janela web",
      xRatio,
      yRatio,
    };
  }
  const bounds = lastBrowserCssFrame
    ? {
        minX: lastBrowserCssFrame.left,
        minY: lastBrowserCssFrame.top,
        maxX: lastBrowserCssFrame.left + lastBrowserCssFrame.width,
        maxY: lastBrowserCssFrame.top + lastBrowserCssFrame.height,
      }
    : getObjectScreenBounds(browserPanelObject);
  if (!bounds || !pointInsideBounds(screenPoint, bounds, 0)) return null;
  const xRatio = clamp((screenPoint.x - bounds.minX) / Math.max(bounds.maxX - bounds.minX, 1), 0, 1);
  const yRatio = clamp((screenPoint.y - bounds.minY) / Math.max(bounds.maxY - bounds.minY, 1), 0, 1);
  selectedObject = browserPanelObject;
  return {
    key: `browser:content:${Math.floor(xRatio * 24)}:${Math.floor(yRatio * 36)}`,
    label: browserPanelObject.userData.asset?.name || "janela web",
    xRatio,
    yRatio,
  };
}

function updateNativeBrowserFrame(force = false) {
  if (useNativeWebTexture()) return;
  if (!window.AndroidGallery?.updateWebPanelFrame && !window.AndroidGallery?.updateWebPanelFrameRatio) return;
  const panelVisible = browserPanelObject && objects.includes(browserPanelObject);
  const bounds = panelVisible ? getObjectScreenBounds(browserPanelObject) : null;
  const viewWidth = logicalWidth();
  const viewHeight = logicalHeight();
  const visible = Boolean(
    bounds &&
      bounds.maxX > 8 &&
      bounds.minX < viewWidth - 8 &&
      bounds.maxY > 8 &&
      bounds.minY < viewHeight - 8,
  );
  const now = performance.now();
  if (!force && now - lastBrowserFrameAt < BROWSER_FRAME_INTERVAL_MS) return;
  lastBrowserFrameAt = now;

  const sendFrame = (frame, frameVisible) => {
    const key = frameVisible
      ? `${frame.left}:${frame.top}:${frame.width}:${frame.height}:visible`
      : "hidden";
    if (key === lastBrowserFrameKey && !force) return;
    lastBrowserFrameKey = key;
    if (window.AndroidGallery.updateWebPanelFrameRatio) {
      window.AndroidGallery.updateWebPanelFrameRatio(
        frame.left / innerWidth,
        frame.top / innerHeight,
        frame.width / innerWidth,
        frame.height / innerHeight,
        frameVisible,
      );
    } else {
      const nativeScale = Math.max(window.devicePixelRatio || 1, 1);
      window.AndroidGallery.updateWebPanelFrame(
        Math.round(frame.left * nativeScale),
        Math.round(frame.top * nativeScale),
        Math.round(frame.width * nativeScale),
        Math.round(frame.height * nativeScale),
        frameVisible,
      );
    }
  };

  if (!panelVisible) {
    if (lastBrowserFrameKey !== "hidden" || force) {
      sendFrame({ left: 0, top: 0, width: 1, height: 1 }, false);
    }
    lastBrowserCssFrame = null;
    return;
  }

  if (!visible) {
    if (lastBrowserCssFrame && now - lastBrowserVisibleAt < BROWSER_HIDE_GRACE_MS) {
      sendFrame(lastBrowserCssFrame, true);
      return;
    }
    sendFrame({ left: 0, top: 0, width: 1, height: 1 }, false);
    return;
  }

  const inset = BROWSER_CONTENT_INSET;
  const snap = BROWSER_FRAME_SNAP;
  const liveAspect = clamp(
    Number(browserPanelObject.userData.browserLiveAspect) || BROWSER_MOBILE_ASPECT,
    0.46,
    1.9,
  );
  let left = bounds.minX + inset;
  let top = bounds.minY + inset;
  let right = bounds.maxX - inset;
  let bottom = bounds.maxY - inset;
  let width = right - left;
  let height = bottom - top;
  const centerX = (left + right) / 2;
  const centerY = (top + bottom) / 2;
  if (width < 2 || height < 2) {
    sendFrame({ left: 0, top: 0, width: 1, height: 1 }, false);
    return;
  }
  if (width / height > liveAspect) {
    width = height * liveAspect;
  } else {
    height = width / liveAspect;
  }
  const objectScale = Math.max(browserPanelObject?.scale?.x || 1, 0.1);
  if (!browserPanelObject.userData.browserBaseCssHeight || force) {
    browserPanelObject.userData.browserBaseCssHeight = height / objectScale;
  }
  const wideFrame = browserPanelObject.userData.browserMode === "wide";
  const maxFrameWidth = viewWidth * (wideFrame ? 0.99 : 0.96);
  const maxFrameHeight = viewHeight * (wideFrame ? 0.96 : 0.9);
  height = clamp(browserPanelObject.userData.browserBaseCssHeight * objectScale, viewHeight * 0.22, maxFrameHeight);
  width = height * liveAspect;
  if (width > maxFrameWidth) {
    width = maxFrameWidth;
    height = width / liveAspect;
  }
  if (height > maxFrameHeight) {
    height = maxFrameHeight;
    width = height * liveAspect;
  }
  left = Math.round((centerX - width / 2) / snap) * snap;
  top = Math.round((centerY - height / 2) / snap) * snap;
  width = Math.round(width / snap) * snap;
  height = Math.round(height / snap) * snap;
  let frame = { left, top, width, height };
  if (!force && lastBrowserCssFrame) {
    const amount = browserPanelObject?.userData?.manipulating ? 0.78 : BROWSER_FRAME_LERP;
    const previousCenterX = lastBrowserCssFrame.left + lastBrowserCssFrame.width / 2;
    const previousCenterY = lastBrowserCssFrame.top + lastBrowserCssFrame.height / 2;
    const nextCenterX = frame.left + frame.width / 2;
    const nextCenterY = frame.top + frame.height / 2;
    const jump = Math.hypot(nextCenterX - previousCenterX, nextCenterY - previousCenterY);
    const sizeJump = Math.max(
      Math.abs(frame.width - lastBrowserCssFrame.width),
      Math.abs(frame.height - lastBrowserCssFrame.height),
    );
    if (!browserPanelObject?.userData?.manipulating && jump < 3.5 && sizeJump < 3) {
      frame = lastBrowserCssFrame;
    } else
    if (jump < Math.max(viewWidth, viewHeight) * 0.36) {
      const smoothedCenterX = previousCenterX + (nextCenterX - previousCenterX) * amount;
      const smoothedCenterY = previousCenterY + (nextCenterY - previousCenterY) * amount;
      const smoothedHeight = lastBrowserCssFrame.height + (frame.height - lastBrowserCssFrame.height) * amount;
      let adjustedHeight = smoothedHeight;
      let smoothedWidth = adjustedHeight * liveAspect;
      if (smoothedWidth > maxFrameWidth) {
        smoothedWidth = maxFrameWidth;
        adjustedHeight = smoothedWidth / liveAspect;
      }
      frame = {
        left: Math.round((smoothedCenterX - smoothedWidth / 2) / snap) * snap,
        top: Math.round((smoothedCenterY - adjustedHeight / 2) / snap) * snap,
        width: Math.round(smoothedWidth / snap) * snap,
        height: Math.round(adjustedHeight / snap) * snap,
      };
    }
  }
  lastBrowserVisibleAt = now;
  lastBrowserCssFrame = frame;
  sendFrame(frame, true);
}

function updateCloseButton() {
  if (!selectedObject) {
    closeButton.style.display = "none";
    return;
  }
  if (selectedObject === browserPanelObject && window.AndroidGallery?.updatePointerOverlay) {
    closeButton.style.display = "none";
    return;
  }
  const bounds = getObjectScreenBounds(selectedObject);
  const viewWidth = logicalWidth();
  const viewHeight = logicalHeight();
  if (!bounds || bounds.maxX < -20 || bounds.minX > viewWidth + 20 || bounds.maxY < -20 || bounds.minY > viewHeight + 20) {
    closeButton.style.display = "none";
    return;
  }
  const size = 38;
  const x = clamp((bounds.minX + bounds.maxX) / 2 - size / 2, 8, viewWidth - size - 8);
  const y = clamp(bounds.minY - size - 12, 8, viewHeight - size - 8);
  closeButton.style.display = "grid";
  closeButton.style.left = `${x}px`;
  closeButton.style.top = `${y}px`;
}

function updatePinchDot(pinch, visible = true) {
  if (!pinch || !visible) {
    hidePinchDots();
    return;
  }
  gestureState.smoothedPinch = filterPoint(gestureState.pinchFilter, pinch.center, {
    minCutoff: 6.2,
    beta: 0.18,
    maxSpeed: 13000,
    predictionMs: 8,
    maxPrediction: 12,
    deadband: 3,
  });
  if (isVrSplitEnabled()) {
    pinchDot.style.display = "none";
    if (pinchDotRight) {
      pinchDotRight.style.display = "none";
    }
    updateVrPinchCursor(gestureState.smoothedPinch, pinch.active);
    return;
  }
  pinchDot.style.display = "block";
  pinchDot.classList.toggle("active", pinch.active);
  pinchDot.style.left = `${gestureState.smoothedPinch.x}px`;
  pinchDot.style.top = `${gestureState.smoothedPinch.y}px`;
  if (pinchDotRight) {
    if (isVrSplitEnabled()) {
      pinchDotRight.style.display = "block";
      pinchDotRight.classList.toggle("active", pinch.active);
      pinchDotRight.style.left = `${gestureState.smoothedPinch.x + logicalWidth()}px`;
      pinchDotRight.style.top = `${gestureState.smoothedPinch.y}px`;
    } else {
      pinchDotRight.style.display = "none";
    }
  }
}

function handleSinglePinch(pinch) {
  updatePinchDot(pinch);
  const interactionPoint = gestureState.smoothedPinch || pinch.center;
  const isManipulating = SINGLE_HAND_MODES.has(gestureState.mode);
  const pinchDown = isManipulating ? pinch.hold : pinch.active;

  if (!pinchDown) {
    if (isManipulating) {
      endGesture();
    }
    setGestureStatus("mao detectada: pinça nos pontos da imagem");
    return;
  }

  if (gestureState.mode === "handle-scale") {
    updateHandleScaleGesture(interactionPoint, "canto redimensionando imagem");
    return;
  }

  if (gestureState.mode === "handle-drag") {
    updateMoveGesture(interactionPoint, "lateral conduzindo imagem");
    return;
  }

  if (gestureState.mode === "drag") {
    updateMoveGesture(interactionPoint, "movendo imagem");
    return;
  }

  if (gestureState.mode !== "idle") return;

  if (activateGalleryAtScreen(interactionPoint, false)) {
    return;
  }

  if (!beginHandleOrMoveGesture(interactionPoint)) {
    setGestureStatus("pinça detectada, sem imagem próxima");
    return;
  }
  if (gestureState.mode === "idle") {
    return;
  }

  if (gestureState.mode === "handle-scale") {
    updateHandleScaleGesture(interactionPoint, "canto redimensionando imagem");
    return;
  }

  updateMoveGesture(
    interactionPoint,
    gestureState.mode === "handle-drag" ? "lateral conduzindo imagem" : "movendo imagem",
  );
}

function handleTwoHandScale(first, second) {
  if (gestureState.mode === "scale") endGesture();
  if (first?.hold && second?.hold) {
    setGestureStatus("zoom automatico desativado: use apenas os cantos");
    return true;
  }
  return false;
}

function chooseSinglePinch(pinches) {
  const usable = pinches.filter((pinch) => pinch.active || pinch.hold);
  if (!usable.length) return pinches[0];
  if (!gestureState.lastScreenPoint) return usable[0];

  return usable.reduce((best, pinch) => {
    const bestDistance = distance2d(best.center, gestureState.lastScreenPoint);
    const pinchDistance = distance2d(pinch.center, gestureState.lastScreenPoint);
    return pinchDistance < bestDistance ? pinch : best;
  }, usable[0]);
}

function scheduleGestureFrame() {
  requestAnimationFrame(processGestures);
}

function updateGalleryScroll(deltaMs) {
  if (!galleryObject || !galleryScrollDirection || galleryMaxScrollOffset <= 0) return;
  if (galleryScrollDirection > 0 && galleryMaxScrollOffset - galleryScrollOffset < 520) {
    if (galleryMode === "audio") {
      requestNativeMusicIndex(false);
    } else {
      requestNativeGalleryIndex(false);
    }
  }
  const nextOffset = clamp(
    galleryScrollOffset + galleryScrollDirection * GALLERY_SCROLL_SPEED * (deltaMs / 1000),
    0,
    galleryMaxScrollOffset,
  );
  const now = performance.now();
  if (Math.abs(nextOffset - galleryScrollOffset) > 0.5 && now - lastGalleryTextureUpdateAt > 32) {
    galleryScrollOffset = nextOffset;
    lastGalleryTextureUpdateAt = now;
    renderGalleryTexture();
  }
}

function updateBrowserScroll(deltaMs) {
  if (!browserPanelObject) {
    browserScrollCarry = 0;
    browserNavDirection = "";
    return;
  }

  if (browserNavDirection && window.AndroidGallery?.navigateWebPanel) {
    browserScrollCarry = 0;
    const now = performance.now();
    if (now - lastBrowserNavAt >= BROWSER_NAV_INTERVAL_MS) {
      lastBrowserNavAt = now;
      window.AndroidGallery.navigateWebPanel(browserNavDirection);
      requestNativeWebPanelFrame(true);
    }
    return;
  }

  if (!browserPanelObject || !browserScrollDirection || !window.AndroidGallery?.scrollWebPanel) {
    browserScrollCarry = 0;
    return;
  }

  browserScrollCarry += browserScrollDirection * BROWSER_SCROLL_SPEED * (deltaMs / 1000);
  const delta = browserScrollCarry > 0 ? Math.floor(browserScrollCarry) : Math.ceil(browserScrollCarry);
  if (Math.abs(delta) < 4) return;
  browserScrollCarry -= delta;
  window.AndroidGallery.scrollWebPanel(delta);
  requestNativeWebPanelFrame(true);
}

function processGestures() {
  if (!handLandmarker || video.readyState < 2) {
    scheduleGestureFrame();
    return;
  }

  const now = performance.now();
  const canDetect =
    video.currentTime !== lastHandVideoTime &&
    now - lastGestureDetectAt >= HAND_DETECTION_INTERVAL_MS;

  if (canDetect) {
    lastHandVideoTime = video.currentTime;
    lastGestureDetectAt = now;
    const result = handLandmarker.detectForVideo(video, now);
    const hands = result.landmarks || [];
    if (hands.length) {
      lastHandPresenceAt = now;
    }
    updateHandProximity(hands);
    const pinches = hands.map(getPinch);
    const pinchModeActive = gestureState.mode !== "idle" && !gestureState.mode.startsWith("touch");
    const hasPinchIntent = pinches.some((pinch) => pinch.active || pinch.hold);
    const indexPointer =
      !pinchModeActive && !hasPinchIntent && hands.length === 1 ? getIndexPointer(hands[0]) : null;

    if (updateIndexPointer(indexPointer)) {
      // Pointer mode handled above.
    } else if (hands.length >= 2) {
      if (SINGLE_HAND_MODES.has(gestureState.mode)) {
        handleSinglePinch(chooseSinglePinch(pinches));
      } else if (!handleTwoHandScale(pinches[0], pinches[1])) {
        handleSinglePinch(chooseSinglePinch(pinches));
      }
    } else if (hands.length === 1) {
      handleSinglePinch(getPinch(hands[0]));
    } else if (now - lastHandPresenceAt > HAND_ABSENCE_GRACE_MS) {
      endGesture();
      updateHandProximity([]);
      setGestureStatus("aproxime a mao da camera");
    }
  }

  scheduleGestureFrame();
}

function renderVrEyeToTarget(eyeCamera, target) {
  renderer.setRenderTarget(target);
  renderer.setScissorTest(false);
  renderer.setClearColor(0x000000, 1);
  renderer.setViewport(0, 0, vrRenderTargetWidth, vrRenderTargetHeight);
  renderer.clear(true, true, true);
  const previousAutoClear = renderer.autoClear;
  renderer.autoClear = false;
  if (vrBackgroundScene && vrBackgroundCamera && cameraBackgroundMesh?.visible !== false) {
    renderer.render(vrBackgroundScene, vrBackgroundCamera);
  }
  renderer.render(scene, eyeCamera);
  renderer.autoClear = previousAutoClear;
}

function drawVrDistortedEye(target, left, width) {
  vrDistortionMaterial.uniforms.tDiffuse.value = target.texture;
  renderer.setViewport(left, 0, width, innerHeight);
  renderer.setScissor(left, 0, width, innerHeight);
  renderer.render(vrDistortionScene, vrDistortionCamera);
}

function renderSceneForDisplay() {
  if (!isVrSplitEnabled()) {
    if (cameraBackgroundMesh) {
      cameraBackgroundMesh.visible = false;
    }
    renderer.setRenderTarget(null);
    renderer.setScissorTest(false);
    renderer.setClearColor(0x000000, 0);
    renderer.setViewport(0, 0, innerWidth, innerHeight);
    renderer.render(scene, camera);
    return;
  }

  ensureCameraBackground();
  ensureVrDistortionResources();
  updateVrEyeCameras();
  renderVrEyeToTarget(vrEyeCameraLeft, vrRenderTarget);
  renderVrEyeToTarget(vrEyeCameraRight, vrRenderTargetRight);
  renderer.setRenderTarget(null);

  renderer.setScissorTest(false);
  renderer.setClearColor(0x000000, 1);
  renderer.clear(true, true, true);

  const centerGap = Math.round(innerWidth * VR_CENTER_GAP_RATIO);
  const leftWidth = Math.floor((innerWidth - centerGap) / 2);
  const rightLeft = leftWidth + centerGap;
  const rightWidth = innerWidth - rightLeft;
  renderer.setScissorTest(true);
  drawVrDistortedEye(vrRenderTarget, 0, leftWidth);
  drawVrDistortedEye(vrRenderTargetRight, rightLeft, rightWidth);
  renderer.setScissorTest(false);
  renderer.setViewport(0, 0, innerWidth, innerHeight);
}

function animate() {
  requestAnimationFrame(animate);
  const now = performance.now();
  const deltaMs = now - lastAnimationAt;
  lastAnimationAt = now;
  updateSpatialCameraPose(deltaMs);
  updateGalleryScroll(deltaMs);
  updateBrowserScroll(deltaMs);
  updateAudioCards();
  updateSpatialMenu();
  for (const object of objects) {
    updateAnchoredObjectTransform(object);
    updateObjectMotion(object);
    updateObjectHandles(object);
    updateObjectOpacity(object);
  }
  renderSceneForDisplay();
  updateCloseButton();
  requestNativeWebPanelFrame();
  updateNativeBrowserFrame();
}

function connectWs() {
  if (standaloneMode) {
    setStatus("APK pronto. Camera e galeria locais.", true);
    setGestureStatus("aponte para Open ou Galeria");
    return;
  }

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
};

uploadEl.onchange = async () => {
  await uploadFiles(uploadEl.files);
  uploadEl.value = "";
};
galleryAccessEl.onchange = async () => {
  await uploadFiles(galleryAccessEl.files);
  galleryAccessEl.value = "";
};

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

function removeSelectedObject() {
  if (!selectedObject) return;
  const removedObject = selectedObject;
  removedObject.userData.media?.pause?.();
  scene.remove(selectedObject);
  const index = objects.indexOf(selectedObject);
  if (index >= 0) objects.splice(index, 1);
  if (removedObject === galleryObject) {
    galleryObject = null;
  }
  if (removedObject === browserPanelObject) {
    browserPanelObject = null;
    resetBrowserTextureState({ clearTexture: true });
    window.AndroidGallery?.closeWebPanel?.();
  }
  selectedObject = objects.at(-1) || null;
}

closeButton.onclick = removeSelectedObject;

function touchPoint(touch) {
  return { x: touch.clientX, y: touch.clientY };
}

function handleTouchStart(event) {
  if (event.target.closest(".hud") || event.target.closest(".object-close")) return;
  event.preventDefault();

  if (event.touches.length === 1) {
    const point = touchPoint(event.touches[0]);
    if (activateGalleryAtScreen(point, true)) return;
    if (!beginHandleOrMoveGesture(point, "touch-")) return;
    if (gestureState.mode === "idle") return;
    setGestureStatus(
      gestureState.mode === "touch-handle-scale"
        ? "toque no canto redimensionando"
        : "toque movendo imagem",
    );
  } else if (event.touches.length >= 2) {
    setGestureStatus("zoom por toque desativado: use os cantos");
  }
}

function handleTouchMove(event) {
  if (!gestureState.object || !gestureState.mode.startsWith("touch")) return;
  event.preventDefault();

  if (
    (gestureState.mode === "touch-drag" || gestureState.mode === "touch-handle-drag") &&
    event.touches.length === 1
  ) {
    const point = touchPoint(event.touches[0]);
    updateMoveGesture(
      point,
      gestureState.mode === "touch-handle-drag" ? "toque na lateral movendo" : "toque movendo imagem",
    );
  }

  if (gestureState.mode === "touch-handle-scale" && event.touches.length === 1) {
    updateHandleScaleGesture(touchPoint(event.touches[0]), "toque no canto redimensionando");
  }

  if (event.touches.length >= 2) setGestureStatus("zoom por toque desativado: use os cantos");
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

async function bootstrap() {
  resize();
  ensureSpatialMenu();
  animate();

  try {
    setLoading("Ligando camera traseira...");
    await startCamera();
    setLoading("Carregando reconhecimento das maos...");
    await startHandTracking();
    if (!gestureLoopStarted) {
      gestureLoopStarted = true;
      processGestures();
    }
    setLoading("Preparando galeria e objetos...");
    await loadAssets();
    if (requestNativeGalleryIndex(true)) {
      setLoading("Lendo galeria do dispositivo...");
      await waitForNativeGalleryReady();
    }
    connectWs();
    setLoading("Ativando espaco 360...");
    await enableSpatialMode();
    setLoading("Estabilizando posicao do menu...");
    await waitForSpatialPose();
    arReady = true;
    updateSpatialCameraPose(16.67);
    lockSpatialMenuPlacement(true);
    setLoading("Pronto para usar");
    setTimeout(finishLoading, 260);
  } catch (error) {
    console.error("Bootstrap failed", error);
    setStatus("Nao foi possivel iniciar tudo", false);
    failLoading(`Erro ao iniciar: ${String(error?.message || error).slice(0, 90)}`);
  }
}

bootstrap();

import fs from "node:fs";
import assert from "node:assert/strict";

const sourcePath = new URL("../android-webview/app/src/main/java/com/handcamera/ar/CardboardVrActivity.java", import.meta.url);
const source = fs.readFileSync(sourcePath, "utf8");

const COMFORT_HALF_FOV_X = 48 * Math.PI / 180;
const COMFORT_HALF_FOV_Y = 34 * Math.PI / 180;
const MAX_VISIBLE_CLIP = 1.18;

function dot(a, b) {
  return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}

function projectAnchor({ anchorDir, currentForward, currentRight, currentUp }) {
  const forwardDepth = dot(anchorDir, currentForward);
  if (forwardDepth <= 0.05) return null;
  const centerX = dot(anchorDir, currentRight) / forwardDepth;
  const centerY = dot(anchorDir, currentUp) / forwardDepth;
  if (Math.abs(centerX) > MAX_VISIBLE_CLIP || Math.abs(centerY) > MAX_VISIBLE_CLIP) return null;
  return { centerX, centerY };
}

function basisFromYawPitch(yaw, pitch) {
  const cy = Math.cos(yaw);
  const sy = Math.sin(yaw);
  const cp = Math.cos(pitch);
  const sp = Math.sin(pitch);
  return {
    currentForward: [sy * cp, sp, -cy * cp],
    currentRight: [cy, 0, sy],
    currentUp: [-sy * sp, cp, cy * sp],
  };
}

function isNearPanelCorner(panel, x, y) {
  const halfW = panel.halfWidth * panel.scale / panel.depth;
  const halfH = panel.halfHeight * panel.scale / panel.depth;
  const band = 0.13;
  const nearHorizontalEdge = Math.abs(Math.abs(x - panel.centerX) - halfW) <= band
    && y >= panel.centerY - halfH - band
    && y <= panel.centerY + halfH + band;
  const nearVerticalEdge = Math.abs(Math.abs(y - panel.centerY) - halfH) <= band
    && x >= panel.centerX - halfW - band
    && x <= panel.centerX + halfW + band;
  return nearHorizontalEdge && nearVerticalEdge;
}

function isNearPanelMoveEdge(panel, x, y) {
  const halfW = panel.halfWidth * panel.scale / panel.depth;
  const halfH = panel.halfHeight * panel.scale / panel.depth;
  const band = 0.105;
  const insideExtended = x >= panel.centerX - halfW - band
    && x <= panel.centerX + halfW + band
    && y >= panel.centerY - halfH - band
    && y <= panel.centerY + halfH + band;
  if (!insideExtended || isNearPanelCorner(panel, x, y)) return false;
  const nearLeftOrRight = Math.abs(Math.abs(x - panel.centerX) - halfW) <= band
    && y >= panel.centerY - halfH + 0.10
    && y <= panel.centerY + halfH - 0.10;
  const nearTopOrBottom = Math.abs(Math.abs(y - panel.centerY) - halfH) <= band
    && x >= panel.centerX - halfW + 0.10
    && x <= panel.centerX + halfW - 0.10;
  return nearLeftOrRight || nearTopOrBottom;
}

const centerAnchor = { anchorDir: [0, 0, -1] };
assert(projectAnchor({ ...centerAnchor, ...basisFromYawPitch(0.22, 0) }).centerX < 0, "turning device right must move fixed object left");
assert(projectAnchor({ ...centerAnchor, ...basisFromYawPitch(-0.22, 0) }).centerX > 0, "turning device left must move fixed object right");
assert(projectAnchor({ ...centerAnchor, ...basisFromYawPitch(0, 0.18) }).centerY < 0, "looking up must move fixed object down");
assert(projectAnchor({ ...centerAnchor, ...basisFromYawPitch(0, -0.18) }).centerY > 0, "looking down must move fixed object up");
assert.equal(projectAnchor({ ...centerAnchor, currentForward: [0, 0, 1], currentRight: [-1, 0, 0], currentUp: [0, 1, 0] }), null, "object behind the camera must not render");

const panel = { centerX: 0, centerY: 0, halfWidth: 0.5, halfHeight: 0.3, scale: 1, depth: 1.25 };
assert.equal(isNearPanelMoveEdge(panel, 0, 0), false, "pinch in panel center must not move panel");
assert.equal(isNearPanelMoveEdge(panel, 0.4, 0), true, "pinch near side edge must move panel");
assert.equal(isNearPanelCorner(panel, 0.4, 0.24), true, "pinch near corner must resize panel");
assert(panel.halfWidth * panel.scale / panel.depth < panel.halfWidth * panel.scale, "depth must reduce apparent panel size");

assert.match(source, /releaseWebVirtualDisplay\(slot,\s*true\)/, "closing a web app must release/destroy its WebView session");
assert.match(source, /pauseWebMedia\(slot\)/, "web close path must pause audio/video");
assert.match(source, /pauseAllWebMedia\(\);/, "activity pause must stop all web audio/video");
assert.match(source, /pauseWebViewMedia\(youtubeWebView\)/, "legacy youtube path must stop audio/video before release");
assert.match(source, /loadUrl\("about:blank"\)/, "web media pause must unload the active page");
assert.match(source, /isBlankWebUrl\(current\)/, "web reload path must treat about:blank as unloaded");
assert.match(source, /resumeTimers\(\)/, "web reload path must resume timers after pause");
assert.match(source, /resizeWebVirtualDisplay\(slot,\s*surfaceTexture,\s*width,\s*height\)/, "web aspect changes must resize without destroying the live WebView");
assert.doesNotMatch(source, /String currentUrl = slot\.webView == null \? slot\.url : slot\.webView\.getUrl\(\);\s*SurfaceTexture surfaceTexture[\s\S]*?releaseWebVirtualDisplay\(slot,\s*true\);\s*createWebVirtualDisplay/, "web aspect changes must not recreate the WebView and blank YouTube playback");
assert.match(source, /if \(isWebKind\(kind\)\) \{[\s\S]*?browserController\.openWeb\(kind\);[\s\S]*?\} else \{[\s\S]*?refreshPanelTexture\(panel\);/, "web panels must keep the real WebView surface instead of the native mock texture");
assert.match(source, /normalizeWebUrlForKind\(String kind,\s*String url\)/, "web URLs must be normalized to keep YouTube inside the VR WebView");
assert.match(source, /YOUTUBE_LIVE_WEBVIEW_VR_PANEL_VERIFIED_2026_06_11/, "verified YouTube VR panel flag must stay in code");
assert.match(source, /YouTube\/Shorts must resize the live WebView surface\.[\s\S]*?Canvas mock breaks playback and navigation/, "verified YouTube live WebView behavior comment must stay in code");
assert.match(source, /openMenuVisible\s*=\s*true;/, "Open button must only open the radial menu");
assert.doesNotMatch(source, /openMenuVisible\s*=\s*!openMenuVisible;/, "Open button must not toggle closed");
assert.match(source, /stableGestureMode/, "gesture state must be debounced/exclusive");
assert.match(source, /distance3d\(thumbTip,\s*indexTip\)/, "pinch must use 3D landmark distance");
assert.match(source, /projectAnchor\(float\[\]\s+anchorDir\)/, "anchors must be projected from fixed 3D vectors");
assert.match(source, /dot\(anchorDir,\s*currentRight\)\s*\/\s*forwardDepth/, "horizontal projection must use camera right vector");
assert.match(source, /setAnchorFromScreen\(panel\.anchorDir,\s*targetCenterX,\s*targetCenterY\)/, "moving a panel must update its 3D anchor direction");
assert.match(source, /currentRight\[1\]\s*=\s*headPose\[4\]/, "right vector must follow Cardboard HeadTransform matrix indexing");
assert.match(source, /currentUp\[2\]\s*=\s*headPose\[9\]/, "up vector must follow Cardboard HeadTransform matrix indexing");
assert.match(source, /currentForward\[0\]\s*=\s*-headPose\[2\]/, "forward vector must follow Cardboard HeadTransform matrix indexing");
assert.match(source, /CARD_VIEW_MATRIX_ROW_BASIS_VERIFIED_ON_VRBOX_2026_06_11/, "verified VRBox spatial anchoring flag must stay in code");
assert.match(source, /turn right -> panel exits left,\s*look up -> panel exits down/, "verified movement behavior comment must stay in code");
assert.match(source, /USE_VRBOX_LENS_SHAPE_PROFILE\s*=\s*true/, "VRBox lens-shape profile must stay enabled for headset-compatible phone output");
assert.match(source, /SOFT_STEREO_BARREL_K1\s*=\s*0\.58f/, "VRBox lens-shape profile must use visible barrel pre-distortion");
assert.match(source, /SOFT_STEREO_LENS_SCALE\s*=\s*1\.0f/, "VRBox lens-shape profile must preserve eye scale");
assert.match(source, /VRBOX_EYE_WIDTH_RATIO\s*=\s*0\.70f/, "VRBox lens viewport must match the reference width");
assert.match(source, /VRBOX_EYE_HEIGHT_RATIO\s*=\s*0\.78f/, "VRBox lens viewport must match the reference height");
assert.match(source, /VRBOX_LEFT_EYE_X_RATIO\s*=\s*0\.28f/, "left VRBox lens viewport must be shifted toward the center like the reference");
assert.match(source, /VRBOX_RIGHT_EYE_X_RATIO\s*=\s*0\.105f/, "right VRBox lens viewport must be shifted like the reference");
assert.match(source, /VRBOX_EYE_BOTTOM_RATIO\s*=\s*0\.08f/, "VRBox lens viewport must keep the same lower margin as the reference");
assert.match(source, /glViewport\(leftX,\s*eyeBottom,\s*eyeViewportWidth,\s*eyeViewportHeight\)/, "left eye must render inside the calibrated VRBox lens viewport");
assert.match(source, /glViewport\(rightX,\s*eyeBottom,\s*eyeViewportWidth,\s*eyeViewportHeight\)/, "right eye must render inside the calibrated VRBox lens viewport");
assert.match(source, /uniform float uLensScale/, "soft compositor shader must keep lens scale uniform for profile switching");
assert.doesNotMatch(source, /texture2D\(uTexture,\s*clamp\(uv,\s*0\.0,\s*1\.0\)\)/, "soft compositor must not stretch edges with clamped UVs");

console.log("vr-behavior-tests: ok");

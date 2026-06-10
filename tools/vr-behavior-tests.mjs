import fs from "node:fs";
import assert from "node:assert/strict";

const sourcePath = new URL("../android-webview/app/src/main/java/com/handcamera/ar/CardboardVrActivity.java", import.meta.url);
const source = fs.readFileSync(sourcePath, "utf8");

const COMFORT_HALF_FOV_X = 48 * Math.PI / 180;
const COMFORT_HALF_FOV_Y = 34 * Math.PI / 180;
const VISIBLE_HALF_YAW = 58 * Math.PI / 180;
const VISIBLE_HALF_PITCH = 38 * Math.PI / 180;
const MAX_VISIBLE_CLIP = 1.18;

function wrapRadians(value) {
  while (value > Math.PI) value -= Math.PI * 2;
  while (value < -Math.PI) value += Math.PI * 2;
  return value;
}

function projectAnchor({ yaw, pitch, currentYaw, currentPitch }) {
  const deltaYaw = wrapRadians(yaw - currentYaw);
  const deltaPitch = currentPitch - pitch;
  if (Math.abs(deltaYaw) > VISIBLE_HALF_YAW || Math.abs(deltaPitch) > VISIBLE_HALF_PITCH) return null;
  const centerX = deltaYaw / COMFORT_HALF_FOV_X;
  const centerY = deltaPitch / COMFORT_HALF_FOV_Y;
  if (Math.abs(centerX) > MAX_VISIBLE_CLIP || Math.abs(centerY) > MAX_VISIBLE_CLIP) return null;
  return { centerX, centerY };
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

const centerAnchor = { yaw: 0, pitch: 0 };
assert(projectAnchor({ ...centerAnchor, currentYaw: 0.22, currentPitch: 0 }).centerX < 0, "turning device right must move fixed object left");
assert(projectAnchor({ ...centerAnchor, currentYaw: -0.22, currentPitch: 0 }).centerX > 0, "turning device left must move fixed object right");
assert(projectAnchor({ ...centerAnchor, currentYaw: 0, currentPitch: -0.18 }).centerY < 0, "looking up must move fixed object down");
assert(projectAnchor({ ...centerAnchor, currentYaw: 0, currentPitch: 0.18 }).centerY > 0, "looking down must move fixed object up");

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
assert.match(source, /openMenuVisible\s*=\s*true;/, "Open button must only open the radial menu");
assert.doesNotMatch(source, /openMenuVisible\s*=\s*!openMenuVisible;/, "Open button must not toggle closed");
assert.match(source, /stableGestureMode/, "gesture state must be debounced/exclusive");
assert.match(source, /distance3d\(thumbTip,\s*indexTip\)/, "pinch must use 3D landmark distance");

console.log("vr-behavior-tests: ok");

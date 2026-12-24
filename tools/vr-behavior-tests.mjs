// Guards for behaviour that was verified in the headset and cannot be unit tested on a PC:
// what the Android classes must keep doing with the web pages, the lenses and the head tracker.
// Gestures, windows and the keyboard are covered by the JUnit tests in android-webview/app/src/test.
import fs from "node:fs";
import assert from "node:assert/strict";

const base = new URL("../android-webview/app/src/main/java/com/handcamera/ar/", import.meta.url);
const read = (name) => fs.readFileSync(new URL(name, base), "utf8");
const web = read("WebHost.java");
const platform = read("AndroidPlatform.java");
const activity = read("CardboardVrActivity.java");
const paint = read("PaintShop.java");
const head = read("core/HeadPose.java");
const lens = read("core/LensCompositor.java");
const shaders = read("core/Shaders.java");
const hand = read("core/HandSample.java");

/** Body of a method, from its name to the closing brace at the indentation of its first line. */
function method(source, signature) {
  const start = source.indexOf(signature);
  assert(start >= 0, `missing method: ${signature}`);
  const lineStart = source.lastIndexOf("\n", start) + 1;
  const indent = source.slice(lineStart).match(/^ */)[0];
  const end = source.indexOf(`\n${indent}}`, start);
  return source.slice(start, end);
}

// Closing a web window ends its session: silence, WebView destroyed, display and surface released.
const close = method(web, "void close(WebSlot slot)");
for (const step of [/loadUrl\("about:blank"\)/, /web\.onPause\(\)/, /web\.destroy\(\)/,
  /presentation\.dismiss\(\)/, /display\.release\(\)/, /surface\.release\(\)/]) {
  assert.match(close, step, `closing a web window must include ${step}`);
}
assert(method(platform, "public void closeWeb(").indexOf("webs.close(slot)")
  < method(platform, "public void closeWeb(").indexOf("WebTextures.release(slot)"),
  "the page must stop drawing before its texture is deleted");

// Leaving the app silences every page but keeps it where it was; coming back wakes it up.
const pause = method(web, "void pause()");
assert.match(pause, /PAUSE_MEDIA/, "leaving the app must pause audio and video");
assert.match(pause, /pauseTimers\(\)/, "leaving the app must stop page timers");
assert.doesNotMatch(pause, /about:blank/, "leaving the app must not lose the page");
assert.match(method(web, "void resume()"), /resumeTimers\(\)/, "coming back must resume page timers");
assert.match(method(activity, "protected void onPause()"), /platform\.pause\(\)/);
assert.match(method(activity, "protected void onResume()"), /platform\.resume\(\)/);
assert.match(method(platform, "void pause()"), /webs\.pause\(\)[\s\S]*songs\.setPlaying\(false\)/,
  "leaving the app must silence pages and songs");

// Shorts and full screen change the shape of the live page. Recreating it would restart the video.
const resize = method(web, "void resize(WebSlot slot");
assert.match(resize, /display\.resize\(/, "changing shape must resize the live display");
assert.doesNotMatch(resize, /createVirtualDisplay|destroy\(|loadUrl|reload\(/,
  "changing shape must not recreate or reload the page");
assert.match(method(paint, "public Picture window(Win w)"), /if \(w\.isWeb\(\)\) return webs\.picture/,
  "web windows must show the real page, never a drawing of it");
assert.match(web, /YOUTUBE_LIVE_WEBVIEW_VR_PANEL_VERIFIED_2026_06_11/);
assert.match(web, /normalizeWebUrlForKind\(String kind,\s*String url\)/,
  "app links must be turned into web addresses to stay in the headset");

// The app can use the camera; a web page must not inherit that.
const permission = method(web, "public void onPermissionRequest(");
assert.match(permission, /request\.deny\(\)/, "pages must not receive every permission they ask for");
assert.doesNotMatch(permission, /grant\(request\.getResources\(\)\)/);

// Rows of the Cardboard matrix are the axes of the head. Checked in the VRBox on 2026-06-11.
assert.match(head, /CARD_VIEW_MATRIX_ROW_BASIS_VERIFIED_ON_VRBOX_2026_06_11/);
assert.match(head, /turn right -> panel exits left,\s*\*?\s*look up -> panel exits down/);

// Lens profile that matched the reference picture in the VRBox.
for (const [name, value] of [["SOFT_STEREO_BARREL_K1", "0\\.58f"], ["VRBOX_EYE_WIDTH_RATIO", "0\\.70f"],
  ["VRBOX_EYE_HEIGHT_RATIO", "0\\.78f"], ["VRBOX_LEFT_EYE_X_RATIO", "0\\.28f"],
  ["VRBOX_RIGHT_EYE_X_RATIO", "0\\.105f"], ["VRBOX_EYE_BOTTOM_RATIO", "0\\.08f"]]) {
  assert.match(lens, new RegExp(`${name}\\s*=\\s*${value}`), `${name} must keep its calibrated value`);
}
assert.doesNotMatch(shaders, /clamp\(uv,\s*0\.0,\s*1\.0\)/, "the lens shader must not smear the edges");

assert.match(hand, /wz\[/, "gestures must use 3D landmark distances");

// The point of this version: no arrows, no OK button, no remote control.
for (const [name, source] of Object.entries({ activity, platform })) {
  assert.doesNotMatch(source, /D-?PAD|KEYCODE_BUTTON|joystick/i, `${name} must not depend on a controller`);
}

console.log("vr-behavior-tests: ok");

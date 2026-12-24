package com.handcamera.ar.core;

/** GLSL ES 1.00 sources. */
final class Shaders {
    private Shaders() {}

    private static final String EXTERNAL = "#extension GL_OES_EGL_image_external : require\n";
    private static final String PRECISION = "precision highp float;\n";

    /**
     * Fills the eye with the camera, corrected for the head movement since the picture was taken:
     * each screen point is a ray, turned from the display pose to the camera pose.
     */
    static final String RAY_VERTEX =
        "attribute vec2 aPos;\n"
            + "uniform vec4 uRect;\n"
            + "uniform vec2 uTan;\n"
            + "uniform mat3 uWarp;\n"
            + "varying vec3 vRay;\n"
            + "varying vec2 vTan;\n"
            + "void main() {\n"
            + "  vTan = uRect.xy + aPos * uRect.zw;\n"
            + "  gl_Position = vec4(vTan / uTan, 0.0, 1.0);\n"
            + "  vRay = uWarp * vec3(vTan, 1.0);\n"
            + "}\n";

    private static final String CAMERA =
        "uniform samplerExternalOES uCamera;\n"
            + "uniform mat4 uCameraMatrix;\n"
            + "uniform mat2 uSpin;\n"
            + "uniform vec2 uCameraTan;\n"
            + "vec3 camera(vec3 ray) {\n"
            + "  if (ray.z < 0.05) return vec3(0.0);\n"
            + "  vec2 n = ray.xy / ray.z / uCameraTan;\n"
            + "  vec2 uv = 0.5 + 0.5 * (uSpin * clamp(n, -1.0, 1.0));\n"
            + "  vec2 over = max(abs(n) - 1.0, 0.0);\n"
            + "  float inside = clamp(1.0 - (over.x + over.y) * 9.0, 0.0, 1.0);\n"
            + "  return texture2D(uCamera, (uCameraMatrix * vec4(uv, 0.0, 1.0)).xy).rgb * inside;\n"
            + "}\n";

    static final String PASSTHROUGH_FRAGMENT =
        EXTERNAL + PRECISION + CAMERA
            + "varying vec3 vRay;\n"
            + "varying vec2 vTan;\n"
            + "void main() {\n"
            + "  gl_FragColor = vec4(camera(vRay), 1.0);\n"
            + "}\n";

    static final int BONES = 22;
    /** How much of the room shows through a window right around the hand. */
    private static final String VEIL = "0.26";
    /** A little less than solid, so the key or button under a finger can still be made out. */
    private static final String HAND_OPACITY = "0.92";

    /**
     * The user's own hands, taken from the camera picture and laid over the windows.
     *
     * <p>The bones say roughly where the hand is, a moment late and a little wide. So only the middle
     * of each finger is taken for granted; towards the edges a pixel counts as hand when it has the
     * colour of the hand. What is not hand leaves the window whole, just see-through around it.
     */
    static final String HAND_FRAGMENT =
        EXTERNAL + PRECISION + CAMERA
            + "varying vec3 vRay;\n"
            + "varying vec2 vTan;\n"
            + "uniform vec4 uBone[" + BONES + "];\n"
            + "uniform vec2 uGirth[" + BONES + "];\n"
            + "uniform float uAlpha;\n"
            + "uniform float uSoft;\n"
            + "uniform vec3 uReach;\n"
            + "uniform vec4 uSkin;\n"
            + "vec2 tint(vec3 c) { return c.rg / (c.r + c.g + c.b + 0.03); }\n"
            + "void main() {\n"
            + "  float d = 1.0;\n"
            + "  for (int i = 0; i < " + BONES + "; i++) {\n"
            + "    vec2 a = vTan - uBone[i].xy;\n"
            + "    vec2 b = uBone[i].zw - uBone[i].xy;\n"
            + "    float t = clamp(dot(a, b) / max(dot(b, b), 1e-7), 0.0, 1.0);\n"
            + "    d = min(d, length(a - t * b) - mix(uGirth[i].x, uGirth[i].y, t));\n"
            + "  }\n"
            + "  if (d > uReach.z) discard;\n"
            + "  vec3 c = camera(vRay);\n"
            + "  float shape = 1.0 - smoothstep(-uSoft, uSoft, d);\n"
            // Sensor noise would fray the edge, so the colour is judged over a small neighbourhood.
            + "  vec2 o = vec2(uSoft * 0.55, uSoft * 0.25);\n"
            + "  vec3 m = 0.2 * (c + camera(vRay + vec3(o, 0.0)) + camera(vRay - vec3(o, 0.0))\n"
            + "    + camera(vRay + vec3(-o.y, o.x, 0.0)) + camera(vRay + vec3(o.y, -o.x, 0.0)));\n"
            + "  vec3 grey = vec3(0.3, 0.6, 0.1);\n"
            + "  float light = dot(m, grey) / (dot(uSkin.rgb, grey) + 0.02);\n"
            + "  float alike = (1.0 - smoothstep(0.028, 0.085, distance(tint(m), tint(uSkin.rgb))))\n"
            + "    * smoothstep(0.22, 0.45, light) * (1.0 - smoothstep(1.9, 2.8, light));\n"
            + "  float near = 1.0 - smoothstep(uReach.y * 0.5, uReach.y, d);\n"
            + "  float unsure = uSkin.a * smoothstep(-uReach.x, -uReach.x * 0.35, d);\n"
            + "  float solid = mix(shape, alike * near, unsure);\n"
            + "  float veil = " + VEIL + " * (1.0 - smoothstep(-uReach.x, uReach.z, d));\n"
            + "  float k = uAlpha * max(solid * " + HAND_OPACITY + ", veil);\n"
            + "  if (k < 0.004) discard;\n"
            + "  gl_FragColor = vec4(c * k, k);\n"
            + "}\n";

    /** A flat rectangle somewhere in front of the eye; vLocal is in tan units from its centre. */
    static final String PLANE_VERTEX =
        "attribute vec2 aPos;\n"
            + "uniform vec2 uTan;\n"
            + "uniform vec3 uCentre;\n"
            + "uniform vec3 uRight;\n"
            + "uniform vec3 uUp;\n"
            + "uniform vec2 uReach;\n"
            + "varying vec2 vLocal;\n"
            + "void main() {\n"
            + "  vLocal = aPos * uReach;\n"
            + "  vec3 p = uCentre + vLocal.x * uRight + vLocal.y * uUp;\n"
            + "  gl_Position = vec4(p.xy / uTan, 0.0, p.z);\n"
            + "}\n";

    private static final String BOX =
        "float box(vec2 p, vec2 h, float r) {\n"
            + "  vec2 q = abs(p) - h + r;\n"
            + "  return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;\n"
            + "}\n";

    static String picture(boolean external) {
        return (external ? EXTERNAL : "") + PRECISION
            + "uniform " + (external ? "samplerExternalOES" : "sampler2D") + " uPicture;\n"
            + "uniform mat4 uMatrix;\n"
            + "uniform vec4 uRegion;\n"
            + "uniform vec2 uHalf;\n"
            + "uniform float uRadius;\n"
            + "uniform float uPixel;\n"
            + "uniform vec4 uTint;\n"
            + "varying vec2 vLocal;\n"
            + BOX
            + "void main() {\n"
            + "  float k = clamp(0.5 - box(vLocal, uHalf, uRadius) / uPixel, 0.0, 1.0);\n"
            + "  if (k <= 0.0) discard;\n"
            + "  vec2 at = mix(uRegion.xy, uRegion.zw, vLocal / uHalf * 0.5 + 0.5);\n"
            + "  vec4 c = texture2D(uPicture, (uMatrix * vec4(at, 0.0, 1.0)).xy);\n"
            + "  gl_FragColor = c * vec4(uTint.rgb * uTint.a, uTint.a) * k;\n"
            + "}\n";
    }

    /** Rounded boxes, rings, dots, soft shadows and tapered lines. */
    static final String SHAPE_FRAGMENT =
        PRECISION
            + "uniform vec2 uHalf;\n"
            + "uniform float uRadius;\n"
            + "uniform float uSoft;\n"
            + "uniform vec4 uFill;\n"
            + "uniform vec4 uEdge;\n"
            + "uniform float uEdgeWidth;\n"
            + "uniform float uSweep;\n"
            + "uniform vec2 uFade;\n"
            + "varying vec2 vLocal;\n"
            + BOX
            + "void main() {\n"
            + "  float d = box(vLocal, uHalf, uRadius);\n"
            + "  float fill = uFill.a * (1.0 - smoothstep(-uSoft, uSoft, d));\n"
            + "  float edge = 0.0;\n"
            + "  if (uEdgeWidth > 0.0) {\n"
            + "    edge = uEdge.a * (1.0 - smoothstep(-uSoft, uSoft, abs(d + uEdgeWidth) - uEdgeWidth));\n"
            + "    if (uSweep < 1.0) {\n"
            + "      float turn = atan(-vLocal.x, -vLocal.y) / 6.2831853 + 0.5;\n"
            + "      edge *= step(turn, uSweep);\n"
            + "    }\n"
            + "  }\n"
            + "  vec4 c = vec4(uFill.rgb * fill, fill) * (1.0 - edge) + vec4(uEdge.rgb * edge, edge);\n"
            + "  c *= mix(uFade.x, uFade.y, vLocal.x / max(uHalf.x, 1e-6) * 0.5 + 0.5);\n"
            + "  if (c.a < 0.003) discard;\n"
            + "  gl_FragColor = c;\n"
            + "}\n";

    static final String LENS_VERTEX =
        "attribute vec2 aPos;\n"
            + "varying vec2 vCentred;\n"
            + "void main() {\n"
            + "  gl_Position = vec4(aPos, 0.0, 1.0);\n"
            + "  vCentred = aPos;\n"
            + "}\n";

    /** The barrel that undoes the lens, tuned in the headset. Four samples where it shrinks a lot. */
    static final String LENS_FRAGMENT =
        PRECISION
            + "uniform sampler2D uPicture;\n"
            + "uniform float uBarrelK1;\n"
            + "uniform vec2 uTexel;\n"
            + "varying vec2 vCentred;\n"
            + "void main() {\n"
            + "  float r2 = dot(vCentred, vCentred);\n"
            + "  vec2 uv = vCentred * (1.0 + uBarrelK1 * r2) * 0.5 + 0.5;\n"
            + "  vec2 d = uTexel * 0.27 * (1.0 + 2.0 * uBarrelK1 * r2);\n"
            + "  vec4 c = texture2D(uPicture, uv + vec2(d.x, d.y)) + texture2D(uPicture, uv + vec2(-d.x, d.y))\n"
            + "    + texture2D(uPicture, uv + vec2(d.x, -d.y)) + texture2D(uPicture, uv - d);\n"
            + "  vec2 edge = min(uv, 1.0 - uv);\n"
            + "  float inside = clamp(min(edge.x, edge.y) / 0.006, 0.0, 1.0);\n"
            + "  gl_FragColor = vec4(c.rgb * 0.25 * inside, 1.0);\n"
            + "}\n";
}

#version 330

// Purgatory's own fog: drawn over the finished world from the depth buffer, so no fog or brightness mod can lift it.
uniform sampler2D MainSampler;
uniform sampler2D MainDepthSampler;

layout(std140) uniform PurgFog {
    vec4 FogColor; // rgb, sky cover (0..1)
    vec4 Range;    // start, end, strength, wisp amount
    vec4 Cam;      // tan(half fov x), tan(half fov y), pitch (rad), yaw (rad)
    vec4 Height;   // camera y, fog top y, fade height (0 = no height fade), time (s)
    vec4 Pos;      // camera x, camera z, ground fog extra, -
};

in vec2 texCoord;
out vec4 fragColor;

float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), u.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), u.x), u.y);
}
float fbm(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int k = 0; k < 4; k++) { v += a * noise(p); p = p * 2.03 + vec2(17.1, 9.3); a *= 0.5; }
    return v;
}

void main() {
    vec4 col = texture(MainSampler, texCoord);
    float d = texture(MainDepthSampler, texCoord).r;
    bool sky = d >= 0.999999;

    vec2 ndc = texCoord * 2.0 - 1.0;
    vec3 ray = vec3(ndc.x * Cam.x, ndc.y * Cam.y, -1.0);
    float rayLen = length(ray);
    // view depth of this pixel (near plane 0.05; far is far enough not to matter)
    float z = 0.05 / max(1.0 - d, 1e-7);
    float dist = sky ? 1.0e4 : z * rayLen;
    vec3 dir = ray / rayLen;

    // the ray in the world: pitch (looking down is positive), then yaw
    float cp = cos(Cam.z), sp = sin(Cam.z);
    vec3 w = vec3(dir.x, dir.y * cp + dir.z * sp, -dir.y * sp + dir.z * cp);
    float cy = cos(Cam.w), sy = sin(Cam.w);
    vec3 wd = vec3(-w.x * cy + w.z * sy, w.y, -w.x * sy - w.z * cy);

    float f = clamp((dist - Range.x) / max(Range.y - Range.x, 0.001), 0.0, 1.0);
    f = f * f * (3.0 - 2.0 * f) * 0.35 + f * 0.65;

    // thinner above the fog's top, thicker low down
    if (Height.z > 0.0) {
        float probe = Height.x + wd.y * min(dist, Range.y);
        float low = clamp((Height.y - probe) / Height.z + 0.5, 0.0, 1.0);
        f *= mix(0.25, 1.0, low);
        f = max(f, Pos.z * low * clamp(dist / 6.0, 0.0, 1.0));
    }

    // drifting wisps
    if (Range.w > 0.0) {
        float reach = min(dist, Range.y * 0.8);
        vec2 at = vec2(Pos.x, Pos.y) + wd.xz * reach;
        float n = fbm(at * 0.045 + vec2(Height.w * 0.08, Height.w * 0.03));
        f = clamp(f + (n - 0.5) * Range.w * 1.6 * clamp(dist / 8.0, 0.0, 1.0), 0.0, 1.0);
    }

    if (sky) f = FogColor.a;
    // bright things (beams, lanterns, glowing blocks) shine through the dark
    float lum = dot(col.rgb, vec3(0.3, 0.59, 0.11));
    float fogLum = dot(FogColor.rgb, vec3(0.3, 0.59, 0.11));
    float sat = max(col.r, max(col.g, col.b)) - min(col.r, min(col.g, col.b));
    if (fogLum < 0.5) f *= 1.0 - smoothstep(0.86, 0.98, lum + sat * 0.3) * 0.8;
    f *= Range.z;
    fragColor = vec4(mix(col.rgb, FogColor.rgb, f), col.a);
}

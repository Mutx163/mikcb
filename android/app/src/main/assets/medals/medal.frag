#version 300 es
precision highp float;
in vec3 normal;
in vec3 model;
in vec3 viewOffset;
flat in vec2 tile;
uniform sampler2D materials;
uniform sampler2D occlusion;
uniform bool locked;
out vec4 color;

void main() {
    vec3 surface = normalize(normal);
    vec3 eye = normalize(vec3(0.0, 0.0, 1.0) - viewOffset);
    // 材质图按正交相机烘焙。用反射方向还原查表法线，掠射时平滑避开零向量。
    vec3 halfAngle = reflect(-eye, surface) + vec3(0.0, 0.0, 1.0);
    float weight = smoothstep(0.04, 0.24, dot(halfAngle, halfAngle));
    vec3 grazing = normalize(surface + vec3(0.5 * viewOffset.xy, 0.0));
    vec3 n = normalize(mix(grazing, halfAngle, weight));
    vec2 uv = vec2(n.x, -n.y) / (1.0 + max(n.z, 0.0));
    vec3 rgb = texture(materials, (tile + 0.5 + uv * 0.49) / vec2(3.0, 2.0)).rgb;
    float material = tile.y * 3.0 + tile.x;
    float front = step(0.0, model.z);
    vec2 coord = vec2(0.5 + model.x * 0.5, 0.75 - front * 0.5 - 0.25 * model.y);
    float shade = (texture(occlusion, coord).r - 40.0 / 255.0) * smoothstep(0.002, 0.04, abs(model.z));
    float light = max(dot(surface, normalize(vec3(-0.42, 0.64, 0.73))), 0.0);
    float rim = 1.0 - clamp(dot(surface, eye), 0.0, 1.0);
    float edge = rim * rim;
    float grainVisibility = 1.0 - smoothstep(0.002, 0.005, fwidth(model.y));
    if (material < 1.5) {
        float polish = 1.0 - material;
        float grain = sin(model.y * 610.0 + model.x * 0.9) * grainVisibility;
        rgb *= 0.955 + 0.075 * light + 0.045 * edge + (0.012 - 0.008 * polish) * grain;
        float sheen = (0.035 + 0.075 * polish) * light + (0.025 + 0.055 * polish) * edge;
        rgb = mix(rgb, vec3(1.0, 0.985, 0.95), sheen);
        rgb += vec3(0.032, 0.045, 0.06) * edge;
    }
    if (material == 2.0 || material == 3.0) {
        float soft = light * light * 0.065 + edge * 0.075;
        rgb *= clamp(1.0 - 0.36 * dot(model.xy, model.xy) + 0.10 * light, 0.0, 1.2);
        rgb *= 1.0 - 0.24 * (material - 2.0) * (1.0 - front);
        rgb += vec3(0.53, 0.82, 0.91) * soft * mix(0.32, 1.0, front);
    }
    if (material > 3.5) {
        float gem = step(4.5, material);
        rgb *= 0.88 + 0.13 * light + 0.035 * edge;
        rgb = mix(rgb, vec3(1.0), (0.025 + 0.065 * gem) * light + (0.018 + 0.04 * gem) * edge);
    }
    rgb *= 1.0 - clamp(shade, -0.18, 0.56) * (0.75 - 0.22 * rim);
    float silver = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    color = vec4(locked ? vec3(0.94, 0.97, 1.0) * silver : rgb, 1.0);
}

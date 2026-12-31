#version 300 es
precision highp float;
in vec3 normal;
in vec3 viewOffset;
flat in vec2 tile;
uniform sampler2D materials;
uniform bool locked;
out vec4 color;

void main() {
    vec3 n = normalize(normalize(normal) + 0.5 * viewOffset);
    vec2 uv = vec2(n.x, -n.y) / (1.0 + max(n.z, 0.0));
    vec3 rgb = texture(materials, (tile + 0.5 + uv * 0.49) / vec2(3.0, 2.0)).rgb;
    float silver = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
    color = vec4(locked ? vec3(0.94, 0.97, 1.0) * silver : rgb, 1.0);
}

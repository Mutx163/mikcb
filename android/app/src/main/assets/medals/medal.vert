#version 300 es
layout(location=0) in vec3 position;
layout(location=1) in vec4 surface;
uniform vec4 rotation;
uniform float perspective;
out vec3 normal;
out vec3 model;
out vec3 viewOffset;
flat out vec2 tile;

vec3 rotateMedal(vec3 v) {
    float x = dot(v.xz, rotation.yx);
    float depth = dot(v.zx, vec2(rotation.y, -rotation.x));
    return vec3(x, v.y * rotation.w + depth * rotation.z,
                depth * rotation.w - v.y * rotation.z);
}

void main() {
    model = position;
    vec3 point = rotateMedal(position);
    gl_Position = vec4(point.xy, -point.z * 0.75, 1.0 - point.z * perspective);
    normal = rotateMedal(surface.xyz / 32767.0);
    viewOffset = point * perspective;
    tile = vec2(mod(surface.w, 3.0), floor(surface.w / 3.0));
}

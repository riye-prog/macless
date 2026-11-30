#version 450

layout(set = 0, binding = 2) uniform sampler2D sceneTexture;
layout(set = 0, binding = 3) uniform sampler2D uiTexture;
layout(location = 0) in vec2 uv;
layout(location = 1) in vec2 local;
layout(location = 0) out vec4 outputColor;

vec3 decode(vec3 rgb) {
    return mix(rgb / 12.92, pow((rgb + 0.055) / 1.055, vec3(2.4)), greaterThan(rgb, vec3(0.04045)));
}

vec3 encode(vec3 rgb) {
    rgb = max(rgb, 0.0);
    return mix(rgb * 12.92, 1.055 * pow(rgb, vec3(1.0 / 2.4)) - 0.055, greaterThan(rgb, vec3(0.0031308)));
}

void main() {
    vec4 scene = texture(sceneTexture, uv);
    vec4 overlay = texture(uiTexture, local);
    outputColor = vec4(encode(overlay.rgb + decode(scene.rgb) * (1.0 - overlay.a)),
                       overlay.a + scene.a * (1.0 - overlay.a));
}

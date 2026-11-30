#version 450

layout(set = 0, binding = 0, std140) uniform Ui {
    vec4 display;
    vec4 clip;
} ui;
layout(set = 0, binding = 2) uniform sampler2D sourceTexture;
layout(location = 0) in vec2 uv;
layout(location = 1) in vec4 color;
layout(location = 0) out vec4 outputColor;

vec3 decode(vec3 rgb) {
    return mix(rgb / 12.92, pow((rgb + 0.055) / 1.055, vec3(2.4)), greaterThan(rgb, vec3(0.04045)));
}

void main() {
    vec2 pixel = gl_FragCoord.xy + ui.display.zw;
    if (any(lessThan(pixel, ui.clip.xy)) || any(greaterThanEqual(pixel, ui.clip.zw))) discard;
    vec4 sampled = texture(sourceTexture, uv);
    outputColor = vec4(decode(sampled.rgb) * decode(color.rgb), sampled.a * color.a);
}

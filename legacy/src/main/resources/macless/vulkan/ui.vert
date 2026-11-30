#version 450

layout(set = 0, binding = 0, std140) uniform Ui {
    vec4 display;
    vec4 clip;
} ui;
layout(set = 0, binding = 1, std430) readonly buffer Vertices {
    uint values[];
} vertices;
layout(location = 0) out vec2 uv;
layout(location = 1) out vec4 color;

void main() {
    uint offset = uint(gl_VertexIndex) * 6u;
    vec2 position = uintBitsToFloat(uvec2(vertices.values[offset], vertices.values[offset + 1u]));
    vec2 local = (position - ui.display.zw) / ui.display.xy;
    gl_Position = vec4(local * 2.0 - 1.0, 0.0, 1.0);
    uv = uintBitsToFloat(uvec2(vertices.values[offset + 3u], vertices.values[offset + 4u]));
    color = unpackUnorm4x8(vertices.values[offset + 5u]);
}

#version 450

layout(location = 0) in vec3 position;
layout(location = 0) out vec2 uv;
layout(location = 1) out vec2 local;

layout(set = 0, binding = 0, std140) uniform Quad {
    vec4 source;
    vec4 destination;
    vec4 key;
    vec4 effects;
    vec4 dimensions;
} quad;

void main() {
    local = position.xy;
    uv = quad.source.xy + local * quad.source.zw;
    vec2 point = quad.destination.xy + local * quad.destination.zw;
    gl_Position = vec4(point * 2.0 - 1.0, 0.0, 1.0);
}

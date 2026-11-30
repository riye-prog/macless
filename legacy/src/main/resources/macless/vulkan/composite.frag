#version 450

layout(location = 0) in vec2 uv;
layout(location = 1) in vec2 local;
layout(location = 0) out vec4 outputColor;

layout(set = 0, binding = 0, std140) uniform Quad {
    vec4 source;
    vec4 destination;
    vec4 key;
    vec4 effects;
    vec4 dimensions;
} quad;
layout(set = 0, binding = 2) uniform sampler2D sourceTexture;

void main() {
    uint flags = uint(quad.effects.x);
    if ((flags & 8u) != 0u) {
        outputColor = vec4(quad.key.rgb, quad.effects.w);
        return;
    }
    if ((flags & 32u) != 0u) {
        float y = quad.destination.y + local.y * quad.destination.w;
        outputColor = vec4(mix(quad.source.rgb, quad.key.rgb, y), 1.0);
        return;
    }

    vec2 sampleUv = uv;
    vec4 color;
    if ((flags & 64u) != 0u) {
        ivec2 size = textureSize(sourceTexture, 0);
        ivec2 pixel = clamp(ivec2(floor(sampleUv * vec2(size))), ivec2(0), size - 1);
        color = texelFetch(sourceTexture, pixel, 0);
    } else {
        color = texture(sourceTexture, sampleUv);
    }

    if ((flags & 512u) != 0u) color.a = 1.0;
    if ((flags & 128u) != 0u) {
        float edge = 1e10;
        if (quad.source.x < 0.000001) edge = min(edge, local.x * quad.dimensions.x);
        if (quad.source.x + quad.source.z > 0.999999) edge = min(edge, (1.0 - local.x) * quad.dimensions.x);
        if (quad.source.y < 0.000001) edge = min(edge, local.y * quad.dimensions.y);
        if (quad.source.y + quad.source.w > 0.999999) edge = min(edge, (1.0 - local.y) * quad.dimensions.y);
        if (edge < quad.effects.y) {
            outputColor = vec4(quad.key.rgb, 1.0);
            return;
        }
    }

    float distanceToKey = distance(color.rgb, quad.key.rgb);
    float foreground = smoothstep(quad.effects.y, quad.effects.y + 0.03, distanceToKey);
    if ((flags & 4u) != 0u) {
        foreground = 1.0 - smoothstep(quad.effects.y, quad.effects.y + 0.005, distanceToKey);
        color.a *= foreground;
        if ((flags & 256u) != 0u) color.rgb = vec3(1.0);
    } else if ((flags & 1u) != 0u) {
        color.a *= foreground;
    }
    if ((flags & 2u) != 0u && foreground > 0.5) {
        color.rgb = 0.55 + 0.45 * cos(6.283185 * (quad.effects.z * 0.18 + local.x + vec3(0.0, 0.3333, 0.6667)));
    }

    color.a *= quad.effects.w;
    outputColor = color;
}

#include <metal_stdlib>
using namespace metal;

constant uint topDownTexture = 16;
constant uint flipForPresentation = 1024;

struct QuadData { float4 source; float4 destination; float4 key; float4 effects; float4 dimensions; };
struct QuadInput { float3 position [[attribute(0)]]; };
struct QuadOutput { float4 position [[position]]; float2 uv; float2 local; };

vertex QuadOutput quad_vertex(QuadInput input [[stage_in]],constant QuadData& data [[buffer(1)]]) {
    float2 local=input.position.xy;
    float2 position=data.destination.xy+local*data.destination.zw;
    if (uint(data.effects.x) & flipForPresentation) position.y = 1.0 - position.y;
    return {float4(position*2.0-1.0,0,1),data.source.xy+local*data.source.zw,local};
}

fragment float4 composite_fragment(QuadOutput input [[stage_in]],constant QuadData& data [[buffer(1)]],texture2d<float> source [[texture(0)]]) {
    uint flags=uint(data.effects.x);
    if(flags&8)return float4(data.key.rgb,data.effects.w);
    if(flags&32)return float4(mix(data.source.rgb,data.key.rgb,data.destination.y+input.local.y*data.destination.w),1);
    constexpr sampler linearSampler(coord::normalized,address::clamp_to_edge,filter::linear);
    constexpr sampler nearestSampler(coord::normalized,address::clamp_to_edge,filter::nearest);
    float2 uv=input.uv;
    if (flags & topDownTexture) uv.y = 1.0 - uv.y;
    float4 color=(flags&64)?source.sample(nearestSampler,uv):source.sample(linearSampler,uv);
    if(flags&512)color.a=1;
    if(flags&128){
        float edge=1e10;
        if(data.source.x<0.000001)edge=min(edge,input.local.x*data.dimensions.x);
        if(data.source.x+data.source.z>0.999999)edge=min(edge,(1-input.local.x)*data.dimensions.x);
        if(data.source.y<0.000001)edge=min(edge,input.local.y*data.dimensions.y);
        if(data.source.y+data.source.w>0.999999)edge=min(edge,(1-input.local.y)*data.dimensions.y);
        if(edge<data.effects.y)return float4(data.key.rgb,1);
    }
    float difference=distance(color.rgb,data.key.rgb);
    float foreground=smoothstep(data.effects.y,data.effects.y+0.03,difference);
    if(flags&4){foreground=1-smoothstep(data.effects.y,data.effects.y+0.005,difference);color.a*=foreground;if(flags&256)color.rgb=1;}
    else if(flags&1)color.a*=foreground;
    if((flags&2)&&foreground>0.5)color.rgb=0.55+0.45*cos(6.283185*(data.effects.z*0.18+input.local.x+float3(0,0.3333,0.6667)));
    color.a*=data.effects.w;
    return color;
}

float3 decode(float3 value){return select(value/12.92,pow((value+0.055)/1.055,float3(2.4)),value>0.04045);}
float3 encode(float3 value){value=max(value,0.0);return select(value*12.92,1.055*pow(value,float3(1.0/2.4))-0.055,value>0.0031308);}

struct UiVertex { packed_float3 position; packed_float2 uv; uint color; };
struct UiData { float4 display; float4 clip; };
struct UiOutput { float4 position [[position]]; float2 uv; float4 color; };

vertex UiOutput ui_vertex(const device UiVertex* vertices [[buffer(0)]],constant UiData& data [[buffer(1)]],uint index [[vertex_id]]) {
    UiVertex input=vertices[index];
    float2 local=(float2(input.position.xy)-data.display.zw)/data.display.xy;
    uint color=input.color;
    return {float4(local.x*2-1,1-local.y*2,0,1),float2(input.uv),float4(color&255,(color>>8)&255,(color>>16)&255,color>>24)/255.0};
}

fragment float4 ui_fragment(UiOutput input [[stage_in]],constant UiData& data [[buffer(1)]],texture2d<float> source [[texture(0)]]) {
    float2 pixel=input.position.xy+data.display.zw;
    if(any(pixel<data.clip.xy)||any(pixel>=data.clip.zw))discard_fragment();
    constexpr sampler bilinear(coord::normalized,address::clamp_to_edge,filter::linear);
    float4 value=source.sample(bilinear,input.uv);
    return float4(decode(value.rgb)*decode(input.color.rgb),value.a*input.color.a);
}

fragment float4 resolve_fragment(QuadOutput input [[stage_in]],texture2d<float> scene [[texture(0)]],texture2d<float> ui [[texture(1)]]) {
    constexpr sampler linearSampler(coord::normalized,address::clamp_to_edge,filter::linear);
    float4 color=scene.sample(linearSampler,float2(input.uv.x,1-input.uv.y));
    float4 overlay=ui.sample(linearSampler,float2(input.local.x,1-input.local.y));
    return float4(encode(overlay.rgb+decode(color.rgb)*(1-overlay.a)),overlay.a+color.a*(1-overlay.a));
}

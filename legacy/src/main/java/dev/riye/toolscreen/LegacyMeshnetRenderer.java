package dev.riye.toolscreen;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.lwjgl.system.MemoryUtil;

final class LegacyMeshnetRenderer implements AutoCloseable {
    private static final int[] ONE_TEXTURE={0};
    private static final int[] TWO_TEXTURES={0,1};
    private static final int QUAD_STRIDE=12;
    private static final int UI_STRIDE=24;
    private static final int DRAW_STATE=640;
    private static final int TEXTURE_STATE=768;
    private static final int TOP_DOWN_TEXTURE = 16;
    private static final int FORCE_OPAQUE = 512;
    private static final int FLIP_FOR_PRESENTATION = 1024;
    private static LegacyMeshnetRenderer renderer;
    private final LegacyMeshnet.Api metal;
    private final ByteBuffer state=buffer(1024);
    private final ByteBuffer quad=buffer(6*QUAD_STRIDE);
    private final ByteBuffer quadData=buffer(80);
    private final ByteBuffer uiData=buffer(32);
    private final Target display=new Target(),presentation=new Target(),preview=new Target(),frozen=new Target(),ui=new Target();
    private int compositeEffect,uiEffect,resolveEffect,font;
    private long fontRevision=-1;
    private boolean previewFrozen;
    private ByteBuffer vertices;

    LegacyMeshnetRenderer(LegacyMeshnet.Api metal){
        this.metal=metal;
        for(float value:new float[]{0,0,0,1,0,0,0,1,0,0,1,0,1,0,0,1,1,0})quad.putFloat(value);
        quad.flip();
        try {
            compositeEffect = metal.id();
            uiEffect = metal.id();
            resolveEffect = metal.id();
            if (metal.vulkan) {
                byte[] quadShader = readShader("vulkan/quad.vert.spv");
                metal.vulkanEffect(compositeEffect, quadShader, readShader("vulkan/composite.frag.spv"));
                metal.vulkanEffect(uiEffect, readShader("vulkan/ui.vert.spv"), readShader("vulkan/ui.frag.spv"));
                metal.vulkanEffect(resolveEffect, quadShader, readShader("vulkan/resolve.frag.spv"));
            } else {
                String source = new String(readShader("meshnet.metal"), StandardCharsets.UTF_8);
                metal.metalEffect(compositeEffect, source, "quad_vertex", "composite_fragment");
                metal.metalEffect(uiEffect, source, "ui_vertex", "ui_fragment");
                metal.metalEffect(resolveEffect, source, "quad_vertex", "resolve_fragment");
            }
        } catch (IOException failure) {
            close();
            throw new IllegalStateException(failure);
        }
        catch(RuntimeException|Error failure){close();throw failure;}
    }

    private static byte[] readShader(String resource) throws IOException {
        try (var input = LegacyMeshnetRenderer.class.getResourceAsStream("/macless/" + resource)) {
            if (input == null) throw new IOException("Missing Macscreen shader " + resource);
            return input.readAllBytes();
        }
    }

    private static ByteBuffer buffer(int size){return ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder());}
    static LegacyMeshnetRenderer instance(){if(renderer==null)renderer=new LegacyMeshnetRenderer(LegacyMeshnet.api());return renderer;}
    void renderFrame(int source,int sourceWidth,int sourceHeight,int width,int height,int outputWidth,int outputHeight,boolean suspended,byte[] packet){
        if(width<1||height<1||outputWidth<1||outputHeight<1)return;
        compose(display,source,sourceWidth,sourceHeight,width,height,0,suspended);
        if(metal.canPresentTarget()){
            Target completed=drawUi(packet,source,sourceWidth,sourceHeight,width,height,presentation,width,height);
            metal.presentTarget(completed.id);
        }else{
            copy(display.texture,0,outputWidth,outputHeight);
            drawUi(packet,source,sourceWidth,sourceHeight,width,height,null,outputWidth,outputHeight);
        }
    }

    void freeze(int source,int width,int height){
        if(width<1||height<1)return;
        frozen.ensure(width,height);
        copy(source,frozen.id,width,height);
        previewFrozen=true;
    }
    static void releasePreview(){if(renderer!=null)renderer.previewFrozen=false;}
    static void shutdown(){if(renderer!=null){renderer.close();renderer=null;}}

    private void font(){
        long revision=NativeBridge.fontRevision();
        if(font!=0&&fontRevision==revision)return;
        byte[] atlas=NativeBridge.fontAtlas();
        ByteBuffer header=ByteBuffer.wrap(atlas).order(ByteOrder.nativeOrder());
        int width=header.getInt(),height=header.getInt();
        if(width<1||height<1||width>16384||height>16384||atlas.length!=8L+width*height*4L)throw new IllegalStateException("Invalid Macscreen font atlas");
        ByteBuffer pixels=MemoryUtil.memAlloc(atlas.length-8);
        try{
            pixels.put(atlas,8,atlas.length-8).flip();
            if(font==0)font=metal.id();
            metal.texture(font,width,height);
            metal.upload(font,width,height,pixels);
            fontRevision=revision;
        }finally{LegacyMemory.free(pixels);}
    }

    private void pipeline(int target,int width,int height,int stride,int effect,int firstTexture,int secondTexture,boolean blend){
        put(0,target);
        put(1,blend?1:0);
        put(2,770);put(3,771);put(4,1);put(5,771);put(6,32774);
        put(11,15);
        put(22,width);put(23,height);put(24,stride);put(26,effect);
        state.putInt(TEXTURE_STATE,firstTexture);
        state.putInt(TEXTURE_STATE+4,secondTexture);
    }
    private void put(int field,int value){state.putInt(DRAW_STATE+field*4,value);}
    private void drawQuad(int effect,int target,int width,int height,int source,int overlay,boolean blend){
        pipeline(target,width,height,QUAD_STRIDE,effect,source,overlay,blend);
        metal.effectData(effect,quadData,effect==resolveEffect?TWO_TEXTURES:ONE_TEXTURE);
        metal.draw(quad,6,state);
    }
    private void rect(float sx,float sy,float sw,float sh,float dx,float dy,float dw,float dh,int flags){
        quadData.clear();
        quadData.putFloat(sx).putFloat(sy).putFloat(sw).putFloat(sh);
        quadData.putFloat(dx).putFloat(dy).putFloat(dw).putFloat(dh);
        for(int i=0;i<4;i++)quadData.putFloat(0);
        quadData.putFloat(flags).putFloat(0).putFloat(0).putFloat(1);
        for(int i=0;i<4;i++)quadData.putFloat(0);
        quadData.flip();
    }
    void copy(int texture,int target,int width,int height){
        if(width<1||height<1)return;
        int flags = TOP_DOWN_TEXTURE | FORCE_OPAQUE;
        if (target == 0 && !metal.vulkan) flags |= FLIP_FOR_PRESENTATION;
        rect(0,0,1,1,0,0,1,1,flags);
        drawQuad(compositeEffect,target,width,height,texture,0,false);
    }
    private void compose(Target target,int source,int sourceWidth,int sourceHeight,int width,int height,int route,boolean suspended){
        target.ensure(width,height);
        double[] settings=NativeBridge.snapshot();
        boolean background=((int)settings[133]&(1<<route))!=0;
        metal.clear(target.id,background?(float)settings[8]:0,background?(float)settings[9]:0,background?(float)settings[10]:0,1);
        float[] plan=NativeBridge.planForOutput(width,height,sourceWidth,sourceHeight,suspended,System.nanoTime()/1e9,route);
        for(int offset=0;offset+20<=plan.length;offset+=20){
            int id=(int)plan[offset+19];
            int texture=id==0?source:LegacyAssets.texture(id);
            int flags=(int)plan[offset+12];
            if(texture==0&&(flags&40)==0)continue;
            quadData.clear();
            for(int i=0;i<20;i++)quadData.putFloat(plan[offset+i]);
            quadData.flip();
            drawQuad(compositeEffect,target.id,width,height,texture,0,true);
        }
    }
    private Target drawUi(byte[] packet,int source,int sourceWidth,int sourceHeight,int width,int height,Target output,int outputWidth,int outputHeight){
        if(packet==null||packet.length<8)return display;
        ByteBuffer data=ByteBuffer.wrap(packet).order(ByteOrder.nativeOrder());
        int count=data.getInt(),commands=data.getInt();
        if(count<=0||count>1_000_000||commands<0||packet.length!=8L+count*24L+commands*32L)return display;
        UiRegion region=UiRegion.from(data,count,width,height);
        if(region.width()==0||region.height()==0)return display;
        int start=8+count*UI_STRIDE;
        int route=-1;
        for(int i=0;i<commands;i++){
            int texture=data.getInt(start+i*32+24);
            if(texture==3||texture==4)route=texture-3;
        }
        if(route>=0){
            int texture=previewFrozen?frozen.texture:source;
            int sw=previewFrozen?frozen.width:sourceWidth,sh=previewFrozen?frozen.height:sourceHeight;
            compose(preview,texture,sw,sh,width,height,route,false);
        }
        font();
        ui.ensure(region.width(),region.height());
        metal.clear(ui.id,0,0,0,0);
        int bytes=count*UI_STRIDE;
        if(vertices==null||vertices.capacity()<bytes){
            if(vertices!=null)LegacyMemory.free(vertices);
            vertices=MemoryUtil.memAlloc(Integer.highestOneBit(bytes-1)<<1);
        }
        vertices.clear();vertices.put(packet,8,bytes).flip();
        data.position(start);
        for(int i=0;i<commands;i++){
            int first=data.getInt(),length=data.getInt();
            float x=data.getFloat(),y=data.getFloat(),w=data.getFloat(),h=data.getFloat();
            int id=data.getInt();data.getInt();
            if(first<0||length<=0||length>count-first||!Float.isFinite(x)||!Float.isFinite(y)||!Float.isFinite(w)||!Float.isFinite(h))continue;
            int texture=id==1?font:id==2?frozen.texture:id==3||id==4?preview.texture:LegacyAssets.texture(id);
            if(texture==0)continue;
            drawUiBatch(vertices.slice(first*UI_STRIDE,length*UI_STRIDE),length,region,x,y,w,h,texture);
        }
        float x=(float)region.left()/width,w=(float)region.width()/width,h=(float)region.height()/height;
        float y=metal.vulkan ? (float)region.top()/height : 1-(float)region.bottom()/height;
        int target=0;
        if(output!=null){
            output.ensure(outputWidth,outputHeight);
            target=output.id;
            copy(display.texture,target,outputWidth,outputHeight);
        }
        rect(x,y,w,h,x,y,w,h,metal.vulkan ? 0 : FLIP_FOR_PRESENTATION);
        drawQuad(resolveEffect,target,outputWidth,outputHeight,display.texture,ui.texture,false);
        return output;
    }

    private void drawUiBatch(ByteBuffer batch,int count,UiRegion region,float x,float y,float w,float h,int texture){
        float left=Math.max(region.left(),(float)Math.floor(x)),top=Math.max(region.top(),(float)Math.floor(y));
        float right=Math.min(region.left()+region.width(),(float)Math.ceil(x+w)),bottom=Math.min(region.bottom(),(float)Math.ceil(y+h));
        if(right<=left||bottom<=top)return;
        uiData.clear();
        uiData.putFloat(region.width()).putFloat(region.height()).putFloat(region.left()).putFloat(region.top());
        uiData.putFloat(left).putFloat(top).putFloat(right).putFloat(bottom).flip();
        pipeline(ui.id,region.width(),region.height(),UI_STRIDE,uiEffect,texture,0,true);
        metal.effectData(uiEffect,uiData,ONE_TEXTURE);
        metal.draw(batch,count,state);
    }

    public void close(){
        display.close();presentation.close();preview.close();frozen.close();ui.close();
        metal.deleteTexture(font);font=0;
        metal.deleteEffect(compositeEffect);metal.deleteEffect(uiEffect);metal.deleteEffect(resolveEffect);
        compositeEffect=uiEffect=resolveEffect=0;
        if(vertices!=null){LegacyMemory.free(vertices);vertices=null;}
    }
    private final class Target {
        int id,texture,width,height;
        void ensure(int w,int h){
            if(texture!=0&&width==w&&height==h)return;
            if(id==0){id=metal.id();texture=metal.id();}
            metal.texture(texture,w,h);
            metal.attach(id,texture);
            width=w;height=h;
        }
        void close(){metal.deleteTarget(id);metal.deleteTexture(texture);id=texture=0;}
    }
}

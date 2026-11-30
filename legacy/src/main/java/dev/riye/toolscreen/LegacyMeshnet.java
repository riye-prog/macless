package dev.riye.toolscreen;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.function.IntSupplier;
import net.fabricmc.loader.api.FabricLoader;
import org.lwjgl.system.MemoryUtil;

public final class LegacyMeshnet {
    private static final String METAL_MOD = "mcopt-metal";
    private static final String VULKAN_MOD = "meshnet-vulkan";
    private static final String METAL_VERSION = "0.4.0-direct-metal.2+1.16.1";
    private static final String NATIVE="mcopt.legacy.DirectNative";
    private static final class Detection {
        private static final String MOD = findMod();
        private static final Class<?> TYPE=findType();
        private static final Method ACTIVE=findMethod("active");
        private static final Method RENDERER=findMethod("renderer");
    }
    private static Api api;

    private LegacyMeshnet(){}
    private static String findMod() {
        FabricLoader loader = FabricLoader.getInstance();
        if (loader.isModLoaded(VULKAN_MOD)) return VULKAN_MOD;
        if (loader.isModLoaded(METAL_MOD)) return METAL_MOD;
        return null;
    }

    private static Class<?> findType(){
        if (Detection.MOD == null) return null;
        String backend = VULKAN_MOD.equals(Detection.MOD) ? "mcopt.legacy.DirectVulkan" : "mcopt.legacy.DirectMetal";
        try{return Class.forName(backend,false,LegacyMeshnet.class.getClassLoader());}
        catch(ClassNotFoundException ignored){return null;}
    }
    private static Method findMethod(String name){
        if(Detection.TYPE==null)return null;
        try{return Detection.TYPE.getMethod(name);}
        catch(NoSuchMethodException ignored){return null;}
    }
    public static boolean active(){return Detection.ACTIVE!=null&&Boolean.TRUE.equals(call(Detection.ACTIVE));}
    public static String renderer() {
        if (!active()) return null;
        return Detection.RENDERER == null ? "Meshnet direct " + backendName() : (String) call(Detection.RENDERER);
    }

    static String backendName() {
        if (!active()) return "OpenGL";
        return VULKAN_MOD.equals(Detection.MOD) ? "Vulkan" : "Metal";
    }
    static Api api(){
        if(api!=null)return api;
        boolean vulkan = VULKAN_MOD.equals(Detection.MOD);
        if (!vulkan) {
            String version = FabricLoader.getInstance().getModContainer(METAL_MOD).orElseThrow().getMetadata().getVersion().getFriendlyString();
            if (!METAL_VERSION.equals(version)) throw new IllegalStateException("Macscreen requires Meshnet " + METAL_VERSION + " for direct Metal");
        }
        try {
            Class<?> type = Detection.TYPE;
            String backend = vulkan ? "Vulkan" : "Metal";
            if (!Boolean.TRUE.equals(call(type.getMethod("ready")))) throw new IllegalStateException("Meshnet direct " + backend + " is not initialized");
            Method nextId = type.getMethod("id");
            return api = new Api(Class.forName(NATIVE), () -> (Integer) call(nextId), vulkan);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot access Meshnet direct renderer", error);
        }
    }
    private static Object call(Method method,Object... args){
        try{return method.invoke(null,args);}
        catch(InvocationTargetException failure){
            Throwable cause=failure.getCause();
            if(cause instanceof RuntimeException runtime)throw runtime;
            if(cause instanceof Error error)throw error;
            throw new IllegalStateException(cause);
        }catch(IllegalAccessException failure){throw new IllegalStateException(failure);}
    }

    static final class Api {
        private final IntSupplier nextId;
        private final Method texture,parameter,upload,attach,clear,draw,effect,effectData,deleteTexture,deleteTarget,deleteEffect,readPixels;
        private final Method presentTarget;
        final boolean vulkan;

        Api(Class<?> type, IntSupplier nextId, boolean vulkan) throws ReflectiveOperationException {
            this.nextId = nextId;
            this.vulkan = vulkan;
            presentTarget = vulkan ? findPresentTarget(type) : null;
            texture=type.getMethod("texture",int.class,int.class,int.class,boolean.class);
            parameter=type.getMethod("textureParameter",int.class,int.class,int.class);
            upload=type.getMethod("uploadTexture",int.class,int.class,int.class,int.class,int.class,int.class,int.class,int.class,int.class,long.class);
            attach=type.getMethod("attach",int.class,int.class,int.class);
            clear=type.getMethod("clear",int.class,int.class,float.class,float.class,float.class,float.class,double.class);
            draw=type.getMethod("draw",ByteBuffer.class,int.class,int.class,int.class,int.class,ByteBuffer.class);
            effect = vulkan ? type.getMethod("effect", int.class, byte[].class, byte[].class)
                : type.getMethod("effect", int.class, String.class, String.class, String.class, String.class);
            effectData=type.getMethod("effectData",int.class,ByteBuffer.class,int[].class);
            deleteTexture=type.getMethod("deleteTexture",int.class);
            deleteTarget=type.getMethod("deleteTarget",int.class);
            deleteEffect=type.getMethod("deleteEffect",int.class);
            readPixels=type.getMethod("readPixels",int.class,int.class,int.class,int.class,int.class,int.class,int.class,long.class);
        }
        private static Method findPresentTarget(Class<?> type) {
            try { return type.getMethod("presentTarget", int.class); }
            catch (NoSuchMethodException unavailable) { return null; }
        }
        boolean canPresentTarget(){return presentTarget!=null;}
        void presentTarget(int target){call(presentTarget,target);}
        int id(){return nextId.getAsInt();}
        void texture(int id,int width,int height){call(texture,id,width,height,false);parameter(id,10242,33071);parameter(id,10243,33071);filter(id,false);}
        void parameter(int id,int key,int value){call(parameter,id,key,value);}
        void filter(int id,boolean nearest){int value=nearest?9728:9729;parameter(id,10241,value);parameter(id,10240,value);}
        void upload(int id,int width,int height,ByteBuffer pixels){call(upload,id,0,0,0,width,height,width*4,6408,5121,MemoryUtil.memAddress(pixels));}
        void attach(int target,int texture){call(attach,target,36064,texture);}
        void clear(int target,float r,float g,float b,float a){call(clear,target,16384,r,g,b,a,1.0);}
        void draw(ByteBuffer vertices,int count,ByteBuffer state){call(draw,vertices,0,count,4,0,state);}
        void metalEffect(int id, String source, String vertex, String fragment) {
            call(effect, id, source, source, vertex, fragment);
        }

        void vulkanEffect(int id, byte[] vertex, byte[] fragment) {
            call(effect, id, vertex, fragment);
        }
        void effectData(int id,ByteBuffer data,int[] units){call(effectData,id,data,units);}
        void deleteTexture(int id){if(id!=0)call(deleteTexture,id);}
        void deleteTarget(int id){if(id!=0)call(deleteTarget,id);}
        void deleteEffect(int id){if(id!=0)call(deleteEffect,id);}
        void read(int target,int width,int height,ByteBuffer pixels){call(readPixels,target,0,0,width,height,6408,5121,MemoryUtil.memAddress(pixels));}
    }
}

package dev.riye.toolscreen.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.riye.toolscreen.MenuCursorPosition;
import dev.riye.toolscreen.ToolscreenScreen;
import org.lwjgl.sdl.SDLMouse;
import org.lwjgl.system.MemoryStack;
import dev.riye.toolscreen.BoatEyeMouse;
import dev.riye.toolscreen.NativeBridge;
import dev.riye.toolscreen.Toolscreen;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MouseHandler.class)
public abstract class MouseSensitivityMixin {
    @Unique private MenuCursorPosition macscreenFreeCursor;

    @Inject(method="grabMouse",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/platform/InputConstants;grabMouse(Lcom/mojang/blaze3d/platform/Window;DD)V"))
    private void macscreenRememberCursor(CallbackInfo callback) {
        macscreenFreeCursor=null;
        if(!Toolscreen.ready||!NativeBridge.preserveMenuCursor())return;
        long window=net.minecraft.client.Minecraft.getInstance().getWindow().handle();
        try(var stack=MemoryStack.stackPush()){
            var x=stack.mallocFloat(1);
            var y=stack.mallocFloat(1);
            SDLMouse.SDL_GetMouseState(x,y);
            macscreenFreeCursor=new MenuCursorPosition(window,x.get(0),y.get(0));
        }
    }

    @Redirect(method="releaseMouse",at=@At(value="INVOKE",target="Lcom/mojang/blaze3d/platform/InputConstants;releaseMouse(Lcom/mojang/blaze3d/platform/Window;DD)V"))
    private void macscreenReleaseCursor(Window window,double x,double y) {
        var game=net.minecraft.client.Minecraft.getInstance();
        var saved=macscreenFreeCursor;
        macscreenFreeCursor=null;
        if(saved==null||saved.window()!=window.handle()||!(game.gui.screen() instanceof ToolscreenScreen)||!Toolscreen.ready||!NativeBridge.preserveMenuCursor()){
            InputConstants.releaseMouse(window,x,y);
            return;
        }
        xpos=saved.windowX(window.getScreenWidth());
        ypos=saved.windowY(window.getScreenHeight());
        if(!SDLMouse.SDL_SetWindowRelativeMouseMode(window.handle(),false)){
            InputConstants.releaseMouse(window,xpos,ypos);
            return;
        }
        try(var stack=MemoryStack.stackPush()){
            var currentX=stack.mallocFloat(1);
            var currentY=stack.mallocFloat(1);
            SDLMouse.SDL_GetMouseState(currentX,currentY);
            if(Math.abs(currentX.get(0)-xpos)>.5||Math.abs(currentY.get(0)-ypos)>.5)SDLMouse.SDL_WarpMouseInWindow(window.handle(),(float)xpos,(float)ypos);
        }
    }

    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Shadow private double xpos;
    @Shadow private double ypos;
    @Unique private final BoatEyeMouse toolscreenMouse=new BoatEyeMouse();
    @Unique private boolean toolscreenPrecision;

    @Inject(method="turnPlayer",at=@At("HEAD"))
    private void toolscreenPrepareMouse(double delta,CallbackInfo callback){
        toolscreenPrecision=false;
        var game=net.minecraft.client.Minecraft.getInstance();
        if(!Toolscreen.ready||Toolscreen.suspended()||game.gui.screen()!=null){toolscreenMouse.reset();return;}
        double sensitivity=game.options.sensitivity().get();NativeBridge.runtimeContext(true,sensitivity);
        double[] state=NativeBridge.snapshot();
        boolean precision=state[128]>.5&&state[145]>.5;
        double multiplier=NativeBridge.sensitivity()[0];
        if(precision&&game.options.getCameraType().isFirstPerson()&&game.player.isScoping())multiplier/=8;
        var motion=toolscreenMouse.prepare(sensitivity,multiplier,accumulatedDX,accumulatedDY,precision,(int)state[0]==3);
        toolscreenPrecision=motion.precision();accumulatedDX=motion.x();accumulatedDY=motion.y();
    }

    @Redirect(method="turnPlayer",at=@At(value="INVOKE",target="Lnet/minecraft/client/OptionInstance;get()Ljava/lang/Object;",ordinal=0))
    private Object toolscreenCameraSensitivity(OptionInstance<?> option){return toolscreenPrecision?BoatEyeMouse.GODSENS:option.get();}

    @Redirect(method="turnPlayer",at=@At(value="FIELD",target="Lnet/minecraft/client/Options;smoothCamera:Z"))
    private boolean toolscreenSmoothCamera(Options options){return !toolscreenPrecision&&options.smoothCamera;}

    @Redirect(method="turnPlayer",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;isScoping()Z"))
    private boolean toolscreenScoping(LocalPlayer player){return !toolscreenPrecision&&player.isScoping();}

    @Inject(method="getScaledXPos(Lcom/mojang/blaze3d/platform/Window;D)D",at=@At("HEAD"),cancellable=true)
    private static void toolscreenMenuDeltaX(Window window,double value,CallbackInfoReturnable<Double> callback){var menu=Toolscreen.menuCoordinates();if(menu!=null)callback.setReturnValue(menu.deltaX(value*window.getGuiScaledWidth()/window.getScreenWidth()));}

    @Inject(method="getScaledYPos(Lcom/mojang/blaze3d/platform/Window;D)D",at=@At("HEAD"),cancellable=true)
    private static void toolscreenMenuDeltaY(Window window,double value,CallbackInfoReturnable<Double> callback){var menu=Toolscreen.menuCoordinates();if(menu!=null)callback.setReturnValue(menu.deltaY(value*window.getGuiScaledHeight()/window.getScreenHeight()));}

    @Inject(method="getScaledXPos(Lcom/mojang/blaze3d/platform/Window;)D",at=@At("HEAD"),cancellable=true)
    private void toolscreenMenuX(Window window,CallbackInfoReturnable<Double> callback){var menu=Toolscreen.menuCoordinates();if(menu!=null)callback.setReturnValue(menu.rawX(xpos,window.getScreenWidth()));}

    @Inject(method="getScaledYPos(Lcom/mojang/blaze3d/platform/Window;)D",at=@At("HEAD"),cancellable=true)
    private void toolscreenMenuY(Window window,CallbackInfoReturnable<Double> callback){var menu=Toolscreen.menuCoordinates();if(menu!=null)callback.setReturnValue(menu.rawY(ypos,window.getScreenHeight()));}
}

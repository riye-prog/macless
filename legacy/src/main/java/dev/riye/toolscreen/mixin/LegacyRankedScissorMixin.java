package dev.riye.toolscreen.mixin;

import dev.riye.toolscreen.LegacyMeshnet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets="com.mcsrranked.queui.utils.RenderSystemUtils",remap=false)
abstract class LegacyRankedScissorMixin {
    @Inject(method={"enableScissor(IIII)V","disableScissor()V"},at=@At("HEAD"),cancellable=true,require=0)
    private static void macless$skipOpenGl(CallbackInfo callback){if(LegacyMeshnet.active())callback.cancel();}
}

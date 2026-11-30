package dev.riye.toolscreen.mixin;

import dev.riye.toolscreen.LegacyMeshnet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="me.contaria.seedqueue.debug.SeedQueueSystemInfo",remap=false)
abstract class LegacySeedQueueGpuMixin {
    @Inject(method="getGpuInfo()Ljava/lang/String;",at=@At("HEAD"),cancellable=true,require=0)
    private static void macless$metalGpuInfo(CallbackInfoReturnable<String> callback){
        String renderer=LegacyMeshnet.renderer();
        if(renderer!=null)callback.setReturnValue(renderer);
    }
}

package dev.riye.toolscreen.mixin;

import dev.riye.toolscreen.GameplayRebinds;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin {
    @Inject(method="releaseAll",at=@At("TAIL"))
    private static void macscreenReleaseBindings(CallbackInfo callback) {
        GameplayRebinds.reset();
    }
}

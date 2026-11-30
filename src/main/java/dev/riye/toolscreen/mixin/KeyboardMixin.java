package dev.riye.toolscreen.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.riye.toolscreen.GameplayRebinds;
import dev.riye.toolscreen.Toolscreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class KeyboardMixin {
    @Unique private boolean toolscreenForwarding;

    @Inject(method="keyPress",at=@At("HEAD"),cancellable=true)
    private void toolscreenKeys(long window, int action, KeyEvent event, CallbackInfo callback) {
        if (toolscreenForwarding || !Toolscreen.ready) return;
        var game = Minecraft.getInstance();
        if (window != 0 && window != game.getWindow().handle()) return;
        int hid = event.key();
        int flags = event.modifiers();
        boolean gameplay = game.isWindowActive() && game.gui.screen() == null && game.gui.overlay() == null && !Toolscreen.suspended();
        boolean shortcut = Toolscreen.hotkey(hid, flags, action);
        var output = GameplayRebinds.route(hid, event.keycode(), action, flags, gameplay, shortcut, held -> {
            var released = new KeyEvent(held.scan(), held.code(), flags);
            KeyMapping.set(InputConstants.getKey(released), false);
        });
        if (output == null) return;
        callback.cancel();
        if (output == GameplayRebinds.CONSUME) return;
        toolscreenForwarding = true;
        try {
            var eventToSend = new KeyEvent(output.scan(), output.code(), flags);
            ((KeyboardHandler)(Object)this).keyPress(window, action, eventToSend);
        } finally {
            toolscreenForwarding = false;
        }
    }
}

package dev.riye.toolscreen.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.riye.toolscreen.GameplayRebinds;
import dev.riye.toolscreen.Toolscreen;
import dev.riye.toolscreen.LegacyKeys;
import dev.riye.toolscreen.PhysicalKeys;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class LegacyKeyboardMixin {
    @Unique private boolean toolscreenForwarding;

    @Unique
    private static int macscreenScan(int hid, int key) {
        return key < 0 ? PhysicalKeys.macScan(hid) : GLFW.glfwGetKeyScancode(key);
    }

    @Inject(method="keyPress",at=@At("HEAD"),cancellable=true)
    private void toolscreenKeys(long window, int key, int scan, int action, int modifiers, CallbackInfo callback) {
        if (toolscreenForwarding || !Toolscreen.ready) return;
        var game = Minecraft.getInstance();
        if (window != game.getWindow().getWindow()) return;
        int hid = PhysicalKeys.fromGlfw(key, scan);
        int flags = LegacyKeys.modifiers(window, modifiers);
        boolean gameplay = game.isWindowActive() && game.screen == null && game.getOverlay() == null && !Toolscreen.suspended();
        boolean shortcut = Toolscreen.hotkey(hid, flags, action);
        var output = GameplayRebinds.route(hid, PhysicalKeys.sdlCode(hid), action, flags, gameplay, shortcut, held -> {
            int target = PhysicalKeys.glfwCode(held.scan());
            KeyMapping.set(InputConstants.getKey(target, macscreenScan(held.scan(), target)), false);
        });
        if (output == null) return;
        callback.cancel();
        if (output == GameplayRebinds.CONSUME) return;
        toolscreenForwarding = true;
        try {
            int target = PhysicalKeys.glfwCode(output.scan());
            ((KeyboardHandler)(Object)this).keyPress(window, target, macscreenScan(output.scan(), target), action, modifiers);
        } finally {
            toolscreenForwarding = false;
        }
    }
}

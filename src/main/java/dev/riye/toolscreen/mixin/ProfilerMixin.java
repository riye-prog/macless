package dev.riye.toolscreen.mixin;

import dev.riye.toolscreen.NativeBridge;
import dev.riye.toolscreen.ProfilerSnapshot;
import dev.riye.toolscreen.Toolscreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.debugchart.ProfilerPieChart;
import net.minecraft.util.profiling.ProfileResults;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ProfilerPieChart.class)
public abstract class ProfilerMixin {
    @Shadow private ProfileResults profilerPieChartResults;
    @Shadow private String profilerTreePath;
    @Unique private boolean toolscreenPublished;

    @Inject(method="setPieChartResults",at=@At("TAIL"))
    private void toolscreenResults(ProfileResults results,CallbackInfo callback){toolscreenPublish();}

    @Inject(method="profilerPieChartKeyPress",at=@At("TAIL"))
    private void toolscreenNavigation(int key,CallbackInfo callback){toolscreenPublish();}

    @Inject(method="extractRenderState",at=@At("HEAD"),cancellable=true)
    private void toolscreenHideVanilla(GuiGraphicsExtractor graphics,int width,int height,CallbackInfo callback){
        if(Toolscreen.ready&&!Toolscreen.failed&&NativeBridge.enabled())callback.cancel();
    }

    @Unique
    private void toolscreenPublish(){
        if(!Toolscreen.ready||Toolscreen.failed)return;
        if (profilerPieChartResults == null) {
            if (toolscreenPublished) ProfilerSnapshot.clear();
            toolscreenPublished = false;
            return;
        }
        ProfilerSnapshot.publish(profilerTreePath, profilerPieChartResults.getTimes(profilerTreePath));
        toolscreenPublished = true;
    }
}

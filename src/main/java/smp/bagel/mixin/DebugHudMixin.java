package smp.bagel.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.DebugHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import smp.bagel.BagelClient;

@Mixin(DebugHud.class)
public class DebugHudMixin {
    // F3 shows coordinates, so it is hidden while streaming
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void bagel$hide(DrawContext context, CallbackInfo ci) {
        if (BagelClient.streamer) ci.cancel();
    }
}

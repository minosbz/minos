package dev.bazaarscout.hud.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface AbstractContainerScreenAccessor {
   @Accessor("leftPos")
   int bazaarhud$getLeftPos();

   @Accessor("topPos")
   int bazaarhud$getTopPos();

   @Accessor("imageHeight")
   int bazaarhud$getImageHeight();
}

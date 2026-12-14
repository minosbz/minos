package dev.bazaarscout.hud;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

final class CountPill {
    private CountPill() {}

    private static final Identifier PILL = Identifier.fromNamespaceAndPath("bazaarhud", "textures/gui/order_count_pill.png");
    static final int H = 8;

    static int width(int textWidth) { return Math.max(H, textWidth + 4); }

    static void draw(GuiGraphicsExtractor g, int x, int y, int w) {
        int cap = H / 2;
        g.blit(RenderPipelines.GUI_TEXTURED, PILL, x, y, 0.0F, 0.0F, cap, H, 20, 40, 52, 40);
        if (w > 2 * cap) g.blit(RenderPipelines.GUI_TEXTURED, PILL, x + cap, y, 20.0F, 0.0F, w - 2 * cap, H, 12, 40, 52, 40);
        g.blit(RenderPipelines.GUI_TEXTURED, PILL, x + w - cap, y, 32.0F, 0.0F, cap, H, 20, 40, 52, 40);
    }
}

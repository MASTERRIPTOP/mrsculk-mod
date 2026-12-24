package mrsculk.client;

import mrsculk.Abilities;
import mrsculk.ClientState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

final class Hud {
    private static final int PANEL = 0xB0041218, EDGE = 0xFF0E4A52, TEAL = 0xFF29DFEB, DIM = 0xFF6FA3A8, RED = 0xFFFF5A5A;

    /** 0 full, 1 Core and souls only, 2 hidden. */
    static int mode;

    static void draw(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator() || mode == 2 || mc.getDebugOverlay().showDebugScreen()) return;
        ClientState.View v = ClientState.get(mc.player.getId());
        if (v == null) return;
        Font f = mc.font;
        int w = 112, h = mode == 1 ? 36 : 44 + Abilities.COUNT * 11, x = 4, y = 4;
        // Top left, and shrunk when the interface is large: the bottom 80 pixels belong to hotbar, hearts, food and chat.
        float k = Math.clamp((g.guiHeight() - 80f) / h, 0.45f, 1f);
        g.pose().pushMatrix();
        g.pose().scale(k, k);
        g.fill(x, y, x + w, y + h, PANEL);
        g.renderOutline(x, y, w, h, EDGE);

        float exposed = v.left(v.state.exposed());
        boolean open = exposed > 0;
        g.drawString(f, open ? Component.translatable("hud.mrsculk.exposed", String.format("%.0f", Math.ceil(exposed / 20)))
            : Component.translatable("hud.mrsculk.core"), x + 5, y + 5, open ? RED : TEAL);
        g.fill(x + 5, y + 15, x + w - 5, y + 19, 0xFF08262B);
        g.fill(x + 5, y + 15, x + 5 + Math.round((w - 10) * v.state.core()), y + 19, open && System.currentTimeMillis() / 200 % 2 == 0 ? RED : TEAL);
        g.drawString(f, Component.translatable("hud.mrsculk.souls", v.state.souls()), x + 5, y + 23, 0xFFE6FBFC);
        Component mass = Component.translatable("hud.mrsculk.mass", v.state.mass());
        g.drawString(f, mass, x + w - 5 - f.width(mass), y + 23, 0xFFE6FBFC);
        if (mode == 1) {
            g.pose().popMatrix();
            return;
        }
        g.fill(x + 5, y + 35, x + w - 5, y + 36, EDGE);

        for (int i = 0; i < Abilities.COUNT; i++) {
            int row = y + 40 + i * 11;
            float left = v.left(v.state.cooldown()[i]);
            if (left > 0) g.fill(x + 2, row - 1, x + 2 + Math.round((w - 4) * left / Abilities.COOLDOWN[i]), row + 9, 0x60188894);
            g.drawString(f, ClientInit.KEYS[i].getTranslatedKeyMessage(), x + 5, row, left > 0 ? DIM : TEAL);
            g.drawString(f, Component.translatable("key.mrsculk." + i), x + 26, row, left > 0 ? DIM : 0xFFE6FBFC);
        }
        g.pose().popMatrix();
    }

    private Hud() {}
}

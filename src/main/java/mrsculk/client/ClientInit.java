package mrsculk.client;

import com.mojang.blaze3d.platform.InputConstants;
import mrsculk.Abilities;
import mrsculk.Boss;
import mrsculk.ClientState;
import mrsculk.Form;
import mrsculk.MrSculk;
import mrsculk.Net;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraftforge.client.event.AddGuiOverlayLayersEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;

public final class ClientInit {
    static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(MrSculk.id("main"));
    static final KeyMapping[] KEYS = new KeyMapping[Abilities.COUNT];
    static final KeyMapping PANEL = new KeyMapping("key.mrsculk.panel", InputConstants.KEY_K, CATEGORY);
    static final ModelLayerLocation SKIN = new ModelLayerLocation(MrSculk.id("sculk"), "skin");
    static final ModelLayerLocation SKIN_SLIM = new ModelLayerLocation(MrSculk.id("sculk"), "skin_slim");
    static final ModelLayerLocation BOSS = new ModelLayerLocation(MrSculk.id("boss"), "main");
    static final ModelLayerLocation GROWTH = new ModelLayerLocation(MrSculk.id("sculk"), "growth");

    static {
        int[] defaults = new int[Abilities.COUNT];
        defaults[Abilities.TENTACLE] = InputConstants.KEY_R;
        defaults[Abilities.ECHO] = InputConstants.KEY_G;
        defaults[Abilities.SONIC] = InputConstants.KEY_B;
        defaults[Abilities.MASS] = InputConstants.KEY_H;
        defaults[Abilities.WEAPON] = InputConstants.KEY_V;
        defaults[Abilities.INFECT] = InputConstants.KEY_N;
        defaults[Abilities.STORM] = InputConstants.KEY_J;
        for (int i = 0; i < KEYS.length; i++) KEYS[i] = new KeyMapping("key.mrsculk." + i, defaults[i], CATEGORY);
    }

    public static void init(BusGroup bus) {
        RegisterKeyMappingsEvent.BUS.addListener(e -> {
            for (KeyMapping k : KEYS) e.register(k);
            e.register(PANEL);
        });
        EntityRenderersEvent.RegisterLayerDefinitions.BUS.addListener(e -> {
            e.registerLayerDefinition(SKIN, () -> SculkModels.skin(false));
            e.registerLayerDefinition(SKIN_SLIM, () -> SculkModels.skin(true));
            e.registerLayerDefinition(BOSS, SculkModels.BossBody::layer);
            e.registerLayerDefinition(GROWTH, SculkModels.Growth::layer);
        });
        EntityRenderersEvent.RegisterRenderers.BUS.addListener(e -> e.registerEntityRenderer(MrSculk.BOSS.get(), BossRenderer::new));
        EntityLeaveLevelEvent.BUS.addListener(e -> {
            if (e.getLevel().isClientSide() && e.getEntity() instanceof Boss) ClientState.forget(e.getEntity().getId());
        });
        EntityRenderersEvent.AddLayers.BUS.addListener(ClientInit::layers);
        AddGuiOverlayLayersEvent.BUS.addListener(e -> e.getLayeredDraw().add(MrSculk.id("hud"), (g, d) -> Hud.draw(g)));
        TickEvent.ClientTickEvent.Post.BUS.addListener(e -> keys());
        ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(e -> ClientState.clear());
        RenderLivingEvent.Pre.BUS.addListener(ClientInit::sink);
        RenderLivingEvent.Post.BUS.addListener(ClientInit::unsink);

        if (Boolean.getBoolean("mrsculk.tour")) {
            try {
                Class.forName("mrsculk.Tour").getMethod("start").invoke(null);
            } catch (ReflectiveOperationException x) {
                throw new IllegalStateException(x);
            }
        }
    }

    /** Hides the part of the body that has not climbed out of the ground yet. */
    @SuppressWarnings("rawtypes")
    private static void sink(RenderLivingEvent.Pre e) {
        e.getPoseStack().pushPose();
        if (e.getState() instanceof AvatarRenderState s) {
            ClientState.View v = ClientState.get(s.id);
            float left = v == null ? 0 : v.left(v.state.emerge());
            if (left > 0) e.getPoseStack().translate(0, -s.boundingBoxHeight * left / Form.EMERGE_TICKS, 0);
        }
    }

    @SuppressWarnings("rawtypes")
    private static void unsink(RenderLivingEvent.Post e) {
        e.getPoseStack().popPose();
    }

    private static void layers(EntityRenderersEvent.AddLayers e) {
        for (PlayerModelType type : e.getModelTypes()) {
            AvatarRenderer<AbstractClientPlayer> r = e.getPlayerRenderer(type);
            if (r != null) r.addLayer(new SculkLayer(r, e.getEntityModels(), type == PlayerModelType.SLIM));
        }
    }

    private static void keys() {
        Minecraft mc = Minecraft.getInstance();
        while (PANEL.consumeClick()) Hud.mode = (Hud.mode + 1) % 3;
        for (int i = 0; i < KEYS.length; i++)
            while (KEYS[i].consumeClick())
                if (mc.player != null && ClientState.get(mc.player.getId()) != null) Net.use(i);
    }

    private ClientInit() {}
}

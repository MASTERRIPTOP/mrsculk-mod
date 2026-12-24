package mrsculk;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;

public final class Net {
    /** What clients need to draw a player's form and, for its owner, the HUD. */
    public record State(int entity, boolean on, int mass, int souls, float core, int exposed, int emerge, int[] cooldown) {
        void write(RegistryFriendlyByteBuf b) {
            b.writeVarInt(entity);
            b.writeBoolean(on);
            b.writeVarInt(mass);
            b.writeVarInt(souls);
            b.writeFloat(core);
            b.writeVarInt(exposed);
            b.writeVarInt(emerge);
            b.writeVarIntArray(cooldown);
        }

        static State read(RegistryFriendlyByteBuf b) {
            return new State(b.readVarInt(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readFloat(), b.readVarInt(), b.readVarInt(),
                b.readVarIntArray(Abilities.COUNT));
        }
    }

    public record Strike(int entity, List<Vec3> ends) {
        void write(RegistryFriendlyByteBuf b) {
            b.writeVarInt(entity);
            b.writeVarInt(ends.size());
            for (Vec3 v : ends) {
                b.writeDouble(v.x);
                b.writeDouble(v.y);
                b.writeDouble(v.z);
            }
        }

        static Strike read(RegistryFriendlyByteBuf b) {
            int id = b.readVarInt(), n = Math.min(8, b.readVarInt());
            List<Vec3> l = new ArrayList<>();
            for (int i = 0; i < n; i++) l.add(new Vec3(b.readDouble(), b.readDouble(), b.readDouble()));
            return new Strike(id, l);
        }
    }

    public record Use(int ability) {
        void write(RegistryFriendlyByteBuf b) {
            b.writeByte(ability);
        }

        static Use read(RegistryFriendlyByteBuf b) {
            return new Use(b.readByte());
        }
    }

    private static final SimpleChannel CHANNEL = ChannelBuilder.named(MrSculk.id("main")).networkProtocolVersion(1).simpleChannel();

    static void init() {
        CHANNEL.messageBuilder(State.class, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(State::write).decoder(State::read).consumerMainThread((m, c) -> ClientState.accept(m)).add();
        CHANNEL.messageBuilder(Strike.class, NetworkDirection.PLAY_TO_CLIENT)
            .encoder(Strike::write).decoder(Strike::read).consumerMainThread((m, c) -> ClientState.accept(m)).add();
        CHANNEL.messageBuilder(Use.class, NetworkDirection.PLAY_TO_SERVER)
            .encoder(Use::write).decoder(Use::read).consumerMainThread((m, c) -> Abilities.use(c.getSender(), m.ability)).add();
        CHANNEL.build();
    }

    private static State state(ServerPlayer p) {
        Form.Live l = Form.live(p);
        return new State(p.getId(), Form.active(p), Form.mass(p), Form.souls(p), Form.core(p) / Cfg.CORE_HEALTH.get(), Form.exposed(p), l.emerge,
            l.cooldown.clone());
    }

    static void sync(ServerPlayer p) {
        if (p.connection != null) CHANNEL.send(state(p), PacketDistributor.TRACKING_ENTITY_AND_SELF.with(p));
    }

    static void syncTo(ServerPlayer of, ServerPlayer to) {
        CHANNEL.send(state(of), PacketDistributor.PLAYER.with(to));
    }

    static void strike(ServerPlayer p, List<Vec3> ends) {
        CHANNEL.send(new Strike(p.getId(), ends), PacketDistributor.TRACKING_ENTITY_AND_SELF.with(p));
    }

    public static void use(int ability) {
        CHANNEL.send(new Use(ability), PacketDistributor.SERVER.noArg());
    }

    private Net() {}
}

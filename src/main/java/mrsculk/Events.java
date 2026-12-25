package mrsculk;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;
import net.minecraftforge.event.LootTableLoadEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;

final class Events {
    static void init() {
        TickEvent.PlayerTickEvent.Post.BUS.addListener(Events::playerTick);
        LivingEvent.LivingTickEvent.BUS.addListener((LivingEvent.LivingTickEvent e) -> {
            if (e.getEntity() instanceof Mob m && m.level() instanceof ServerLevel l && Infection.isInfected(m)) Infection.tickAlly(l, m);
        });
        LivingAttackEvent.BUS.addListener(Events::attack);
        LivingHurtEvent.BUS.addListener((LivingHurtEvent e) -> hurt(e));
        LivingDamageEvent.BUS.addListener((LivingDamageEvent e) -> damage(e));
        LivingDeathEvent.BUS.addListener(Events::death);
        LivingChangeTargetEvent.BUS.addListener(Events::target);
        PlayerEvent.Clone.BUS.addListener(e -> Form.copy(e.getOriginal(), e.getEntity()));
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(e -> {
            Net.sync((ServerPlayer) e.getEntity());
            Hunt.login((ServerPlayer) e.getEntity());
        });
        PlayerEvent.PlayerRespawnEvent.BUS.addListener(e -> fresh((ServerPlayer) e.getEntity()));
        PlayerEvent.PlayerChangedDimensionEvent.BUS.addListener(e -> Net.sync((ServerPlayer) e.getEntity()));
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(e -> {
            Hunt.logout((ServerPlayer) e.getEntity());
            Form.forget(e.getEntity());
            Abilities.endEcho((ServerPlayer) e.getEntity());
        });
        PlayerEvent.StartTracking.BUS.addListener(e -> {
            if (e.getTarget() instanceof ServerPlayer t && Form.active(t)) Net.syncTo(t, (ServerPlayer) e.getEntity());
        });
        TickEvent.ServerTickEvent.Post.BUS.addListener(e -> Hunt.flush(e.server()));
        RegisterCommandsEvent.BUS.addListener(Events::commands);
        LootTableLoadEvent.BUS.addListener(Events::loot);
    }

    private static void playerTick(TickEvent.PlayerTickEvent.Post e) {
        if (!(e.player() instanceof ServerPlayer p)) return;
        Abilities.tickEcho(p);
        if (Form.active(p) && p.isAlive()) Form.tick(p);
    }

    private static void fresh(ServerPlayer p) {
        if (Form.active(p)) {
            Form.data(p).putInt("exposed", 0);
            Form.body(p);
            p.setHealth(p.getMaxHealth());
        }
        Net.sync(p);
    }

    /** Untouchable while climbing out of the ground. */
    private static boolean attack(LivingAttackEvent e) {
        return e.getEntity() instanceof ServerPlayer p && Form.active(p) && Form.live(p).emerge > 0
            && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    private static void hurt(LivingHurtEvent e) {
        if (e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (e.getSource().getEntity() instanceof ServerPlayer a && Form.active(a) && a != e.getEntity())
            e.setAmount(e.getAmount() * Form.hunterBonus(a, e.getEntity()));
        if (e.getSource().getEntity() instanceof ServerPlayer a) e.setAmount(e.getAmount() * Hunt.hunterDamage(a, e.getEntity()));
        if (e.getEntity() instanceof ServerPlayer p && Form.active(p))
            e.setAmount(Form.adapt(p, e.getSource(), e.getAmount()));
    }

    private static void damage(LivingDamageEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && Form.active(p) && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY))
        {
            float amount = Form.hitCore(p, e.getSource(), e.getAmount());
            if (amount >= p.getHealth() && Cfg.NO_TOTEMS.get()) Form.rejectTotems(p);
            e.setAmount(amount);
        }
    }

    private static boolean death(LivingDeathEvent e) {
        LivingEntity v = e.getEntity();
        if (!(v.level() instanceof ServerLevel level)) return false;
        if (v instanceof ServerPlayer p && Form.active(p) && Cfg.IMMORTAL.get()
            && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            Form.rise(p);
            return true;
        }
        if (v instanceof ServerPlayer p && Hunt.died(p)) return true;
        if (v.getType() == net.minecraft.world.entity.EntityTypes.CAT && e.getSource().getEntity() instanceof ServerPlayer k) Boss.catKilled(level, v, k);
        ServerPlayer killer = e.getSource().getEntity() instanceof ServerPlayer k ? k
            : e.getSource().getEntity() instanceof Mob m && Infection.isInfected(m)
                && level.getPlayerByUUID(Infection.owner(m)) instanceof ServerPlayer o ? o : null;
        if (killer != null && killer != v && Form.active(killer)) {
            Form.addSouls(killer, v instanceof Player ? 15 : Math.max(1, Math.round(v.getMaxHealth() / 10)));
            Form.learn(killer, v);
            Infection.corruptArea(level, v.blockPosition().below(), 1);
        }
        return false;
    }

    private static boolean target(LivingChangeTargetEvent e) {
        LivingEntity t = e.getNewTarget();
        if (t == null || !Infection.isInfected(e.getEntity())) return false;
        var owner = Infection.owner(e.getEntity());
        return t.getUUID().equals(owner) || owner.equals(Infection.owner(t));
    }

    /** Lets the ancient city itself hold journals and, rarely, a Core. */
    private static void loot(LootTableLoadEvent e) {
        if (!e.getName().toString().equals("minecraft:chests/ancient_city")) return;
        e.getTable().addPool(LootPool.lootPool().name("mrsculk")
            .add(NestedLootTable.lootTableReference(ResourceKey.create(Registries.LOOT_TABLE, MrSculk.id("inject/ancient_city")))).build());
    }

    private static void commands(RegisterCommandsEvent e) {
        java.util.function.Predicate<CommandSourceStack> op = Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);
        e.getDispatcher().register(Commands.literal("mrsculk")
            .then(Commands.literal("join").executes(c -> {
                Hunt.join(c.getSource().getPlayerOrException());
                return 1;
            }))
            .then(Commands.literal("leave").executes(c -> {
                Hunt.quit(c.getSource().getPlayerOrException());
                return 1;
            }))
            .then(Commands.literal("boss").requires(op).executes(c -> {
                Boss.spawn(c.getSource().getLevel(), c.getSource().getPosition());
                return 1;
            }))
            .then(Commands.literal("hunt").requires(op)
                .then(Commands.literal("boss").executes(c -> open(c, null)))
                .then(Commands.literal("stop").executes(c -> Hunt.stop(c.getSource().getServer()) ? 1 : 0))
                .then(Commands.literal("player").then(Commands.argument("monster", EntityArgument.player())
                    .executes(c -> open(c, EntityArgument.getPlayer(c, "monster"))))))
            .then(Commands.literal("on").requires(op).then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                ServerPlayer p = EntityArgument.getPlayer(c, "player");
                Form.become(p);
                c.getSource().sendSuccess(() -> Component.translatable("cmd.mrsculk.on", p.getDisplayName()), true);
                return 1;
            })))
            .then(Commands.literal("off").requires(op).then(Commands.argument("player", EntityArgument.player()).executes(c -> {
                ServerPlayer p = EntityArgument.getPlayer(c, "player");
                Form.leave(p);
                c.getSource().sendSuccess(() -> Component.translatable("cmd.mrsculk.off", p.getDisplayName()), true);
                return 1;
            })))
            .then(Commands.literal("souls").requires(op).then(Commands.argument("player", EntityArgument.player())
                .then(Commands.argument("amount", IntegerArgumentType.integer(0)).executes(c -> {
                    ServerPlayer p = EntityArgument.getPlayer(c, "player");
                    Form.addSouls(p, IntegerArgumentType.getInteger(c, "amount") - Form.souls(p));
                    c.getSource().sendSuccess(() -> Component.translatable("cmd.mrsculk.souls", p.getDisplayName(), Form.souls(p)), true);
                    return 1;
                })))));
    }

    private static int open(CommandContext<CommandSourceStack> c, ServerPlayer monster) {
        if (Hunt.open(c.getSource().getServer(), monster, 30)) return 1;
        c.getSource().sendFailure(Component.translatable("hunt.mrsculk.busy"));
        return 0;
    }

    private Events() {}
}

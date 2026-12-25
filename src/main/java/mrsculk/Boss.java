package mrsculk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.ShriekParticleOption;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** MrSculk_M as a boss: three lives' worth of phases, telegraphed attacks, and a Core that opens after his big ones. */
public final class Boss extends Monster {
    static final String MINION = "mrsculk_minion";

    private final ServerBossEvent bar = new ServerBossEvent(java.util.UUID.randomUUID(), Component.translatable("entity.mrsculk.boss"),
        BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_12);
    private final Map<String, Float> adapt = new HashMap<>();
    private final List<Spike> spikes = new ArrayList<>();
    /** Ticks until each attack is ready again, indexed by the constants below. */
    private final int[] wait = {60, 80, 160, 120, 200, 140, 400};
    private static final int SLAM = 0, PULL = 1, SONIC = 2, SPIKE = 3, SUMMON = 4, LEAP = 5, STORM = 6;

    private int phase, emerge = Form.EMERGE, exposed, act = -1, actTick, quiet;
    private boolean roared;
    private Vec3 aim = Vec3.ZERO;
    /** Whoever killed a cat in front of him, and for how long he remembers. */
    private java.util.UUID grudge;
    private int grudgeTicks;

    private record Spike(Vec3 at, int due) {}

    public Boss(EntityType<? extends Boss> type, Level level) {
        super(type, level);
        xpReward = 500;
        setPersistenceRequired();
        bar.setDarkenScreen(true);
        // His size comes from the scale attribute's starting value, which nothing announces as a change:
        // without this the body is five blocks tall and the box that can be hit is two.
        refreshDimensions();
    }

    static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 600).add(Attributes.ATTACK_DAMAGE, 14)
            .add(Attributes.ARMOR, 8).add(Attributes.FOLLOW_RANGE, 72).add(Attributes.KNOCKBACK_RESISTANCE, 1)
            .add(Attributes.STEP_HEIGHT, 2.1).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.SCALE, 2.6)
            .add(Attributes.ATTACK_KNOCKBACK, 1.5).add(Attributes.FALL_DAMAGE_MULTIPLIER, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 24));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true, (t, l) -> !Form.active(t)));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, IronGolem.class, true));
    }

    // ---- brain

    @Override
    public void aiStep() {
        super.aiStep();
        if (level() instanceof ServerLevel level && isAlive()) think(level);
    }

    private void think(ServerLevel level) {
        // The arena holds one boss, the hunt's own. A leftover from an interrupted hunt goes as soon as it wakes.
        if (level.dimension() == Arena.DIM && !Hunt.owns(this)) {
            discard();
            return;
        }
        bar.setProgress(getHealth() / getMaxHealth());
        bar.setColor(exposed > 0 ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.BLUE);
        if (tickCount % 5 == 0) Net.sync(this, exposed, emerge);
        if (emerge > 0) {
            emerge--;
            getNavigation().stop();
            setDeltaMovement(0, Math.min(0, getDeltaMovement().y), 0);
            fx(level, ParticleTypes.SCULK_CHARGE_POP, position(), 14, 1.4);
            if (emerge == 0 && !roared) roar(level);
            return;
        }
        if (tickCount % 5 == 0) Infection.scare(level, this);
        if (exposed > 0 && --exposed % 20 == 0) noise(SoundEvents.WARDEN_HEARTBEAT, 3f, 1.4f);
        spikes(level);
        for (int i = 0; i < wait.length; i++) if (wait[i] > 0) wait[i]--;
        if (grudgeTicks > 0 && --grudgeTicks % 10 == 0 && level.getPlayerByUUID(grudge) instanceof ServerPlayer g
            && g.isAlive() && !g.isSpectator() && g.distanceTo(this) < 72 && getTarget() != g) setTarget(g);
        LivingEntity t = getTarget();
        quiet = t == null ? quiet + 1 : 0;
        if (quiet > 400 && tickCount % 20 == 0) heal(10);
        if (phase > 0 && tickCount % 160 == 0)
            for (Player p : near(level, 40)) p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100), this);
        if (act >= 0) {
            getNavigation().stop();
            if (t != null) getLookControl().setLookAt(t, 40, 40);
            actTick++;
            perform(level, t);
        } else if (t != null && t.isAlive() && tickCount % 8 == 0) {
            choose(level, t);
        }
    }

    private void choose(ServerLevel level, LivingEntity t) {
        double d = distanceTo(t);
        boolean sees = hasLineOfSight(t);
        if (phase == 2 && wait[STORM] == 0 && d < 14) begin(STORM, Net.STORM, 460);
        else if (phase > 0 && wait[SUMMON] == 0) summon(level);
        else if (d > 13 && wait[LEAP] == 0 && onGround()) leap(t);
        else if (wait[SONIC] == 0 && d > 5 && d < 34 && sees) {
            begin(SONIC, Net.SONIC, phase == 2 ? 110 : 180);
            noise(SoundEvents.WARDEN_SONIC_CHARGE, 4f, 1f);
        } else if (wait[SLAM] == 0 && d < 8) begin(SLAM, Net.SLAM, phase == 2 ? 50 : 90);
        else if (wait[PULL] == 0 && d < 26 && sees) pull(level);
        else if (phase > 0 && wait[SPIKE] == 0) {
            wait[SPIKE] = phase == 2 ? 70 : 120;
            for (Player p : near(level, 34))
                for (int i = 0; i < 3 + phase; i++)
                    spikes.add(new Spike(ground(level, p.position().add(p.getDeltaMovement().multiply(i * 7, 0, i * 7))
                        .add(random.nextGaussian() * i, 0, random.nextGaussian() * i)), tickCount + 24 + i * 7));
        }
    }

    private void begin(int what, int anim, int cooldown) {
        act = what;
        actTick = 0;
        wait[what] = cooldown;
        Net.anim(this, anim);
    }

    private void finish(int open) {
        act = -1;
        if (open > 0) {
            exposed = Math.max(exposed, open);
            noise(SoundEvents.WARDEN_TENDRIL_CLICKS, 3f, 0.6f);
            Net.sync(this, exposed, emerge);
        }
    }

    private void perform(ServerLevel level, LivingEntity t) {
        switch (act) {
            case SLAM -> {
                if (actTick == 1) ring(level, position(), 8);
                if (actTick == 12) shockwave(level, 8.5, 16);
                if (actTick >= 20) finish(0);
            }
            case SONIC -> {
                // He stops tracking a moment before firing: that is the window to sidestep.
                if (actTick <= 28 && t != null) aim = t.getBoundingBox().getCenter();
                if (actTick == 34) boom(level);
                if (actTick >= 44) finish(phase == 0 ? 60 : 80);
            }
            case STORM -> {
                if (actTick % 7 == 0) {
                    List<Vec3> ends = new ArrayList<>();
                    for (LivingEntity e : foes(level, 14)) {
                        if (ends.size() == 8) break;
                        ends.add(e.getBoundingBox().getCenter());
                        hit(level, e, 7);
                        e.push(position().subtract(e.position()).normalize().scale(0.35));
                        MrSculk.jolt(e);
                    }
                    while (ends.size() < 4) ends.add(ground(level, position().add(random.nextGaussian() * 9, 0, random.nextGaussian() * 9)));
                    Net.strike(this, ends);
                    noise(SoundEvents.WARDEN_ATTACK_IMPACT, 2f, 1.3f);
                }
                if (actTick >= 80) finish(130);
            }
            case LEAP -> {
                if (actTick > 6 && onGround() || actTick > 60) {
                    Net.anim(this, Net.LAND);
                    shockwave(level, 7, 14);
                    finish(0);
                }
            }
            default -> finish(0);
        }
    }

    // ---- attacks

    /** A bell's resonance: the Core lies open and he needs a moment before his next move. */
    void resonate(int ticks) {
        if (emerge > 0 || !isAlive()) return;
        exposed = Math.max(exposed, ticks);
        for (int i = 0; i < wait.length; i++) wait[i] = Math.max(wait[i], 50);
        noise(SoundEvents.WARDEN_HURT, 4f, 0.6f);
        Net.sync(this, exposed, emerge);
    }

    int exposed() {
        return exposed;
    }

    /** Drops everything and goes for one player. */
    void provoke(ServerPlayer who) {
        grudge = who.getUUID();
        grudgeTicks = 900;
        setTarget(who);
        wait[LEAP] = wait[SLAM] = wait[PULL] = 0;
        wait[SONIC] = Math.min(wait[SONIC], 30);
        noise(SoundEvents.WARDEN_ANGRY, 5f, 0.8f);
    }

    /** He had one soft spot. Killing a cat within his sight makes it personal, and earns the advancement. */
    static void catKilled(ServerLevel level, LivingEntity cat, ServerPlayer killer) {
        boolean seen = false;
        for (Boss b : level.getEntitiesOfClass(Boss.class, cat.getBoundingBox().inflate(32), Boss::isAlive)) {
            b.provoke(killer);
            seen = true;
        }
        for (ServerPlayer m : level.getPlayers(q -> q != killer && Form.active(q) && q.distanceToSqr(cat) < 32 * 32)) {
            seen = true;
            killer.addEffect(new MobEffectInstance(MobEffects.GLOWING, 600));
            m.sendSystemMessage(Component.translatable("msg.mrsculk.cat_seen", killer.getDisplayName()));
        }
        if (!seen) return;
        killer.sendSystemMessage(Component.translatable("msg.mrsculk.cat"));
        var adv = level.getServer().getAdvancements().get(MrSculk.id("masochist"));
        if (adv != null) killer.getAdvancements().award(adv, "cat");
    }

    private void roar(ServerLevel level) {
        roared = true;
        Net.anim(this, Net.ROAR);
        noise(SoundEvents.WARDEN_ROAR, 5f, 0.7f);
        for (int i = 0; i < 4; i++) level.sendParticles(new ShriekParticleOption(i * 6), true, true, getX(), getY(0.8), getZ(), 1, 0, 0, 0, 0);
        for (Player p : near(level, 16)) {
            Vec3 away = p.position().subtract(position()).multiply(1, 0, 1).normalize();
            p.push(away.x * 1.4, 0.5, away.z * 1.4);
            MrSculk.jolt(p);
        }
        for (int i = 0; i < wait.length; i++) wait[i] = Math.max(wait[i], 45);
    }

    private void leap(LivingEntity t) {
        Vec3 to = t.position().subtract(position());
        begin(LEAP, Net.LEAP, 150);
        setDeltaMovement(to.x * 0.085, 0.95 + Math.clamp(to.y * 0.06, -0.2, 0.6), to.z * 0.085);
        needsSync = true;
        noise(SoundEvents.WARDEN_AGITATED, 3f, 0.7f);
    }

    private void pull(ServerLevel level) {
        wait[PULL] = phase == 2 ? 45 : 80;
        List<Vec3> ends = new ArrayList<>();
        for (LivingEntity e : foes(level, 26)) {
            if (ends.size() == 4) break;
            if (!hasLineOfSight(e)) continue;
            ends.add(e.getBoundingBox().getCenter());
            hit(level, e, 8);
            Vec3 pull = position().subtract(e.position());
            double d = Math.max(1, pull.length());
            e.setDeltaMovement(pull.scale(Math.min(2, d * 0.14) / d).add(0, 0.35, 0));
            MrSculk.jolt(e);
        }
        if (ends.isEmpty()) return;
        Net.strike(this, ends);
        noise(SoundEvents.WARDEN_ATTACK_IMPACT, 3f, 0.9f);
    }

    private void boom(ServerLevel level) {
        Vec3 from = new Vec3(getX(), getY(0.7), getZ()), dir = aim.subtract(from).normalize();
        List<Entity> done = new ArrayList<>();
        for (int i = 1; i < 38; i++) {
            Vec3 at = from.add(dir.scale(i));
            level.sendParticles(ParticleTypes.SONIC_BOOM, true, true, at.x, at.y, at.z, 1, 0, 0, 0, 0);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(1.2), this::foe)) {
                if (done.contains(e)) continue;
                done.add(e);
                e.hurtServer(level, level.damageSources().sonicBoom(this), 18 + 3 * phase);
                e.push(dir.x * 1.8, 0.5, dir.z * 1.8);
                MrSculk.jolt(e);
            }
        }
        noise(SoundEvents.WARDEN_SONIC_BOOM, 5f, 0.9f);
    }

    private void shockwave(ServerLevel level, double r, float damage) {
        noise(SoundEvents.MACE_SMASH_GROUND_HEAVY, 3f, 0.6f);
        for (double q = 1; q <= r; q += 1.2) ring(level, position(), q);
        level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.3, getZ(), 6, r / 3, 0.1, r / 3, 0);
        for (LivingEntity e : foes(level, r)) {
            if (Math.abs(e.getY() - getY()) > 3) continue; // jumping onto something high dodges it
            hit(level, e, damage);
            Vec3 away = e.position().subtract(position()).multiply(1, 0, 1).normalize();
            e.push(away.x * 0.9, 0.75, away.z * 0.9);
            MrSculk.jolt(e);
        }
        Infection.corruptArea(level, blockPosition().below(), 4);
    }

    private void summon(ServerLevel level) {
        wait[SUMMON] = 420;
        int have = level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(48), m -> m.getPersistentData().contains(MINION)).size();
        for (int i = have; i < Math.min(8, have + 2 + phase); i++) {
            Mob m = (i % 3 == 2 ? EntityTypes.CAVE_SPIDER : EntityTypes.HUSK).create(level, EntitySpawnReason.MOB_SUMMONED);
            Vec3 at = ground(level, position().add(random.nextGaussian() * 5, 0, random.nextGaussian() * 5));
            m.setPos(at.x, at.y + 0.05, at.z);
            m.getPersistentData().putBoolean(MINION, true);
            m.setCustomName(Component.translatable("entity.mrsculk.minion"));
            m.addEffect(new MobEffectInstance(MobEffects.SPEED, 2400, 0));
            m.setTarget(getTarget());
            level.addFreshEntity(m);
            fx(level, ParticleTypes.SCULK_SOUL, at, 20, 0.5);
        }
        Net.anim(this, Net.ROAR);
        noise(SoundEvents.SCULK_SHRIEKER_SHRIEK, 4f, 0.6f);
    }

    private void spikes(ServerLevel level) {
        spikes.removeIf(s -> {
            int left = s.due - tickCount;
            if (left > 0) {
                if (left % 4 == 0) ring(level, s.at, 1.7);
                return false;
            }
            for (int y = 0; y < 5; y++)
                level.sendParticles(ParticleTypes.SCULK_CHARGE_POP, s.at.x, s.at.y + y * 0.6, s.at.z, 10, 0.5 - y * 0.08, 0.2, 0.5 - y * 0.08, 0.04);
            level.playSound(null, BlockPos.containing(s.at), SoundEvents.SCULK_SHRIEKER_BREAK, SoundSource.HOSTILE, 2f, 0.6f);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(s.at.add(0, 1.5, 0), 3.4, 4, 3.4), this::foe)) {
                hit(level, e, 12);
                e.push(0, 0.8, 0);
                MrSculk.jolt(e);
            }
            return true;
        });
    }

    private void hit(ServerLevel level, LivingEntity e, float damage) {
        e.hurtServer(level, level.damageSources().mobAttack(this), damage);
    }

    private boolean foe(LivingEntity e) {
        return e != this && e.isAlive() && !e.getPersistentData().contains(MINION) && !(e instanceof Player p && (p.isCreative() || p.isSpectator()));
    }

    private List<LivingEntity> foes(ServerLevel level, double r) {
        List<LivingEntity> l = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(r), e -> foe(e) && distanceTo(e) <= r + 1));
        l.sort(java.util.Comparator.comparingDouble(this::distanceToSqr));
        return l;
    }

    private List<Player> near(ServerLevel level, double r) {
        return level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(r), this::foe);
    }

    private static Vec3 ground(ServerLevel level, Vec3 v) {
        BlockPos p = BlockPos.containing(v).above(4);
        for (int i = 0; i < 12; i++, p = p.below())
            if (level.getBlockState(p).isAir() && !level.getBlockState(p.below()).isAir()) return new Vec3(v.x, p.getY(), v.z);
        return v;
    }

    private static void ring(ServerLevel level, Vec3 c, double r) {
        int n = (int) Math.max(10, r * 5);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            level.sendParticles(ParticleTypes.SCULK_CHARGE_POP, c.x + Math.cos(a) * r, c.y + 0.15, c.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
        }
    }

    private static void fx(ServerLevel level, ParticleOptions p, Vec3 at, int n, double spread) {
        level.sendParticles(p, at.x, at.y + 0.2, at.z, n, spread, 0.3, spread, 0.05);
    }

    private void noise(SoundEvent s, float volume, float pitch) {
        level().playSound(null, blockPosition(), s, SoundSource.HOSTILE, volume, pitch);
    }

    private void noise(net.minecraft.core.Holder<SoundEvent> s, float volume, float pitch) {
        noise(s.value(), volume, pitch);
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        if (act >= 0 || emerge > 0) return false;
        Net.anim(this, Net.SWIPE);
        return super.doHurtTarget(level, target);
    }

    // ---- being hurt

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource src, float amount) {
        if (src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurtServer(level, src, amount);
        if (emerge > 0 || src.getEntity() instanceof Boss) return false;
        String key = src.getMsgId();
        float known = adapt.getOrDefault(key, 0f);
        adapt.put(key, Math.min(Hunt.owns(this) ? Cfg.HUNT_ADAPT.get().floatValue() : 0.6f, known + 0.02f));
        boolean hurt = super.hurtServer(level, src, exposed > 0 ? amount * 1.75f : amount * (1 - known));
        if (hurt && phase < 2 && getHealth() <= floor()) shift(level);
        return hurt;
    }

    private float floor() {
        return getMaxHealth() * (2 - phase) / 3;
    }

    /** One life spent: sinks, and climbs out next to whoever he hunts. */
    private void shift(ServerLevel level) {
        setHealth(floor());
        phase++;
        adapt.clear();
        spikes.clear();
        act = -1;
        emerge = Form.EMERGE;
        exposed = 220;
        roared = false;
        removeAllEffects();
        fx(level, ParticleTypes.SCULK_SOUL, position(), 120, 1.5);
        noise(SoundEvents.WARDEN_DIG, 4f, 0.8f);
        if (getTarget() != null) {
            Vec3 at = ground(level, getTarget().position().add(random.nextGaussian() * 4, 0, random.nextGaussian() * 4));
            if (level.noCollision(this, getBoundingBox().move(at.subtract(position())))) teleportTo(at.x, at.y, at.z);
        }
        Infection.corruptArea(level, blockPosition().below(), 5);
        noise(SoundEvents.WARDEN_EMERGE, 4f, 0.8f);
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(0.3 + 0.045 * phase);
        for (ServerPlayer p : bar.getPlayers()) p.sendSystemMessage(Component.translatable("msg.mrsculk.phase" + phase));
        Net.sync(this, exposed, emerge);
    }

    @Override
    public void die(DamageSource src) {
        if (phase < 2 && !src.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && level() instanceof ServerLevel level) {
            shift(level);
            return;
        }
        super.die(src);
        if (level() instanceof ServerLevel level && dead) {
            Net.anim(this, Net.DEATH);
            noise(SoundEvents.WARDEN_DEATH, 5f, 0.6f);
            level.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(64), m -> m.getPersistentData().contains(MINION)).forEach(m -> m.kill(level));
            Hunt.bossDied(this);
        }
    }

    @Override
    protected void tickDeath() {
        deathTime++;
        if (!(level() instanceof ServerLevel level)) return;
        if (deathTime % 3 == 0) level.sendParticles(ParticleTypes.SCULK_SOUL, getX(), getY(0.5), getZ(), 10 + deathTime / 2, 1, 1.4, 1, 0.08);
        if (deathTime % 12 == 0) noise(SoundEvents.WARDEN_HEARTBEAT, 4f, 1.5f - deathTime / 80f);
        if (deathTime >= 75) {
            level.sendParticles(ParticleTypes.SONIC_BOOM, true, true, getX(), getY(0.6), getZ(), 8, 1, 1, 1, 0);
            noise(SoundEvents.WARDEN_SONIC_BOOM, 5f, 0.5f);
            remove(RemovalReason.KILLED);
        }
    }

    // ---- bookkeeping

    @Override
    public void startSeenByPlayer(ServerPlayer p) {
        super.startSeenByPlayer(p);
        bar.addPlayer(p);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer p) {
        super.stopSeenByPlayer(p);
        bar.removePlayer(p);
    }

    @Override
    public void remove(RemovalReason r) {
        if (level() instanceof ServerLevel) bar.removeAllPlayers();
        super.remove(r);
    }

    @Override
    public boolean canBeAffected(MobEffectInstance e) {
        return !e.is(MrSculk.INFECTION.getHolder().get()) && !e.is(MobEffects.SLOWNESS) && !e.is(MobEffects.DARKNESS) && super.canBeAffected(e);
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putInt("Phase", phase);
        out.putBoolean("Roared", roared);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        phase = in.getIntOr("Phase", 0);
        roared = in.getBooleanOr("Roared", false);
        if (roared) emerge = 0;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.WARDEN_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource s) {
        return SoundEvents.WARDEN_HURT;
    }

    @Override
    protected void playStepSound(BlockPos p, net.minecraft.world.level.block.state.BlockState s) {
        playSound(SoundEvents.WARDEN_STEP, 6f, 0.8f);
    }

    int phase() {
        return phase;
    }

    int emerging() {
        return emerge;
    }

    /** Test hook: starts one attack now. */
    void force(int what) {
        emerge = 0;
        roared = true;
        java.util.Arrays.fill(wait, 9999);
        if (what < 0) return;
        if (what == SONIC || what == SLAM || what == STORM) begin(what, what == SONIC ? Net.SONIC : what == SLAM ? Net.SLAM : Net.STORM, 9999);
        else roar((ServerLevel) level());
    }

    static Boss spawn(ServerLevel level, Vec3 at) {
        Boss b = MrSculk.BOSS.get().create(level, EntitySpawnReason.TRIGGERED);
        b.setPos(at.x, at.y, at.z);
        level.addFreshEntity(b);
        b.noise(SoundEvents.WARDEN_EMERGE, 5f, 0.7f);
        return b;
    }
}

package mrsculk;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.resources.ResourceKey;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(MrSculk.ID)
public final class MrSculk {
    public static final String ID = "mrsculk";

    static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, ID);
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    static final DeferredRegister<MobEffect> EFFECTS = DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, ID);
    static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);

    public static final RegistryObject<Block> TABLE = BLOCKS.register("implant_table", () -> new ImplantTableBlock(
        BlockBehaviour.Properties.of().setId(BLOCKS.key("implant_table")).mapColor(MapColor.DEEPSLATE)
            .strength(4f, 12f).sound(SoundType.DEEPSLATE_TILES).lightLevel(s -> 5).noOcclusion()));
    public static final RegistryObject<Block> HEART = BLOCKS.register("infection_heart", () -> new InfectionHeartBlock(
        BlockBehaviour.Properties.of().setId(BLOCKS.key("infection_heart")).mapColor(MapColor.COLOR_BLACK)
            .strength(3f, 6f).sound(SoundType.SCULK_CATALYST).lightLevel(s -> 7)));

    public static final RegistryObject<Item> TABLE_ITEM = ITEMS.register("implant_table",
        () -> new BlockItem(TABLE.get(), new Item.Properties().setId(ITEMS.key("implant_table")).useBlockDescriptionPrefix()));
    public static final RegistryObject<Item> HEART_ITEM = ITEMS.register("infection_heart",
        () -> new BlockItem(HEART.get(), new Item.Properties().setId(ITEMS.key("infection_heart")).useBlockDescriptionPrefix().rarity(Rarity.RARE)));
    public static final RegistryObject<Item> CORE = ITEMS.register("warden_core",
        () -> new CoreItem(new Item.Properties().setId(ITEMS.key("warden_core")).stacksTo(1).fireResistant().rarity(Rarity.EPIC)));

    public static final RegistryObject<Item> SHOTGUN = ITEMS.register("hunter_shotgun",
        () -> new ShotgunItem(new Item.Properties().setId(ITEMS.key("hunter_shotgun")).stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final RegistryObject<Item> BLADE = weapon("soul_blade", SoulWeapon.Kind.BLADE);
    public static final RegistryObject<Item> SCYTHE = weapon("soul_scythe", SoulWeapon.Kind.SCYTHE);
    public static final RegistryObject<Item> MAUL = weapon("soul_maul", SoulWeapon.Kind.MAUL);

    public static final RegistryObject<MobEffect> INFECTION = EFFECTS.register("infection", InfectionEffect::new);

    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    public static final RegistryObject<EntityType<Boss>> BOSS = ENTITIES.register("boss", () -> EntityType.Builder.<Boss>of(Boss::new, MobCategory.MONSTER)
        .sized(0.6f, 1.8f).eyeHeight(1.62f).fireImmune().clientTrackingRange(10).updateInterval(2)
        .build(ResourceKey.create(Registries.ENTITY_TYPE, id("boss"))));
    public static final RegistryObject<Item> EGG = ITEMS.register("boss_spawn_egg",
        () -> new SpawnEggItem(new Item.Properties().setId(ITEMS.key("boss_spawn_egg")).spawnEgg(BOSS.get()).rarity(Rarity.EPIC)));

    static {
        TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.mrsculk"))
            .icon(() -> CORE.get().getDefaultInstance())
            .displayItems((p, out) -> {
                out.accept(CORE.get());
                out.accept(TABLE_ITEM.get());
                out.accept(HEART_ITEM.get());
                out.accept(BLADE.get());
                out.accept(SCYTHE.get());
                out.accept(MAUL.get());
                out.accept(SHOTGUN.get());
                out.accept(EGG.get());
            }).build());
    }

    private static RegistryObject<Item> weapon(String name, SoulWeapon.Kind kind) {
        return ITEMS.register(name, () -> new SoulWeapon(kind, kind.apply(new Item.Properties().setId(ITEMS.key(name)))
            .fireResistant().rarity(Rarity.RARE)));
    }

    /** Into the inventory, or onto the ground at the player's feet when it is full. */
    static void hand(net.minecraft.world.entity.player.Player p, net.minecraft.world.item.ItemStack s) {
        if (!p.getInventory().add(s)) p.level().addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(p.level(), p.getX(), p.getY(), p.getZ(), s));
    }

    /** Tells the client at once that something was thrown; a player does not learn of it otherwise. */
    static void jolt(net.minecraft.world.entity.Entity e) {
        e.needsSync = true;
        if (e instanceof net.minecraft.server.level.ServerPlayer p)
            p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(p));
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }

    public MrSculk(FMLJavaModLoadingContext context) {
        var bus = context.getModBusGroup();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        EFFECTS.register(bus);
        TABS.register(bus);
        ENTITIES.register(bus);
        EntityAttributeCreationEvent.BUS.addListener(e -> e.put(BOSS.get(), Boss.attributes().build()));
        context.registerConfig(ModConfig.Type.COMMON, Cfg.SPEC);
        Net.init();
        Events.init();
        if (FMLEnvironment.dist.isClient()) mrsculk.client.ClientInit.init(bus);
    }
}

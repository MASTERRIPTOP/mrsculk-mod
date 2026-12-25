package mrsculk.paper;

import com.google.common.collect.ImmutableListMultimap;
import com.google.common.collect.ListMultimap;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemRarity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.EquippableComponent;
import org.bukkit.persistence.PersistentDataType;

@SuppressWarnings("UnstableApiUsage")
final class Items {
    static final List<String> IDS = List.of("warden_core", "implant_table", "infection_heart", "boss_spawn_egg", "soul_blade", "soul_scythe", "soul_maul", Shotgun.ID);

    static String id(ItemStack s) {
        if (s == null || s.isEmpty()) return "";
        String id = s.getPersistentDataContainer().get(Main.key("id"), PersistentDataType.STRING);
        if (id != null) return id;
        // Items made by a loot table carry only the look.
        ItemMeta m = s.getItemMeta();
        if (m == null || !m.hasItemModel()) return "";
        var model = m.getItemModel();
        return model.getNamespace().equals("mrsculk") && IDS.contains(model.getKey()) ? model.getKey() : "";
    }

    static boolean isWeapon(String id) {
        return id.startsWith("soul_");
    }

    static ItemStack byId(String id) {
        return switch (id) {
            case "warden_core" -> item(id, Material.ECHO_SHARD, "Ядро Вардена", ItemRarity.EPIC, 1,
                "Вживи его на столе, и человек исчезнет.", "Сердце заражения с Ядром призывает босса.");
            case "implant_table" -> item(id, Material.LODESTONE, "Стол вживления", ItemRarity.RARE, 64, "Поставь и нажми по нему с Ядром в руке");
            case "infection_heart" -> item(id, Material.SCULK_CATALYST, "Сердце заражения", ItemRarity.RARE, 64, "Медленно превращает землю вокруг в скалк");
            case "boss_spawn_egg" -> item(id, Material.SCULK_VEIN, "Яйцо призыва MrSculk_M", ItemRarity.EPIC, 16, "Нажми по блоку");
            case Shotgun.ID -> item(id, Material.BLAZE_ROD, "Дробовик охотника", ItemRarity.UNCOMMON, 1,
                "Правая кнопка: залп дробью.", "Вблизи бьёт сильно, вдали почти никак.");
            case "soul_blade" -> weapon(id, "Клинок душ", 9, -2.2, "Удар лечит хозяина");
            case "soul_scythe" -> weapon(id, "Коса душ", 10, -2.8, "Удар задевает всех рядом с целью");
            case "soul_maul" -> weapon(id, "Молот тишины", 15, -3.3, "Подбрасывает цель в воздух");
            default -> null;
        };
    }

    private static ItemStack item(String id, Material m, String name, ItemRarity r, int stack, String... lore) {
        ItemStack s = new ItemStack(m);
        s.editMeta(x -> {
            x.itemName(Component.text(name));
            x.setItemModel(Main.key(id));
            x.setRarity(r);
            x.setMaxStackSize(stack);
            x.lore(java.util.Arrays.stream(lore).map(l -> (Component) Component.text(l, NamedTextColor.DARK_AQUA).decoration(TextDecoration.ITALIC, false)).toList());
            x.getPersistentDataContainer().set(Main.key("id"), PersistentDataType.STRING, id);
        });
        return s;
    }

    private static ItemStack weapon(String id, String name, double damage, double speed, String lore) {
        ItemStack s = item(id, Material.NETHERITE_SWORD, name, ItemRarity.RARE, 1, lore);
        s.editMeta(x -> {
            x.setUnbreakable(true);
            x.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
            x.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(Main.key(id + "_damage"), damage, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
            x.addAttributeModifier(Attribute.ATTACK_SPEED, new AttributeModifier(Main.key(id + "_speed"), speed, AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.MAINHAND));
        });
        return s;
    }

    /** The sculk growing over the body: worn armour with its own texture, so it moves with every limb. */
    static ItemStack skin(EquipmentSlot slot) {
        Material m = switch (slot) {
            case HEAD -> Material.LEATHER_HELMET;
            case CHEST -> Material.LEATHER_CHESTPLATE;
            case LEGS -> Material.LEATHER_LEGGINGS;
            default -> Material.LEATHER_BOOTS;
        };
        ItemStack s = item("skin", m, "Скалк-плоть", ItemRarity.UNCOMMON, 1, "Часть тебя");
        s.editMeta(x -> {
            EquippableComponent q = x.getEquippable();
            q.setSlot(slot);
            q.setModel(Main.key("sculk"));
            q.setDamageOnHurt(false);
            x.setEquippable(q);
            x.setUnbreakable(true);
            x.addItemFlags(ItemFlag.HIDE_UNBREAKABLE, ItemFlag.HIDE_ATTRIBUTES);
            ListMultimap<Attribute, AttributeModifier> none = ImmutableListMultimap.of(Attribute.ARMOR,
                new AttributeModifier(Main.key("skin_" + slot.name().toLowerCase()), 3, AttributeModifier.Operation.ADD_NUMBER, slot.getGroup()));
            x.setAttributeModifiers(none);
        });
        return s;
    }

    /** A piece of a rig: any item, wearing the named model from the pack. */
    static ItemStack model(String model) {
        ItemStack s = new ItemStack(Material.ECHO_SHARD);
        s.editMeta((ItemMeta x) -> x.setItemModel(Main.key(model)));
        return s;
    }

    static void recipes() {
        recipe("warden_core", new String[] {"ECE", "CHC", "ECE"}, 'E', Material.ECHO_SHARD, 'C', Material.SCULK_CATALYST, 'H', Material.HEART_OF_THE_SEA);
        recipe("implant_table", new String[] {"III", "SDS", "DDD"}, 'I', Material.IRON_INGOT, 'S', Material.SCULK, 'D', Material.DEEPSLATE_TILES);
        recipe("infection_heart", new String[] {"SSS", "SCS", "SSS"}, 'S', Material.SCULK, 'C', Material.SCULK_CATALYST);
    }

    private static void recipe(String id, String[] shape, Object... in) {
        ShapedRecipe r = new ShapedRecipe(Main.key(id), byId(id)).shape(shape);
        for (int i = 0; i < in.length; i += 2) r.setIngredient((char) in[i], (Material) in[i + 1]);
        Bukkit.addRecipe(r);
    }

    private Items() {}
}

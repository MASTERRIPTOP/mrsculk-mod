package mrsculk;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

final class CoreItem extends Item {
    CoreItem(Properties p) {
        super(p);
    }

    @Override
    public void appendHoverText(ItemStack s, TooltipContext c, TooltipDisplay d, Consumer<Component> out, TooltipFlag f) {
        out.accept(Component.translatable("item.mrsculk.warden_core.hint1").withStyle(ChatFormatting.DARK_AQUA));
        out.accept(Component.translatable("item.mrsculk.warden_core.hint2").withStyle(ChatFormatting.GRAY));
    }
}

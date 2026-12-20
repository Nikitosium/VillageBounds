package hik1tka.vb.siege.drawing;

import hik1tka.vb.registry.ModItems;
import hik1tka.vb.siege.WoodMaterial;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Креслення облогової машини (балісти, катапульти, тарана). Сам предмет нічого не будує:
 * він лише зберігає стан ({@link SiegeDrawingState}), який читатиме логіка збірки.
 * <p>
 * Керування:
 * <ul>
 *   <li>Shift + ПКМ (у повітря чи по блоку) - обрати наступну машину;</li>
 *   <li>ПКМ по дошках - обрати матеріал (як у облогового верстака).</li>
 * </ul>
 * Після початку збірки (прогрес більший за 0) тип і матеріал змінити не можна.
 */
public class SiegeDrawingItem extends Item {

    public SiegeDrawingItem(Settings settings) {
        super(settings);
    }

    /** Креслення з уже обраною машиною (для креативу, команд, рецептів). */
    public static ItemStack createStack(SiegeMachineType type) {
        ItemStack stack = new ItemStack(ModItems.SIEGE_DRAWING);
        SiegeDrawingState state = SiegeDrawingState.read(stack);
        state.setType(type);
        state.write(stack);
        return stack;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);

        if (!user.isSneaking()) {
            return TypedActionResult.pass(stack);
        }

        if (!world.isClient) {
            cycleType(stack, user);
        }
        return TypedActionResult.success(stack, world.isClient);
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        PlayerEntity player = context.getPlayer();
        World world = context.getWorld();

        if (player == null) {
            return ActionResult.PASS;
        }

        if (player.isSneaking()) {
            if (!world.isClient) {
                cycleType(context.getStack(), player);
            }
            return ActionResult.success(world.isClient);
        }

        Identifier clicked = Registries.BLOCK.getId(world.getBlockState(context.getBlockPos()).getBlock());
        if (!WoodMaterial.isPlank(Registries.BLOCK.get(clicked))) {
            return ActionResult.PASS;
        }

        if (!world.isClient) {
            chooseMaterial(context.getStack(), player, clicked);
        }
        return ActionResult.success(world.isClient);
    }

    private static void cycleType(ItemStack stack, PlayerEntity player) {
        SiegeDrawingState state = SiegeDrawingState.read(stack);
        if (rejectIfStarted(state, player)) {
            return;
        }

        state.cycleType();
        state.write(stack);

        SiegeMachineType type = state.type();
        if (type != null) {
            player.sendMessage(Text.translatable("message.villagebounds.drawing.type_set", Text.translatable(type.translationKey())), true);
        }
    }

    private static void chooseMaterial(ItemStack stack, PlayerEntity player, Identifier planks) {
        SiegeDrawingState state = SiegeDrawingState.read(stack);
        if (rejectIfStarted(state, player)) {
            return;
        }

        state.setMaterial(planks);
        state.write(stack);
        player.sendMessage(Text.translatable("message.villagebounds.drawing.material_set", Registries.BLOCK.get(planks).getName()), true);
    }

    private static boolean rejectIfStarted(SiegeDrawingState state, PlayerEntity player) {
        if (!state.isStarted()) {
            return false;
        }
        player.sendMessage(Text.translatable("message.villagebounds.drawing.locked"), true);
        return true;
    }

    @Override
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        SiegeDrawingState state = SiegeDrawingState.read(stack);
        SiegeMachineType type = state.type();

        if (type == null) {
            tooltip.add(Text.translatable("tooltip.villagebounds.drawing.blank").formatted(Formatting.GRAY));
            tooltip.add(Text.translatable("tooltip.villagebounds.drawing.hint").formatted(Formatting.DARK_GRAY));
        } else {
            tooltip.add(Text.translatable("tooltip.villagebounds.drawing.machine", Text.translatable(type.translationKey())).formatted(Formatting.GRAY));
            tooltip.add(Text.translatable("tooltip.villagebounds.drawing.progress", state.progress(), state.totalStages()).formatted(Formatting.GRAY));
        }

        tooltip.add(Text.translatable("tooltip.villagebounds.drawing.material", Registries.BLOCK.get(state.material()).getName()).formatted(Formatting.GRAY));
    }

    @Override
    public boolean hasGlint(ItemStack stack) {
        return SiegeDrawingState.read(stack).isComplete() || super.hasGlint(stack);
    }
}

package hik1tka.vb.siege.workbench;

import hik1tka.vb.registry.ModItems;
import hik1tka.vb.siege.WoodMaterial;

import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.SlabBlock;
import net.minecraft.block.enums.SlabType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * Збірка облогового верстака з готової структури спеціальним інструментом (siege_tool).
 * <p>
 * Структура 3x3 (канонічно, facing = NORTH, вигляд зверху, північ угорі):
 * <pre>
 *   S  S  S
 *   S  S  S
 *   T  S  A      T = верстак (crafting table), A = ковадло, S = нижній слеб однієї деревини
 * </pre>
 * Верстак і ковадло стоять на одному краю платформи через один слеб; дивлячись на платформу
 * з цього краю ззовні, ковадло праворуч від верстака. Структуру можна повертати на 90°,
 * дзеркальна не підходить (модель несиметрична).
 * Клік інструментом по верстаку збирає: центр стає контролером, решта 8 клітинок частинами.
 * Матеріал дошок береться зі слебів (oak_slab -> oak_planks).
 */
public final class SiegeAssembly {

    /**
     * Клітинки верстака і ковадла в канонічних координатах (див. SiegeWorkbenchPartBlock).
     * Не private: SiegeWorkbenchBlock при розбиранні відновлює вихідну структуру саме за цими клітинками.
     */
    static final int TABLE_DX = -1, TABLE_DZ = 1;
    static final int ANVIL_DX = 1, ANVIL_DZ = 1;
    private static final int SLAB_CELLS = 7;

    private SiegeAssembly() {
    }

    public static void register() {
        UseBlockCallback.EVENT.register(SiegeAssembly::onUseBlock);
    }

    /** Інструмент може бути і в лівій руці, тому обробляємо все в один виклик, на головній руці. */
    private static Hand toolHand(PlayerEntity player) {
        if (player.getMainHandStack().isOf(ModItems.SIEGE_TOOL)) {
            return Hand.MAIN_HAND;
        }
        if (player.getOffHandStack().isOf(ModItems.SIEGE_TOOL)) {
            return Hand.OFF_HAND;
        }
        return null;
    }

    private static ActionResult onUseBlock(PlayerEntity player, World world, Hand hand, BlockHitResult hit) {
        if (hand != Hand.MAIN_HAND || player.isSpectator()) {
            return ActionResult.PASS;
        }

        Hand toolHand = toolHand(player);
        BlockPos table = hit.getBlockPos();

        if (toolHand == null || !world.getBlockState(table).isOf(Blocks.CRAFTING_TABLE)) {
            return ActionResult.PASS;
        }

        // Повертаємо SUCCESS з обох боків: так скасовується ванільне вікно верстака
        if (world.isClient || !(world instanceof ServerWorld serverWorld)
                || !(player instanceof ServerPlayerEntity serverPlayer)) {
            return ActionResult.SUCCESS;
        }

        Plan plan = analyze(serverWorld, serverPlayer, table);

        if (plan.error() != null) {
            serverPlayer.sendMessage(plan.error(), true);
            return ActionResult.SUCCESS;
        }

        SiegeWorkbenchBlock.assemble(serverWorld, plan.origin(), plan.facing(), plan.material(), plan.anvil());
        effects(serverWorld, plan);

        // Одноразовий інструмент: після успішної збірки зникає (у творчому не витрачається)
        if (!player.isCreative()) {
            player.getStackInHand(toolHand).decrement(1);
        }

        serverPlayer.sendMessage(Text.translatable("message.villagebounds.siege.assembled"), true);
        return ActionResult.SUCCESS;
    }

    // ---------- аналіз структури ----------

    /** anvil - реальний стан ковадла зі структури (вид/пошкодження/поворот): його ж повертаємо при розбиранні. */
    private record Plan(Direction facing, BlockPos origin, Identifier material, BlockState anvil, Text error) {
        static Plan fail(String key, Object... args) {
            return new Plan(null, null, null, null, Text.translatable("message.villagebounds.siege." + key, args));
        }
    }

    private static Plan analyze(ServerWorld world, ServerPlayerEntity player, BlockPos table) {
        // Верстак, на якому клікнули, це клітинка (TABLE_DX, TABLE_DZ). Шукаємо поворот,
        // за якого ковадло стоїть там, де йому належить.
        Direction facing = null;
        BlockPos origin = null;
        BlockState anvilState = null;

        for (Direction candidate : Direction.Type.HORIZONTAL) {
            BlockPos candidateOrigin = table.subtract(
                    SiegeWorkbenchBlock.cell(BlockPos.ORIGIN, candidate, TABLE_DX, TABLE_DZ));

            BlockState anvilCandidate = world.getBlockState(
                    SiegeWorkbenchBlock.cell(candidateOrigin, candidate, ANVIL_DX, ANVIL_DZ));
            if (anvilCandidate.isIn(BlockTags.ANVIL)) {
                facing = candidate;
                origin = candidateOrigin;
                anvilState = anvilCandidate;
                break;
            }
        }

        if (facing == null) {
            return Plan.fail("no_anvil");
        }

        Identifier material = null;
        int missing = 0;
        boolean notWooden = false;
        boolean mixed = false;

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {

                if ((dx == TABLE_DX && dz == TABLE_DZ) || (dx == ANVIL_DX && dz == ANVIL_DZ)) {
                    continue;
                }

                BlockState state = world.getBlockState(SiegeWorkbenchBlock.cell(origin, facing, dx, dz));

                if (!(state.getBlock() instanceof SlabBlock) || state.get(SlabBlock.TYPE) != SlabType.BOTTOM) {
                    missing++;
                    continue;
                }

                Identifier planks = planksOf(state);

                if (planks == null) {
                    notWooden = true;
                    continue;
                }

                if (material == null) {
                    material = planks;
                } else if (!material.equals(planks)) {
                    mixed = true;
                }
            }
        }

        if (missing > 0) {
            return Plan.fail("need_slabs", SLAB_CELLS - missing, SLAB_CELLS);
        }

        if (notWooden) {
            return Plan.fail("bad_material");
        }

        if (mixed) {
            return Plan.fail("mixed");
        }

        // Усі 9 клітинок має бути дозволено змінювати (спавн-протекшн, claim-моди тощо)
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!world.canPlayerModifyAt(player, SiegeWorkbenchBlock.cell(origin, facing, dx, dz))) {
                    return Plan.fail("protected");
                }
            }
        }

        return new Plan(facing, origin, material, anvilState, null);
    }

    /**
     * Дошки, які відповідають слебу (oak_slab -> oak_planks). Працює і для модових деревин,
     * якщо в них є пара {@code <name>_slab} / {@code <name>_planks} і дошки в тезі planks.
     */
    private static Identifier planksOf(BlockState slab) {
        Identifier id = Registries.BLOCK.getId(slab.getBlock());
        String path = id.getPath();

        if (!path.endsWith("_slab")) {
            return null;
        }

        Identifier planks = new Identifier(id.getNamespace(), path.substring(0, path.length() - "_slab".length()) + "_planks");

        if (!Registries.BLOCK.containsId(planks) || !WoodMaterial.isPlank(Registries.BLOCK.get(planks))) {
            return null;
        }

        return planks;
    }

    /**
     * Слеб, що відповідає дошкам матеріалу (oak_planks -> oak_slab): зворотне до {@link #planksOf}.
     * Збірка вимагала пару {@code <name>_slab}/{@code <name>_planks}, тож для будь-якого матеріалу
     * зі збірки слеб тут знайдеться; дубовий - лише запасний варіант (наприклад, верстак видано через /give).
     */
    static Block slabOf(Identifier planks) {
        String path = planks.getPath();
        if (path.endsWith("_planks")) {
            Identifier slab = new Identifier(planks.getNamespace(),
                    path.substring(0, path.length() - "_planks".length()) + "_slab");
            if (Registries.BLOCK.containsId(slab)) {
                return Registries.BLOCK.get(slab);
            }
        }
        return Blocks.OAK_SLAB;
    }

    private static void effects(ServerWorld world, Plan plan) {
        BlockPos center = plan.origin();

        world.playSound(null, center, SoundEvents.BLOCK_ANVIL_USE, SoundCategory.BLOCKS, 0.6f, 1.2f);
        world.playSound(null, center, SoundEvents.BLOCK_WOOD_PLACE, SoundCategory.BLOCKS, 1.0f, 0.9f);

        BlockState planksState = Registries.BLOCK.get(plan.material()).getDefaultState();

        world.spawnParticles(
                new BlockStateParticleEffect(ParticleTypes.BLOCK, planksState),
                center.getX() + 0.5, center.getY() + 0.6, center.getZ() + 0.5,
                40, 1.0, 0.3, 1.0, 0.05
        );
    }
}

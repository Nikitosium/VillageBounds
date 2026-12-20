package hik1tka.vb.poi;

import hik1tka.vb.config.VBConfig;
import hik1tka.vb.item.ProjectStorage;
import hik1tka.vb.screen.PortfolioScreenHandler;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.ai.brain.MemoryModuleType;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.GlobalPos;
import org.joml.Vector3f;

import java.util.Optional;

/**
 * Лінії з партіклів від робочого місця (job site) до жителя, який за ним закріплений.
 * <p>
 * Показуються тільки гравцеві, який зараз дивиться на території (тримає проєкт, папку чи портфель,
 * або в нього відкритий портфель): так само, як підсвічуються дзвони, ліжка й блоки професій.
 * <ul>
 *     <li>оранжева лінія: з жителем ще не торгували (досвід 0 і рівень початковий);</li>
 *     <li>зелена лінія: торгували (досвід більше 0 або рівень вище першого).</li>
 * </ul>
 * Рахується на сервері, бо досвід жителя і його JOB_SITE клієнту не синхронізуються.
 */
public final class JobSiteLinks {
    private static final DustParticleEffect NOT_TRADED = new DustParticleEffect(new Vector3f(1.0f, 0.5f, 0.0f), 1.0f);
    private static final DustParticleEffect TRADED = new DustParticleEffect(new Vector3f(0.2f, 1.0f, 0.2f), 1.0f);

    /** Відстань між частинками на лінії (блоків). */
    private static final double PARTICLE_SPACING = 1.0D;
    /** Страховка від надто довгих ліній: не більше стількох частинок на одну лінію. */
    private static final int MAX_PARTICLES_PER_LINK = 96;

    private JobSiteLinks() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            VBConfig config = VBConfig.get();

            if (!config.jobSiteLinksEnabled || server.getTicks() % config.jobSiteLinkIntervalTicks != 0) {
                return;
            }

            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                if (isViewingTerritories(player)) {
                    drawLinks(player, config);
                }
            }
        });
    }

    /** Те саме умова, за якої клієнт малює підсвічування (див. VillageBoundsClient#render). */
    private static boolean isViewingTerritories(ServerPlayerEntity player) {
        ItemStack stack = player.getMainHandStack();

        return ProjectStorage.isProject(stack)
                || ProjectStorage.isContainer(stack)
                || player.currentScreenHandler instanceof PortfolioScreenHandler;
    }

    private static void drawLinks(ServerPlayerEntity player, VBConfig config) {
        ServerWorld world = player.getServerWorld();
        Box area = player.getBoundingBox().expand(config.jobSiteLinkRadius);

        for (VillagerEntity villager : world.getEntitiesByClass(VillagerEntity.class, area, VillagerEntity::isAlive)) {
            Optional<GlobalPos> jobSite = villager.getBrain().getOptionalMemory(MemoryModuleType.JOB_SITE);

            if (jobSite.isEmpty() || !jobSite.get().getDimension().equals(world.getRegistryKey())) {
                continue;
            }

            drawLine(world, player, jobSite.get().getPos(), villager, hasTraded(villager) ? TRADED : NOT_TRADED);
        }
    }

    /** Смужка досвіду жителя не порожня або його рівень вищий за початковий. */
    public static boolean hasTraded(VillagerEntity villager) {
        return villager.getExperience() > 0 || villager.getVillagerData().getLevel() > 1;
    }

    private static void drawLine(
            ServerWorld world,
            ServerPlayerEntity player,
            BlockPos jobSite,
            VillagerEntity villager,
            DustParticleEffect effect
    ) {
        double fromX = jobSite.getX() + 0.5;
        double fromY = jobSite.getY() + 0.5;
        double fromZ = jobSite.getZ() + 0.5;

        double toX = villager.getX();
        double toY = villager.getBodyY(0.5);
        double toZ = villager.getZ();

        double length = Math.sqrt(
                (toX - fromX) * (toX - fromX)
                        + (toY - fromY) * (toY - fromY)
                        + (toZ - fromZ) * (toZ - fromZ)
        );

        int steps = Math.min(MAX_PARTICLES_PER_LINK, Math.max(1, (int) Math.ceil(length / PARTICLE_SPACING)));

        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;

            // force = true: частинки видно здалеку, а не тільки в межах 32 блоків
            world.spawnParticles(
                    player, effect, true,
                    fromX + (toX - fromX) * t,
                    fromY + (toY - fromY) * t,
                    fromZ + (toZ - fromZ) * t,
                    1, 0.0, 0.0, 0.0, 0.0
            );
        }
    }
}

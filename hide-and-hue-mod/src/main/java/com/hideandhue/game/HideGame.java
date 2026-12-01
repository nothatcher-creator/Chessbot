package com.hideandhue.game;

import com.hideandhue.HideAndHue;
import com.hideandhue.paint.DummyManager;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;
import net.minecraft.world.RaycastContext;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * One round of paint-and-seek. PAINT: hiders become blank figures and paint/pose themselves while
 * seekers are blinded and frozen. SEEK: hiders are frozen in place; seekers have a limited number of
 * lens guesses (plus free melee tags) to find them before time runs out.
 */
public final class HideGame {
    public enum Phase { IDLE, PAINT, SEEK }

    public static final double LENS_RANGE = 32.0;
    private static final Identifier FREEZE = HideAndHue.id("freeze");

    private static Phase phase = Phase.IDLE;
    private static int ticksLeft;
    private static int seekTicks;
    private static int totalPhaseTicks;
    private static final Set<UUID> seekers = new LinkedHashSet<>();
    private static final Set<UUID> hiders = new LinkedHashSet<>();
    private static final Set<UUID> found = new HashSet<>();
    private static final Map<UUID, GameMode> previousModes = new HashMap<>();
    private static final Map<UUID, Integer> guesses = new HashMap<>();
    private static final Set<UUID> chosenSeekers = new LinkedHashSet<>();
    @Nullable private static ServerBossBar bar;

    private HideGame() {}

    public static Phase phase() { return phase; }

    /** Painting and posing is allowed outside a round, or for hiders during the paint phase. */
    public static boolean canCustomize(PlayerEntity player) {
        return phase == Phase.IDLE || (phase == Phase.PAINT && hiders.contains(player.getUuid()));
    }

    public static void chooseSeekers(Collection<ServerPlayerEntity> players) {
        chosenSeekers.clear();
        players.forEach(p -> chosenSeekers.add(p.getUuid()));
    }

    // ------------------------------------------------------------------ lifecycle

    /** @return null on success, otherwise an error message. */
    @Nullable
    public static Text start(MinecraftServer server, int paintSeconds, int seekSeconds) {
        if (phase != Phase.IDLE) return Text.translatable("game.hideandhue.error.running");
        List<ServerPlayerEntity> players = server.getPlayerManager().getPlayerList().stream()
                .filter(p -> !p.isSpectator()).toList();
        if (players.size() < 2) return Text.translatable("game.hideandhue.error.players");

        List<ServerPlayerEntity> seekerList = players.stream().filter(p -> chosenSeekers.contains(p.getUuid())).toList();
        if (seekerList.isEmpty()) seekerList = List.of(players.get(server.getOverworld().random.nextInt(players.size())));
        if (seekerList.size() >= players.size()) return Text.translatable("game.hideandhue.error.no_hiders");

        seekers.clear(); hiders.clear(); found.clear(); previousModes.clear(); guesses.clear();
        seekerList.forEach(p -> seekers.add(p.getUuid()));
        bar = new ServerBossBar(Text.empty(), BossBar.Color.GREEN, BossBar.Style.NOTCHED_10);

        for (ServerPlayerEntity p : players) {
            previousModes.put(p.getUuid(), p.interactionManager.getGameMode());
            p.changeGameMode(GameMode.ADVENTURE);
            p.setHealth(p.getMaxHealth());
            bar.addPlayer(p);
            if (seekers.contains(p.getUuid())) {
                DummyManager.setActive(p, false);
                freeze(p, true);
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, paintSeconds * 20 + 40, 0, false, false));
                title(p, Text.translatable("game.hideandhue.title.seeker").formatted(Formatting.RED),
                        Text.translatable("game.hideandhue.subtitle.seeker_wait", paintSeconds));
            } else {
                hiders.add(p.getUuid());
                DummyManager.setActive(p, true);
                p.getInventory().offerOrDrop(new ItemStack(HideAndHue.PAINT_BRUSH));
                title(p, Text.translatable("game.hideandhue.title.hider").formatted(Formatting.GREEN),
                        Text.translatable("game.hideandhue.subtitle.hider", paintSeconds));
            }
        }
        phase = Phase.PAINT;
        ticksLeft = totalPhaseTicks = paintSeconds * 20;
        seekTicks = seekSeconds * 20;
        broadcast(server, Text.translatable("game.hideandhue.started", hiders.size(), names(server, seekers))
                .formatted(Formatting.AQUA));
        updateBar(server);
        return null;
    }

    private static void beginSeek(MinecraftServer server) {
        phase = Phase.SEEK;
        ticksLeft = totalPhaseTicks = seekTicks;
        int allowance = hiders.size() + 4;
        forEachOnline(server, seekers, p -> {
            freeze(p, false);
            p.removeStatusEffect(StatusEffects.BLINDNESS);
            p.getInventory().offerOrDrop(new ItemStack(HideAndHue.SEEKER_LENS));
            guesses.put(p.getUuid(), allowance);
            title(p, Text.translatable("game.hideandhue.title.seek").formatted(Formatting.RED),
                    Text.translatable("game.hideandhue.subtitle.seek", allowance));
        });
        forEachOnline(server, hiders, p -> {
            freeze(p, true);
            title(p, Text.translatable("game.hideandhue.title.freeze").formatted(Formatting.GOLD),
                    Text.translatable("game.hideandhue.subtitle.freeze"));
        });
        playToAll(server, SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 0.5f, 1.4f);
    }

    public static void stop(MinecraftServer server) {
        if (phase != Phase.IDLE) end(server, null);
    }

    /** @param hidersWin null = cancelled */
    private static void end(MinecraftServer server, @Nullable Boolean hidersWin) {
        List<UUID> survivors = hiders.stream().filter(id -> !found.contains(id)).toList();
        Set<UUID> everyone = new LinkedHashSet<>(previousModes.keySet());
        if (hidersWin != null) {
            Text titleText = Text.translatable(hidersWin ? "game.hideandhue.win.hiders" : "game.hideandhue.win.seekers")
                    .formatted(hidersWin ? Formatting.GREEN : Formatting.RED);
            Text sub = survivors.isEmpty() ? Text.translatable("game.hideandhue.win.none_left")
                    : Text.translatable("game.hideandhue.win.survivors", names(server, survivors));
            forEachOnline(server, everyone, p -> title(p, titleText, sub));
            broadcast(server, titleText.copy().append(Text.literal(" — ")).append(sub));
            playToAll(server, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        } else {
            broadcast(server, Text.translatable("game.hideandhue.cancelled").formatted(Formatting.GRAY));
        }
        forEachOnline(server, everyone, HideGame::restore);
        if (bar != null) bar.clearPlayers();
        bar = null;
        seekers.clear(); hiders.clear(); found.clear(); previousModes.clear(); guesses.clear();
        phase = Phase.IDLE;
    }

    private static void restore(ServerPlayerEntity p) {
        freeze(p, false);
        p.removeStatusEffect(StatusEffects.BLINDNESS);
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (s.isOf(HideAndHue.PAINT_BRUSH) || s.isOf(HideAndHue.SEEKER_LENS)) inv.setStack(i, ItemStack.EMPTY);
        }
        if (hiders.contains(p.getUuid())) DummyManager.setActive(p, false);
        GameMode mode = previousModes.get(p.getUuid());
        if (mode != null) p.changeGameMode(mode);
        if (bar != null) bar.removePlayer(p);
    }

    // ------------------------------------------------------------------ ticking

    private static void tick(MinecraftServer server) {
        if (phase == Phase.IDLE) return;
        ticksLeft--;
        if (ticksLeft % 20 == 0) {
            int secs = ticksLeft / 20;
            if (secs > 0 && secs <= 5) playToAll(server, SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1f, 1.2f);
            updateBar(server);
        }
        if (phase == Phase.SEEK && remainingHiders() == 0) {
            end(server, false);
        } else if (ticksLeft <= 0) {
            if (phase == Phase.PAINT) beginSeek(server);
            else end(server, true);
        }
    }

    private static long remainingHiders() {
        return hiders.stream().filter(id -> !found.contains(id)).count();
    }

    private static void updateBar(MinecraftServer server) {
        if (bar == null) return;
        int secs = Math.max(0, ticksLeft / 20);
        String clock = String.format("%d:%02d", secs / 60, secs % 60);
        if (phase == Phase.PAINT) {
            bar.setName(Text.translatable("game.hideandhue.bar.paint", clock));
            bar.setColor(BossBar.Color.GREEN);
        } else {
            bar.setName(Text.translatable("game.hideandhue.bar.seek", clock, remainingHiders()));
            bar.setColor(BossBar.Color.RED);
        }
        bar.setPercent(totalPhaseTicks == 0 ? 0f : Math.max(0f, ticksLeft / (float) totalPhaseTicks));
    }

    // ------------------------------------------------------------------ seeking

    /** Seeker used the lens: look for a hider along their line of sight; a miss costs a guess. */
    public static void useLens(ServerPlayerEntity seeker) {
        if (phase != Phase.SEEK || !seekers.contains(seeker.getUuid())) {
            seeker.sendMessage(Text.translatable("game.hideandhue.lens.idle"), true);
            return;
        }
        int left = guesses.getOrDefault(seeker.getUuid(), 0);
        if (left <= 0) {
            seeker.sendMessage(Text.translatable("game.hideandhue.lens.empty").formatted(Formatting.RED), true);
            return;
        }
        ServerPlayerEntity target = lookTarget(seeker);
        if (target != null) {
            markFound(target, seeker);
        } else {
            guesses.put(seeker.getUuid(), --left);
            seeker.sendMessage(Text.translatable("game.hideandhue.lens.miss", left).formatted(Formatting.GOLD), true);
            seeker.playSoundToPlayer(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), SoundCategory.PLAYERS, 1f, 0.6f);
        }
    }

    @Nullable
    private static ServerPlayerEntity lookTarget(ServerPlayerEntity seeker) {
        Vec3d start = seeker.getEyePos();
        Vec3d dir = seeker.getRotationVec(1f);
        Vec3d end = start.add(dir.multiply(LENS_RANGE));
        HitResult blockHit = seeker.getWorld().raycast(new RaycastContext(start, end,
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, seeker));
        if (blockHit.getType() != HitResult.Type.MISS) end = blockHit.getPos();
        Box box = seeker.getBoundingBox().stretch(end.subtract(start)).expand(1.0);
        EntityHitResult hit = ProjectileUtil.raycast(seeker, start, end, box,
                e -> e instanceof ServerPlayerEntity p && isHiding(p), start.squaredDistanceTo(end));
        return hit != null && hit.getEntity() instanceof ServerPlayerEntity p ? p : null;
    }

    private static boolean isHiding(PlayerEntity p) {
        return hiders.contains(p.getUuid()) && !found.contains(p.getUuid()) && !p.isSpectator();
    }

    private static void markFound(ServerPlayerEntity hider, @Nullable ServerPlayerEntity seeker) {
        if (!isHiding(hider)) return;
        found.add(hider.getUuid());
        MinecraftServer server = hider.getServer();
        ServerWorld world = hider.getServerWorld();
        world.spawnParticles(ParticleTypes.TOTEM_OF_UNDYING, hider.getX(), hider.getY() + 0.5, hider.getZ(),
                40, 0.3, 0.5, 0.3, 0.3);
        world.playSound(null, hider.getBlockPos(), SoundEvents.ENTITY_FIREWORK_ROCKET_BLAST, SoundCategory.PLAYERS, 1f, 1f);
        freeze(hider, false);
        DummyManager.setActive(hider, false);
        hider.changeGameMode(GameMode.SPECTATOR);
        title(hider, Text.translatable("game.hideandhue.title.found").formatted(Formatting.RED), Text.empty());
        if (server != null) {
            broadcast(server, seeker == null
                    ? Text.translatable("game.hideandhue.out", hider.getDisplayName()).formatted(Formatting.YELLOW)
                    : Text.translatable("game.hideandhue.found", hider.getDisplayName(), seeker.getDisplayName())
                    .formatted(Formatting.YELLOW));
            updateBar(server);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static void freeze(ServerPlayerEntity p, boolean frozen) {
        for (var attribute : List.of(EntityAttributes.GENERIC_MOVEMENT_SPEED, EntityAttributes.GENERIC_JUMP_STRENGTH)) {
            EntityAttributeInstance inst = p.getAttributeInstance(attribute);
            if (inst == null) continue;
            inst.removeModifier(FREEZE);
            if (frozen) {
                inst.addTemporaryModifier(new EntityAttributeModifier(FREEZE, -1.0,
                        EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            }
        }
    }

    private static void title(ServerPlayerEntity p, Text title, Text subtitle) {
        p.networkHandler.sendPacket(new TitleFadeS2CPacket(5, 50, 15));
        p.networkHandler.sendPacket(new SubtitleS2CPacket(subtitle));
        p.networkHandler.sendPacket(new TitleS2CPacket(title));
    }

    private static void broadcast(MinecraftServer server, Text text) {
        server.getPlayerManager().broadcast(text, false);
    }

    private static void playToAll(MinecraftServer server, SoundEvent sound, float volume, float pitch) {
        forEachOnline(server, previousModes.keySet(), p -> p.playSoundToPlayer(sound, SoundCategory.MASTER, volume, pitch));
    }

    private static void forEachOnline(MinecraftServer server, Collection<UUID> ids,
                                      java.util.function.Consumer<ServerPlayerEntity> action) {
        for (UUID id : List.copyOf(ids)) {
            ServerPlayerEntity p = server.getPlayerManager().getPlayer(id);
            if (p != null) action.accept(p);
        }
    }

    private static Text names(MinecraftServer server, Collection<UUID> ids) {
        List<String> list = new ArrayList<>();
        forEachOnline(server, ids, p -> list.add(p.getName().getString()));
        return Text.literal(String.join(", ", list));
    }

    private static boolean isParticipant(Entity e) {
        return phase != Phase.IDLE && previousModes.containsKey(e.getUuid());
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(HideGame::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(HideGame::stop);

        // Nobody gets hurt during a round (except falling out of the world).
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
                !isParticipant(entity) || source.isOf(DamageTypes.OUT_OF_WORLD));

        // Tagging a hider in melee always counts and costs no guess.
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (!world.isClient && phase == Phase.SEEK && seekers.contains(player.getUuid())
                    && entity instanceof ServerPlayerEntity hider && isHiding(hider)) {
                markFound(hider, (ServerPlayerEntity) player);
            }
            return ActionResult.PASS;
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity p && isParticipant(p) && isHiding(p)) markFound(p, null);
        });

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayerEntity p = handler.player;
            if (!isParticipant(p)) return;
            restore(p);
            previousModes.remove(p.getUuid());
            seekers.remove(p.getUuid());
            hiders.remove(p.getUuid());
            if (seekers.isEmpty() || remainingHiders() == 0) end(server, seekers.isEmpty());
        });
    }
}

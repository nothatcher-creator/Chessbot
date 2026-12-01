package com.mechachameleon.entity;

import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.*;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.SpiderNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * A robotic chameleon. Features:
 * <ul>
 *   <li>Active camouflage: its hull colour slowly shifts to match the block it stands on.</li>
 *   <li>Cloaking: after standing still for a couple of seconds it fades almost invisible.
 *       Attacks launched from (or just after) cloak are "ambushes" and deal double damage.</li>
 *   <li>Grapple tongue: lashes targets 3-12 blocks away, damaging them and yanking them in.</li>
 *   <li>Climbs walls like a spider.</li>
 *   <li>Tame with iron ingots, repair with redstone, right-click to sit/stand.</li>
 * </ul>
 */
public class MechaChameleonEntity extends TameableEntity {
    private static final TrackedData<Integer> CAMO_COLOR =
            DataTracker.registerData(MechaChameleonEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> CLOAKED =
            DataTracker.registerData(MechaChameleonEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> CLIMBING =
            DataTracker.registerData(MechaChameleonEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Integer> TONGUE_TARGET =
            DataTracker.registerData(MechaChameleonEntity.class, TrackedDataHandlerRegistry.INTEGER);

    public static final int TONGUE_DURATION = 10;
    private static final int TONGUE_HIT_TICK = 5;
    private static final int TONGUE_COOLDOWN = 50;
    private static final int TICKS_TO_CLOAK = 40;
    private static final int AMBUSH_WINDOW = 30;
    private static final int DEFAULT_COLOR = 0x8A9299;

    // server-side state
    private int stillTicks;
    private int ticksSinceCloaked = 1000;
    private int tongueTicks;
    private int tongueCooldown;
    private boolean tongueAmbush;

    // client-side smoothed visuals
    private float camoR = 0.55f, camoG = 0.57f, camoB = 0.6f;
    private float prevCamoR = camoR, prevCamoG = camoG, prevCamoB = camoB;
    private float cloakAlpha = 1f, prevCloakAlpha = 1f;
    private int tongueAnim, prevTongueAnim;

    public MechaChameleonEntity(EntityType<? extends TameableEntity> type, World world) {
        super(type, world);
        this.setTamed(false, false);
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return MobEntity.createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 40.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.27)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 6.0)
                .add(EntityAttributes.GENERIC_ARMOR, 8.0)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.5)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 24.0);
    }

    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        builder.add(CAMO_COLOR, DEFAULT_COLOR);
        builder.add(CLOAKED, false);
        builder.add(CLIMBING, false);
        builder.add(TONGUE_TARGET, -1);
    }

    @Override
    protected void initGoals() {
        this.goalSelector.add(1, new SwimGoal(this));
        this.goalSelector.add(2, new SitGoal(this));
        this.goalSelector.add(3, new MeleeAttackGoal(this, 1.15, true));
        this.goalSelector.add(6, new FollowOwnerGoal(this, 1.1, 8.0f, 3.0f));
        this.goalSelector.add(8, new WanderAroundFarGoal(this, 0.8));
        this.goalSelector.add(10, new LookAtEntityGoal(this, PlayerEntity.class, 8.0f));
        this.goalSelector.add(10, new LookAroundGoal(this));

        this.targetSelector.add(1, new TrackOwnerAttackerGoal(this));
        this.targetSelector.add(2, new AttackWithOwnerGoal(this));
        this.targetSelector.add(3, new RevengeGoal(this));
        this.targetSelector.add(4, new ActiveTargetGoal<>(this, HostileEntity.class, 10, true, false,
                target -> this.isTamed() && !(target instanceof CreeperEntity)));
    }

    @Override
    protected EntityNavigation createNavigation(World world) {
        return new SpiderNavigation(this, world);
    }

    // ---------------------------------------------------------------- ticking

    @Override
    public void tick() {
        super.tick();
        World world = this.getWorld();
        if (world.isClient) {
            clientTick();
            return;
        }

        this.dataTracker.set(CLIMBING, this.horizontalCollision);

        boolean moving = this.getVelocity().horizontalLengthSquared() > 2.5E-4
                || this.tongueTicks > 0 || this.handSwinging;
        this.stillTicks = moving ? 0 : this.stillTicks + 1;
        boolean shouldCloak = this.stillTicks > TICKS_TO_CLOAK;
        if (shouldCloak != this.isCloaked()) {
            this.dataTracker.set(CLOAKED, shouldCloak);
            this.playSound(shouldCloak ? SoundEvents.BLOCK_BEACON_DEACTIVATE : SoundEvents.BLOCK_BEACON_ACTIVATE,
                    0.35f, 1.9f);
        }
        this.ticksSinceCloaked = this.isCloaked() ? 0 : this.ticksSinceCloaked + 1;

        if (this.age % 10 == 0) {
            updateCamouflage();
        }
    }

    private void updateCamouflage() {
        BlockPos pos = this.getBlockPos().down();
        for (int i = 0; i < 2; i++) {
            BlockState state = this.getWorld().getBlockState(pos);
            MapColor color = state.getMapColor(this.getWorld(), pos);
            if (color != MapColor.CLEAR) {
                this.dataTracker.set(CAMO_COLOR, color.color);
                return;
            }
            pos = pos.down();
        }
    }

    private void clientTick() {
        int c = this.dataTracker.get(CAMO_COLOR);
        prevCamoR = camoR;
        prevCamoG = camoG;
        prevCamoB = camoB;
        camoR += (((c >> 16) & 0xFF) / 255f - camoR) * 0.08f;
        camoG += (((c >> 8) & 0xFF) / 255f - camoG) * 0.08f;
        camoB += ((c & 0xFF) / 255f - camoB) * 0.08f;

        prevCloakAlpha = cloakAlpha;
        float targetAlpha = isCloaked() ? 0.12f : 1f;
        cloakAlpha += (targetAlpha - cloakAlpha) * (isCloaked() ? 0.06f : 0.25f);

        prevTongueAnim = tongueAnim;
        tongueAnim = this.dataTracker.get(TONGUE_TARGET) != -1 ? Math.min(tongueAnim + 1, TONGUE_DURATION) : 0;
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (tongueCooldown > 0) tongueCooldown--;

        if (tongueTicks > 0) {
            tongueTicks--;
            Entity e = this.getWorld().getEntityById(this.dataTracker.get(TONGUE_TARGET));
            if (tongueTicks == TONGUE_DURATION - TONGUE_HIT_TICK && e instanceof LivingEntity target && target.isAlive()) {
                float damage = tongueAmbush ? 8f : 4f;
                if (target.damage(this.getDamageSources().mobAttack(this), damage)) {
                    Vec3d pull = this.getPos().subtract(target.getPos()).multiply(1, 0, 1).normalize()
                            .multiply(tongueAmbush ? 1.6 : 1.1);
                    target.addVelocity(pull.x, 0.4, pull.z);
                    target.velocityModified = true;
                }
            }
            if (tongueTicks == 0) {
                this.dataTracker.set(TONGUE_TARGET, -1);
            }
            return;
        }

        LivingEntity target = this.getTarget();
        if (target != null && target.isAlive() && tongueCooldown == 0 && !this.isSitting()) {
            double distSq = this.squaredDistanceTo(target);
            if (distSq > 9.0 && distSq < 144.0 && this.canSee(target)) {
                tongueAmbush = isAmbushing();
                tongueTicks = TONGUE_DURATION;
                tongueCooldown = TONGUE_COOLDOWN;
                this.stillTicks = 0;
                this.getLookControl().lookAt(target, 90f, 90f);
                this.dataTracker.set(TONGUE_TARGET, target.getId());
                this.playSound(SoundEvents.ENTITY_FROG_TONGUE, 1.2f, 0.6f);
                this.playSound(SoundEvents.BLOCK_PISTON_EXTEND, 0.5f, 1.6f);
            }
        }
    }

    // ---------------------------------------------------------------- combat

    private boolean isAmbushing() {
        return this.ticksSinceCloaked < AMBUSH_WINDOW;
    }

    @Override
    public boolean tryAttack(Entity target) {
        float damage = (float) this.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        boolean ambush = isAmbushing();
        if (ambush) damage *= 2f;
        boolean hit = target.damage(this.getDamageSources().mobAttack(this), damage);
        if (hit) {
            if (target instanceof LivingEntity living) {
                float yawRad = this.getYaw() * MathHelper.RADIANS_PER_DEGREE;
                living.takeKnockback(ambush ? 1.0 : 0.5, MathHelper.sin(yawRad), -MathHelper.cos(yawRad));
            }
            this.playSound(SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 0.8f, ambush ? 0.7f : 1.3f);
            this.onAttacking(target);
        }
        this.stillTicks = 0;
        return hit;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (this.isInvulnerableTo(source)) return false;
        this.stillTicks = 0;
        if (!this.getWorld().isClient) this.setSitting(false);
        return super.damage(source, amount);
    }

    // ---------------------------------------------------------------- taming / interaction

    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        ItemStack stack = player.getStackInHand(hand);
        World world = this.getWorld();

        if (!this.isTamed()) {
            if (stack.isOf(Items.IRON_INGOT)) {
                stack.decrementUnlessCreative(1, player);
                if (!world.isClient) {
                    if (this.random.nextInt(3) == 0) {
                        this.setOwner(player);
                        this.navigation.stop();
                        this.setTarget(null);
                        this.setSitting(true);
                        world.sendEntityStatus(this, EntityStatuses.ADD_POSITIVE_PLAYER_REACTION_PARTICLES);
                    } else {
                        world.sendEntityStatus(this, EntityStatuses.ADD_NEGATIVE_PLAYER_REACTION_PARTICLES);
                    }
                }
                return ActionResult.success(world.isClient);
            }
            return super.interactMob(player, hand);
        }

        if (stack.isOf(Items.REDSTONE) && this.getHealth() < this.getMaxHealth()) {
            stack.decrementUnlessCreative(1, player);
            if (!world.isClient) {
                this.heal(6f);
                this.playSound(SoundEvents.BLOCK_ANVIL_USE, 0.4f, 1.8f);
            }
            return ActionResult.success(world.isClient);
        }

        if (this.isOwner(player)) {
            if (!world.isClient) {
                this.setSitting(!this.isSitting());
                this.jumping = false;
                this.navigation.stop();
                this.setTarget(null);
            }
            return ActionResult.success(world.isClient);
        }
        return super.interactMob(player, hand);
    }

    @Override
    public boolean isBreedingItem(ItemStack stack) {
        return false;
    }

    @Nullable
    @Override
    public PassiveEntity createChild(ServerWorld world, PassiveEntity entity) {
        return null;
    }

    // ---------------------------------------------------------------- climbing

    @Override
    public boolean isClimbing() {
        return this.dataTracker.get(CLIMBING);
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        // Magnetic feet + shock absorbers: falls hurt much less.
        return super.handleFallDamage(Math.max(0, fallDistance - 6f), damageMultiplier * 0.5f, source);
    }

    // ---------------------------------------------------------------- persistence

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        nbt.putInt("CamoColor", this.dataTracker.get(CAMO_COLOR));
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        if (nbt.contains("CamoColor")) this.dataTracker.set(CAMO_COLOR, nbt.getInt("CamoColor"));
    }

    // ---------------------------------------------------------------- sounds

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.BLOCK_COMPARATOR_CLICK;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.ENTITY_IRON_GOLEM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.ENTITY_IRON_GOLEM_DEATH;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        this.playSound(SoundEvents.ENTITY_IRON_GOLEM_STEP, 0.25f, 1.6f);
    }

    @Override
    protected float getSoundVolume() {
        return 0.6f;
    }

    // ---------------------------------------------------------------- client accessors

    public boolean isCloaked() {
        return this.dataTracker.get(CLOAKED);
    }

    /** @return packed 0xRRGGBB hull colour, interpolated for smooth rendering. */
    public int getCamoColor(float tickDelta) {
        int r = (int) (MathHelper.lerp(tickDelta, prevCamoR, camoR) * 255f);
        int g = (int) (MathHelper.lerp(tickDelta, prevCamoG, camoG) * 255f);
        int b = (int) (MathHelper.lerp(tickDelta, prevCamoB, camoB) * 255f);
        return (MathHelper.clamp(r, 0, 255) << 16) | (MathHelper.clamp(g, 0, 255) << 8) | MathHelper.clamp(b, 0, 255);
    }

    public float getCloakAlpha(float tickDelta) {
        return MathHelper.lerp(tickDelta, prevCloakAlpha, cloakAlpha);
    }

    /** @return tongue length in blocks (0 when retracted). */
    public float getTongueLength(float tickDelta) {
        Entity target = this.getWorld().getEntityById(this.dataTracker.get(TONGUE_TARGET));
        if (target == null) return 0f;
        float progress = MathHelper.lerp(tickDelta, prevTongueAnim, tongueAnim) / TONGUE_DURATION;
        double distance = this.getEyePos().distanceTo(target.getPos().add(0, target.getHeight() * 0.5, 0)) - 0.6;
        return (float) Math.max(0, distance * MathHelper.sin(progress * MathHelper.PI));
    }
}

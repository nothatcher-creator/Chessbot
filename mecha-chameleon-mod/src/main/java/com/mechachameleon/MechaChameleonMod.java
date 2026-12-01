package com.mechachameleon;

import com.mechachameleon.entity.MechaChameleonEntity;
import com.mechachameleon.item.CamoCoreItem;
import com.mechachameleon.item.ChassisItem;
import com.mechachameleon.morph.ChameleonMorph;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnLocationTypes;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.SpawnEggItem;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.BiomeKeys;

public class MechaChameleonMod implements ModInitializer {
    public static final String MOD_ID = "mechachameleon";

    public static final EntityType<MechaChameleonEntity> MECHA_CHAMELEON = Registry.register(
            Registries.ENTITY_TYPE,
            id("mecha_chameleon"),
            EntityType.Builder.create(MechaChameleonEntity::new, SpawnGroup.CREATURE)
                    .dimensions(0.9f, 0.85f)
                    .eyeHeight(0.7f)
                    .maxTrackingRange(10)
                    .build("mecha_chameleon"));

    public static final Item MECHA_CHAMELEON_SPAWN_EGG = Registry.register(
            Registries.ITEM,
            id("mecha_chameleon_spawn_egg"),
            new SpawnEggItem(MECHA_CHAMELEON, 0x5B6770, 0x2FE6C8, new Item.Settings()));

    public static final Item CAMO_CORE = Registry.register(
            Registries.ITEM,
            id("camo_core"),
            new CamoCoreItem(new Item.Settings().maxDamage(8).rarity(Rarity.RARE)));

    public static final Item CHAMELEON_CHASSIS = Registry.register(
            Registries.ITEM,
            id("chameleon_chassis"),
            new ChassisItem(new Item.Settings().maxCount(1).rarity(Rarity.EPIC)));

    public static Identifier id(String path) {
        return Identifier.of(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(MECHA_CHAMELEON, MechaChameleonEntity.createAttributes());

        SpawnRestriction.register(MECHA_CHAMELEON, SpawnLocationTypes.ON_GROUND,
                Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, AnimalEntity::isValidNaturalSpawn);
        BiomeModifications.addSpawn(
                BiomeSelectors.includeByKey(BiomeKeys.JUNGLE, BiomeKeys.SPARSE_JUNGLE, BiomeKeys.BAMBOO_JUNGLE),
                SpawnGroup.CREATURE, MECHA_CHAMELEON, 8, 1, 2);

        ItemGroupEvents.modifyEntriesEvent(ItemGroups.SPAWN_EGGS).register(e -> e.add(MECHA_CHAMELEON_SPAWN_EGG));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(e -> {
            e.add(CAMO_CORE);
            e.add(CHAMELEON_CHASSIS);
        });

        ChameleonMorph.init();
    }
}

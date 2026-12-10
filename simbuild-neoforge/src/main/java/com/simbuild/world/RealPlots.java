package com.simbuild.world;

import com.google.gson.JsonObject;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.FurnitureCatalog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.*;

/** Picks catalog builds (Town Pack shops and houses, Perth landmarks...) for real OpenStreetMap buildings. */
public final class RealPlots {
    private RealPlots() {}

    private static final Direction[] DIRS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    static boolean houseLike(String type) {
        return switch (type) {
            case "house", "detached", "bungalow", "semidetached_house", "residential", "terrace", "farm", "cabin", "yes" -> true;
            default -> false;
        };
    }

    private static String tag(JsonObject t, String k) {
        return t != null && t.has(k) && t.get(k).isJsonPrimitive() ? t.get(k).getAsString().toLowerCase(Locale.ROOT) : "";
    }

    /** Catalog builds that could stand in for this building, best first. Empty: keep the plain box. */
    static List<String> candidates(String type, JsonObject tags, JsonObject poi) {
        String name = tag(tags, "name") + " " + tag(poi, "name");
        // landmarks by name
        if (name.contains("mcmartin")) return List.of("pp_mcmartin_house");
        if (name.contains("inge-va") || name.contains("inge va")) return List.of("pp_inge_va");
        if (name.contains("code") && name.contains("mill")) return List.of("pp_codes_mill");
        if (name.contains("matheson")) return List.of("pp_matheson_house_museum");
        if (name.contains("court house") || name.contains("courthouse") || name.contains("gaol")) return List.of("pp_district_court_house_and_gaol");

        String amenity = tag(tags, "amenity"), shop = tag(tags, "shop");
        if (amenity.isEmpty()) amenity = tag(poi, "amenity");
        if (shop.isEmpty()) shop = tag(poi, "shop");
        String cuisine = tag(tags, "cuisine") + tag(poi, "cuisine");
        switch (amenity) {
            case "bank" -> { return List.of("tp_bank"); }
            case "pharmacy" -> { return List.of("tp_pharmacy"); }
            case "fuel" -> { return List.of("tp_gas_station"); }
            case "restaurant", "fast_food" -> { return cuisine.contains("pizza") ? List.of("tp_pizza_place", "tp_diner") : List.of("tp_diner", "tp_pizza_place"); }
            case "cafe", "pub", "bar" -> { return List.of("tp_diner"); }
            case "place_of_worship" -> { return List.of("pp_gothic_stone_church"); }
            case "fire_station" -> { return List.of("pp_old_fire_hall"); }
            case "courthouse" -> { return List.of("pp_district_court_house_and_gaol"); }
            case "townhall", "library", "post_office" -> { return List.of("tp_bank", "tp_corner_store"); }
            default -> {}
        }
        if ("museum".equals(tag(tags, "tourism")) || "museum".equals(tag(poi, "tourism"))) return List.of("pp_matheson_house_museum");
        if ("station".equals(tag(tags, "railway")) || "station".equals(tag(poi, "railway"))) return List.of("pp_stone_railway_station");
        switch (shop) {
            case "" -> {}
            case "chemist" -> { return List.of("tp_pharmacy"); }
            case "hairdresser", "barber", "beauty" -> { return List.of("tp_barber_shop"); }
            case "convenience", "supermarket", "general", "variety_store", "kiosk", "alcohol", "bakery", "deli" -> { return List.of("tp_corner_store"); }
            default -> { return List.of("tp_corner_store", "tp_barber_shop", "tp_pharmacy", "tp_diner"); }
        }
        return switch (type) {
            case "church", "chapel", "cathedral" -> List.of("pp_gothic_stone_church");
            case "fire_station" -> List.of("pp_old_fire_hall");
            case "train_station" -> List.of("pp_stone_railway_station");
            case "retail", "commercial", "kiosk" -> List.of("tp_corner_store", "tp_diner", "tp_pharmacy", "tp_barber_shop", "tp_bank");
            case "house", "detached", "bungalow", "farm", "cabin" -> List.of("tp_bungalow", "tp_two_storey_house", "tp_duplex");
            case "semidetached_house" -> List.of("tp_duplex", "tp_two_storey_house");
            case "terrace" -> List.of("tp_townhouse_row", "tp_duplex");
            case "apartments", "dormitory" -> List.of("tp_apartment_block", "tp_townhouse_row");
            case "residential", "yes" -> List.of("tp_bungalow", "tp_two_storey_house", "tp_duplex");
            case "garage" -> List.of("tp_garage_workshop", "cp_sectional_door_garage", "cp_carriage_house_garage");
            case "garages" -> List.of("cp_double_garage_up_and_over", "cp_carriage_house_garage");
            case "shed", "hut" -> List.of("tp_garden_shed");
            default -> List.of();
        };
    }

    /** Real buildings your own builds can stand in for: houses and garages. */
    static boolean mineFits(String type) {
        return houseLike(type) || type.equals("garage") || type.equals("garages") || type.equals("carport");
    }

    /** Whether this building is one of the ones that becomes yours (a few = 1 in 8, some = 1 in 3, or all that fit). */
    static boolean chance(int mode, long id) {
        long h = (id * 0x9E3779B97F4A7C15L) >>> 40;
        return switch (mode) {
            case RealSettings.Options.MINE_FEW -> h % 8 == 0;
            case RealSettings.Options.MINE_SOME -> h % 3 == 0;
            case RealSettings.Options.MINE_ALL -> true;
            default -> false;
        };
    }

    /**
     * Your builds that can stand in for a real house or garage: the My House set (not the whole lot, which brings its
     * own street) and LittleTiles builds you've imported that are at least house-sized on the ground.
     */
    static List<String> mine() {
        List<String> out = new ArrayList<>();
        for (Furniture f : FurnitureCatalog.all()) {
            if (f.mount != Furniture.Mount.FLOOR || !f.detailed()) continue;
            boolean myHouse = "My House".equals(f.group) && !f.id.endsWith("_lot");
            boolean imported = f.id.startsWith("user_") && f.width() * f.depth() >= 16 && f.height() >= 3;
            if (myHouse || imported) out.add(f.id);
        }
        return out;
    }

    /** Where a chosen build goes, relative to the plot's centre: its origin, facing and footprint. */
    record Fit(String id, int facing, int ox, int oz, int x0, int z0, int x1, int z1) {}

    interface CellTest { boolean ok(int x, int z); }

    private static final Map<String, int[]> FOOTPRINTS = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The best build that fits a plot {@code bw} x {@code bd}, turned so its front faces the road
     * ({@code road}: 0-3 = N E S W), or null. Builds may spill a little past the real outline, but not
     * onto roads or other buildings.
     */
    static Fit fit(List<String> candidates, int bw, int bd, int road, long seed, CellTest free) {
        Fit best = null;
        double bestScore = Double.MAX_VALUE;
        int rank = 0;
        for (String id : candidates) {
            rank++;
            Furniture f = FurnitureCatalog.byId(id);
            if (f == null || f.mount != Furniture.Mount.FLOOR) continue;
            // the viewer looks the opposite way to the front, so the front faces the road
            // (builds made with their front on the far side are turned round)
            Direction facing = f.frontAway ? DIRS[road] : DIRS[road].getOpposite();
            int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
            int[] box = FOOTPRINTS.computeIfAbsent(id + "@" + road, k -> {
                int a0 = Integer.MAX_VALUE, a1 = Integer.MIN_VALUE, b0 = Integer.MAX_VALUE, b1 = Integer.MIN_VALUE;
                for (BlockPos c : f.cells(BlockPos.ZERO, facing)) {
                    a0 = Math.min(a0, c.getX()); a1 = Math.max(a1, c.getX());
                    b0 = Math.min(b0, c.getZ()); b1 = Math.max(b1, c.getZ());
                }
                return new int[]{a0, b0, a1, b1};
            });
            x0 = box[0]; z0 = box[1]; x1 = box[2]; z1 = box[3];
            int w = x1 - x0 + 1, d = z1 - z0 + 1;
            if (w > bw + 6 || d > bd + 6) continue;          // much bigger than the real building
            if ((double) w * d < 0.35 * bw * bd) continue;   // far too small to stand in for it
            int ox = -(x0 + x1) / 2, oz = -(z0 + z1) / 2;
            boolean clear = true;
            for (int x = x0 + ox; x <= x1 + ox && clear; x++)
                for (int z = z0 + oz; z <= z1 + oz; z++) if (!free.ok(x, z)) { clear = false; break; }
            if (!clear) continue;
            long h = (seed ^ id.hashCode()) * 0x9E3779B97F4A7C15L;
            double score = Math.abs(w - bw) + Math.abs(d - bd) + rank * 0.5 + Math.floorMod(h >>> 33, 5);
            if (score < bestScore) {
                bestScore = score;
                best = new Fit(id, index(facing), ox, oz, x0 + ox, z0 + oz, x1 + ox, z1 + oz);
            }
        }
        return best;
    }

    static int index(Direction d) {
        for (int i = 0; i < 4; i++) if (DIRS[i] == d) return i;
        return 2;
    }
}

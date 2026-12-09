package com.simbuild.build;

import com.simbuild.furniture.BlockFurniture;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.FurnitureCatalog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.DoorBlock;

import java.util.*;

/**
 * Room presets: fill a room with furniture that suits it. Big pieces go first, backs to the walls,
 * keeping a walkway in front of everything and doorways clear; tables and rugs go in the middle.
 */
public final class Furnisher {
    private Furnisher() {}

    /** Each slot lists alternatives (first that fits wins); slots are tried in order. */
    public enum Preset {
        BEDROOM("Bedroom", new String[][]{{"double_bed", "single_bed", "bunk_bed"}, {"wardrobe"}, {"nightstand"}, {"dresser", "vanity"},
                {"floor_lamp"}, {"desk"}, {"bookcase", "toy_chest"}, {"big_plant"}}, new String[][]{{"rug"}}),
        LIVING("Living room", new String[][]{{"sofa", "corner_sofa", "modern_sofa", "fabric_sofa", "loveseat"}, {"tv"}, {"armchair", "recliner"},
                {"bookcase"}, {"fireplace"}, {"floor_lamp"}, {"tall_clock", "big_plant"}, {"side_table"}, {"armchair", "beanbag"}, {"big_plant"}},
                new String[][]{{"coffee_table", "glass_table"}, {"rug"}}),
        KITCHEN("Kitchen", new String[][]{{"fridge"}, {"stove", "oven"}, {"sink"}, {"counter_3", "counter"}, {"counter"}, {"pantry"},
                {"coffee_machine"}, {"trash_can"}, {"oven"}}, new String[][]{{"island", "round_table", "breakfast_bar"}}),
        DINING("Dining room", new String[][]{{"china_cabinet"}, {"sideboard", "buffet"}, {"bar_cart"}, {"big_plant"}},
                new String[][]{{"table_6", "table_4", "table_2"}}),
        BATHROOM("Bathroom", new String[][]{{"bathtub", "shower"}, {"toilet"}, {"bath_sink", "double_sink"}, {"laundry_basket", "washer"}},
                new String[][]{{"bath_mat"}}),
        OFFICE("Office", new String[][]{{"computer_desk", "desk"}, {"bookshelf", "tall_bookshelf"}, {"filing"}, {"bookshelf"}, {"globe"},
                {"floor_lamp"}, {"big_plant"}}, new String[][]{{"rug"}}),
        SHOP("Shop", new String[][]{{"counter_3", "counter"}, {"shelf", "pantry_shelves"}, {"shelf", "pantry_shelves"}, {"crates", "barrel"},
                {"pantry_shelves", "shelf"}, {"barrel"}, {"big_plant"}}, new String[][]{{"island"}}),
        CAFE("Café", new String[][]{{"counter_3", "counter"}, {"coffee_machine"}, {"fridge"}, {"big_plant"}},
                new String[][]{{"table_2", "round_table"}, {"table_2", "round_table"}, {"table_2"}}),
        HALL("Hall / church", new String[][]{{"bookcase", "lectern"}, {"big_plant"}}, new String[][]{{"bench"}, {"bench"}, {"bench"}, {"bench"}, {"bench"}, {"bench"}});

        public final String label;
        final String[][] walls, middle;

        Preset(String label, String[][] walls, String[][] middle) {
            this.label = label;
            this.walls = walls;
            this.middle = middle;
        }
    }

    private static final Direction[] H = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    /** Furnish a closed room. Returns an error, or null. */
    public static String furnish(Edit e, Rooms.Room room, Preset p, BuildSettings s, long seed) {
        int placed = furnish(e, room.inside(), room.y0(), p, s, seed);
        return placed == 0 ? "There's no room for any " + p.label.toLowerCase(Locale.ROOT) + " furniture here." : null;
    }

    /**
     * Furnish the floor at height {@code y0} of a space ({@code inside}: its air cells).
     * @return how many pieces were placed
     */
    public static int furnish(Edit e, Set<BlockPos> inside, int y0, Preset p, BuildSettings s, long seed) {
        BlockGetter w = e.world();
        Random rnd = new Random(seed);
        Set<BlockPos> ground = new HashSet<>();
        for (BlockPos c : inside)
            if (c.getY() == y0 && w.getBlockState(c).isAir() && Plans.solid(w.getBlockState(c.below()))) ground.add(c);
        Set<BlockPos> used = new HashSet<>(), keepClear = new HashSet<>();
        // keep doorways clear: the cells right inside a door, and the next cell in
        for (BlockPos c : ground)
            for (Direction d : H)
                if (w.getBlockState(c.relative(d)).getBlock() instanceof DoorBlock || (!inside.contains(c.relative(d)) && w.getBlockState(c.relative(d)).isAir()
                        && w.getBlockState(c.relative(d).above()).isAir())) {
                    keepClear.add(c);
                    keepClear.add(c.relative(d.getOpposite()));
                }

        // spots against a wall: (cell, direction of the wall)
        List<Map.Entry<BlockPos, Direction>> spots = new ArrayList<>();
        for (BlockPos c : ground)
            for (Direction d : H) {
                BlockPos n = c.relative(d);
                if (!inside.contains(n) && Plans.solid(w.getBlockState(n))) spots.add(Map.entry(c, d));
            }
        spots.sort(Comparator.comparingLong(en -> en.getKey().asLong() * 4 + en.getValue().ordinal()));
        Collections.shuffle(spots, rnd);

        int placed = 0;
        for (String[] slot : p.walls) {
            if (placeAgainstWall(e, slot, spots, inside, ground, used, keepClear, s)) placed++;
        }
        // middle: start from the centre of the floor and work out
        double cx = 0, cz = 0;
        for (BlockPos c : ground) { cx += c.getX(); cz += c.getZ(); }
        if (!ground.isEmpty()) { cx /= ground.size(); cz /= ground.size(); }
        double fcx = cx, fcz = cz;
        List<BlockPos> middle = new ArrayList<>(ground);
        middle.sort(Comparator.comparingDouble(c -> (c.getX() - fcx) * (c.getX() - fcx) + (c.getZ() - fcz) * (c.getZ() - fcz)));
        for (String[] slot : p.middle) {
            if (placeInMiddle(e, slot, middle, inside, ground, used, keepClear, s, rnd)) placed++;
        }
        return placed;
    }

    private static boolean fits(Edit e, List<BlockPos> cells, Set<BlockPos> inside, Set<BlockPos> ground, Set<BlockPos> used,
                                Set<BlockPos> keepClear, int y0) {
        for (BlockPos c : cells) {
            if (!inside.contains(c) || used.contains(c) || !e.peek(c).isAir()) return false;
            if (c.getY() == y0 && (!ground.contains(c) || keepClear.contains(c))) return false;
        }
        return true;
    }

    private static boolean placeAgainstWall(Edit e, String[] slot, List<Map.Entry<BlockPos, Direction>> spots, Set<BlockPos> inside,
                                            Set<BlockPos> ground, Set<BlockPos> used, Set<BlockPos> keepClear, BuildSettings s) {
        for (String id : slot) {
            Furniture f = FurnitureCatalog.byId(id);
            if (!(f instanceof BlockFurniture bf) || f.mount != Furniture.Mount.FLOOR) continue;
            for (Map.Entry<BlockPos, Direction> spot : spots) {
                Direction facing = spot.getValue();
                // slide the piece back from the wall until it fits (deep pieces start further out)
                for (int k = 0; k < 4; k++) {
                    BlockPos origin = spot.getKey().relative(facing.getOpposite(), k);
                    List<BlockPos> cells = f.cells(origin, facing, false);
                    if (!fits(e, cells, inside, ground, used, keepClear, spot.getKey().getY())) continue;
                    // it must touch the wall, with a free cell in front of it to walk in
                    boolean touches = false;
                    for (BlockPos c : cells) if (!inside.contains(c.relative(facing)) && c.getY() == spot.getKey().getY()) touches = true;
                    if (!touches) continue;
                    if (bf.place(e, origin, facing, s) != null) continue;
                    claim(cells, facing, used, keepClear, spot.getKey().getY());
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean placeInMiddle(Edit e, String[] slot, List<BlockPos> middle, Set<BlockPos> inside, Set<BlockPos> ground,
                                         Set<BlockPos> used, Set<BlockPos> keepClear, BuildSettings s, Random rnd) {
        for (String id : slot) {
            Furniture f = FurnitureCatalog.byId(id);
            if (!(f instanceof BlockFurniture bf) || f.mount != Furniture.Mount.FLOOR) continue;
            for (BlockPos c : middle) {
                Direction facing = H[rnd.nextInt(4)];
                List<BlockPos> cells = f.cells(c, facing, false);
                if (!fits(e, cells, inside, ground, used, keepClear, c.getY())) continue;
                // leave a gap round middle pieces so you can walk past
                boolean crowded = false;
                for (BlockPos x : cells)
                    for (Direction d : H) if (used.contains(x.relative(d)) && !cells.contains(x.relative(d))) crowded = true;
                if (crowded) continue;
                if (bf.place(e, c, facing, s) != null) continue;
                claim(cells, facing, used, keepClear, c.getY());
                // keep a ring round it clear for the next middle piece
                for (BlockPos x : cells) for (Direction d : H) if (!cells.contains(x.relative(d))) keepClear.add(x.relative(d));
                return true;
            }
        }
        return false;
    }

    private static void claim(List<BlockPos> cells, Direction facing, Set<BlockPos> used, Set<BlockPos> keepClear, int y0) {
        used.addAll(cells);
        // the cells in front stay free to walk in
        for (BlockPos c : cells) if (c.getY() == y0) keepClear.add(c.relative(facing.getOpposite()));
    }

    /** A sensible preset for an OpenStreetMap building or shop type. */
    public static Preset forBuilding(String type, String shop, String amenity) {
        if (!amenity.isEmpty()) return switch (amenity) {
            case "restaurant", "fast_food", "cafe", "pub", "bar" -> Preset.CAFE;
            case "place_of_worship", "townhall", "community_centre" -> Preset.HALL;
            case "bank", "post_office", "library", "pharmacy" -> Preset.OFFICE;
            default -> null;
        };
        if (!shop.isEmpty()) return Preset.SHOP;
        return switch (type) {
            case "house", "detached", "bungalow", "semidetached_house", "terrace", "residential", "farm", "cabin", "yes", "apartments" -> null;
            case "retail", "commercial", "kiosk", "supermarket" -> Preset.SHOP;
            case "office", "school", "civic", "public", "government" -> Preset.OFFICE;
            case "church", "chapel", "cathedral" -> Preset.HALL;
            default -> null;
        };
    }

    /** Homes get a different room each, picked from the building's id so it never changes. */
    public static Preset homeRoom(long id) {
        Preset[] rooms = {Preset.LIVING, Preset.KITCHEN, Preset.BEDROOM, Preset.LIVING, Preset.DINING, Preset.BEDROOM};
        return rooms[(int) Math.floorMod(id * 0x9E3779B97F4A7C15L >>> 33, rooms.length)];
    }
}

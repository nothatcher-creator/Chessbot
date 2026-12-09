package com.simbuild.build;

import com.simbuild.api.SimBuildApi.Request;
import com.simbuild.build.Palette.DoorStyle;
import com.simbuild.build.Palette.HouseKit;
import com.simbuild.build.Palette.WindowStyle;
import com.simbuild.build.Plans.Footprint;
import com.simbuild.furniture.BlockFurniture;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.FurnitureCatalog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

import java.util.List;

/**
 * The House tool: a whole house in your current style, like placing a Sims lot.
 * Layouts are in local coordinates: r = to your right, f = away from you, the front door at (0, 0).
 */
public final class House {
    private House() {}

    enum RoomType { LIVING, BEDROOM, KITCHEN, BATH, SHOP, BARN }

    enum Side { FRONT, BACK, LEFT, RIGHT }

    record Room(RoomType type, int r0, int f0, int r1, int f1) {}
    record Line(int r0, int f0, int r1, int f1) {}
    record Spot(int r, int f) {}
    record Win(int r, int f, Side side) {}

    record Layout(int r0, int f0, int r1, int f1, int doorR, List<Line> walls, List<Spot> doorways, List<Room> rooms, List<Win> windows) {}

    static Layout layout(HouseKit kit) {
        return switch (kit) {
            case TINY -> new Layout(-2, 0, 2, 4, 0, List.of(), List.of(),
                    List.of(new Room(RoomType.LIVING, -1, 1, 1, 3)),
                    List.of(new Win(-2, 2, Side.LEFT), new Win(2, 2, Side.RIGHT), new Win(0, 4, Side.BACK)));
            case COTTAGE, TOWNHOUSE -> kit == HouseKit.TOWNHOUSE
                    ? new Layout(-3, 0, 3, 6, 0, List.of(), List.of(),
                    List.of(new Room(RoomType.LIVING, -2, 1, 2, 5)),
                    List.of(new Win(2, 0, Side.FRONT), new Win(-3, 3, Side.LEFT), new Win(3, 3, Side.RIGHT), new Win(0, 6, Side.BACK)))
                    : new Layout(-3, 0, 3, 8, 0, List.of(new Line(-3, 4, 3, 4)), List.of(new Spot(1, 4)),
                    List.of(new Room(RoomType.LIVING, -2, 1, 2, 3), new Room(RoomType.BEDROOM, -2, 5, 2, 7)),
                    List.of(new Win(-2, 0, Side.FRONT), new Win(2, 0, Side.FRONT), new Win(-3, 2, Side.LEFT), new Win(3, 2, Side.RIGHT),
                            new Win(-3, 6, Side.LEFT), new Win(3, 6, Side.RIGHT), new Win(0, 8, Side.BACK)));
            case FAMILY -> new Layout(-5, 0, 5, 8, 0, List.of(new Line(-5, 4, 5, 4), new Line(0, 4, 0, 8)),
                    List.of(new Spot(-2, 4), new Spot(2, 4)),
                    List.of(new Room(RoomType.LIVING, -4, 1, 4, 3), new Room(RoomType.BEDROOM, -4, 5, -1, 7), new Room(RoomType.KITCHEN, 1, 5, 4, 7)),
                    List.of(new Win(-3, 0, Side.FRONT), new Win(3, 0, Side.FRONT), new Win(-5, 2, Side.LEFT), new Win(5, 2, Side.RIGHT),
                            new Win(-5, 6, Side.LEFT), new Win(5, 6, Side.RIGHT), new Win(-3, 8, Side.BACK), new Win(3, 8, Side.BACK)));
            case LONGHOUSE -> new Layout(-6, 0, 6, 6, 0, List.of(new Line(-2, 0, -2, 6), new Line(2, 0, 2, 6)),
                    List.of(new Spot(-2, 3), new Spot(2, 3)),
                    List.of(new Room(RoomType.BEDROOM, -5, 1, -3, 5), new Room(RoomType.LIVING, -1, 1, 1, 5), new Room(RoomType.KITCHEN, 3, 1, 5, 5)),
                    List.of(new Win(-4, 0, Side.FRONT), new Win(4, 0, Side.FRONT), new Win(-4, 6, Side.BACK), new Win(0, 6, Side.BACK),
                            new Win(4, 6, Side.BACK), new Win(-6, 3, Side.LEFT), new Win(6, 3, Side.RIGHT)));
            case VILLA -> new Layout(-6, 0, 6, 10, 2, List.of(new Line(-6, 5, 6, 5), new Line(-1, 0, -1, 5), new Line(1, 5, 1, 10)),
                    List.of(new Spot(-1, 2), new Spot(-3, 5), new Spot(3, 5), new Spot(1, 7)),
                    List.of(new Room(RoomType.KITCHEN, -5, 1, -2, 4), new Room(RoomType.LIVING, 0, 1, 5, 4),
                            new Room(RoomType.BEDROOM, -5, 6, 0, 9), new Room(RoomType.BATH, 2, 6, 5, 9)),
                    List.of(new Win(-4, 0, Side.FRONT), new Win(4, 0, Side.FRONT), new Win(-3, 10, Side.BACK), new Win(3, 10, Side.BACK),
                            new Win(-6, 2, Side.LEFT), new Win(6, 2, Side.RIGHT), new Win(-6, 7, Side.LEFT), new Win(6, 7, Side.RIGHT)));
            case BUNGALOW -> new Layout(-4, 0, 4, 6, -2, List.of(new Line(0, 0, 0, 6)), List.of(new Spot(0, 3)),
                    List.of(new Room(RoomType.LIVING, -3, 1, -1, 5), new Room(RoomType.BEDROOM, 1, 1, 3, 5)),
                    List.of(new Win(2, 0, Side.FRONT), new Win(-4, 3, Side.LEFT), new Win(4, 3, Side.RIGHT), new Win(-2, 6, Side.BACK), new Win(2, 6, Side.BACK)));
            case SHOP -> new Layout(-4, 0, 4, 6, 0, List.of(), List.of(),
                    List.of(new Room(RoomType.SHOP, -3, 1, 3, 5)),
                    List.of(new Win(-2, 0, Side.FRONT), new Win(2, 0, Side.FRONT), new Win(-4, 3, Side.LEFT), new Win(4, 3, Side.RIGHT)));
            case BARN -> new Layout(-5, 0, 5, 8, 0, List.of(), List.of(),
                    List.of(new Room(RoomType.BARN, -4, 1, 4, 7)),
                    List.of(new Win(-5, 4, Side.LEFT), new Win(5, 4, Side.RIGHT), new Win(-3, 8, Side.BACK), new Win(3, 8, Side.BACK)));
            case STARTER -> new Layout(-3, 0, 3, 6, -1, List.of(new Line(1, 0, 1, 6)), List.of(new Spot(1, 4)),
                    List.of(new Room(RoomType.LIVING, -2, 1, 0, 5), new Room(RoomType.BATH, 2, 1, 2, 5)),
                    List.of(new Win(-2, 6, Side.BACK), new Win(-3, 3, Side.LEFT), new Win(3, 2, Side.RIGHT)));
            case TOWER -> new Layout(-3, 0, 3, 6, 0, List.of(), List.of(),
                    List.of(new Room(RoomType.LIVING, -2, 1, 2, 5)),
                    List.of(new Win(2, 0, Side.FRONT), new Win(-3, 3, Side.LEFT), new Win(3, 3, Side.RIGHT), new Win(0, 6, Side.BACK)));
        };
    }

    /** Furniture to line up along the back wall of each room type, then things for the middle. */
    private static List<String> backItems(RoomType t) {
        return switch (t) {
            case LIVING -> List.of("floor_lamp", "sofa", "bookcase", "side_table");
            case BEDROOM -> List.of("nightstand", "double_bed", "nightstand", "wardrobe");
            case KITCHEN -> List.of("fridge", "stove", "counter", "sink", "counter");
            case BATH -> List.of("toilet", "bath_sink", "bathtub");
            case SHOP -> List.of("pantry_shelves", "counter_3", "crates", "barrel");
            case BARN -> List.of("crates", "barrel", "harvest", "barrel", "crates");
        };
    }

    private static List<String> middleItems(RoomType t) {
        return switch (t) {
            case LIVING -> List.of("coffee_table", "rug");
            case BEDROOM -> List.of("rug");
            case KITCHEN -> List.of("table_4", "table_2");
            case BATH -> List.of("bath_mat");
            case SHOP -> List.of("buffet", "rug");
            case BARN -> List.of("scarecrow");
        };
    }

    public static String build(Edit e, Request req) {
        if (req.side() != Direction.UP) return "Click the ground where the front door should go.";
        BuildSettings s = req.settings().copy();
        s.autoHeight = false;
        s.windowSnap = false;
        s.windowRaise = 0;
        if (s.window.h > s.height - 1 || s.window.w > 2) s.window = WindowStyle.STANDARD;
        if (s.door == DoorStyle.GATE || s.door.height() > s.height) s.door = DoorStyle.SINGLE;
        if (s.door.width() > 1) s.door = s.door == DoorStyle.DOUBLE_TRANSOM ? DoorStyle.TRANSOM : DoorStyle.SINGLE;
        Direction d = req.facing().getAxis().isHorizontal() ? req.facing() : Direction.NORTH;
        BlockPos origin = req.a().above();
        HouseKit kit = s.kit;
        Layout l = layout(kit);

        if (kit == HouseKit.TOWNHOUSE || kit == HouseKit.TOWER) {
            int floors = kit == HouseKit.TOWER ? 3 : 2;
            s.height = Math.min(s.height, 4);
            int step = s.height + 1;
            for (int i = 0; i < floors; i++) {
                BuildSettings fs = s.copy();
                fs.ceiling = i < floors - 1;
                Layout lay = i == 0 ? l : new Layout(l.r0(), l.f0(), l.r1(), l.f1(), 99, List.of(), List.of(),
                        List.of(new Room(i == floors - 1 ? RoomType.BEDROOM : RoomType.LIVING, -2, 1, 2, 5)), l.windows());
                storey(e, origin, d, lay, fs, i * step, i == 0);
            }
            // stairs up the left wall on every floor, cutting through each ceiling
            for (int i = 0; i < floors - 1; i++)
                Builder.stairRun(e, loc(origin, d, i % 2 == 0 ? -2 : 2, i * step, 1), d, s.height + 1, 1, s.stairMat, s.stairBase);
            if (s.furnished) {
                for (int i = 0; i < floors; i++) {
                    Layout lay = new Layout(l.r0(), l.f0(), l.r1(), l.f1(), 99, List.of(), List.of(),
                            List.of(new Room(i == floors - 1 ? RoomType.BEDROOM : RoomType.LIVING, -1, 1, 1, 5)), List.of());
                    furnish(e, origin, d, lay, s, i * step);
                }
            }
            roof(e, origin, d, l, s, (floors - 1) * step + s.height - 1);
        } else {
            storey(e, origin, d, l, s, 0, true);
            if (s.furnished) furnish(e, origin, d, l, s, 0);
            roof(e, origin, d, l, s, s.height - 1 + (s.ceiling ? 1 : 0));
        }
        return null;
    }

    static BlockPos loc(BlockPos origin, Direction d, int r, int y, int f) {
        return Furniture.local(origin, d, r, y, f);
    }

    private static Direction out(Direction d, Side side) {
        return switch (side) {
            case FRONT -> d.getOpposite();
            case BACK -> d;
            case LEFT -> d.getCounterClockWise();
            case RIGHT -> d.getClockWise();
        };
    }

    /** Outer walls, inner walls, doorways, front door and windows for one storey. */
    private static void storey(Edit e, BlockPos origin, Direction d, Layout l, BuildSettings s, int dy, boolean frontDoor) {
        Builder.room(e, loc(origin, d, l.r0(), dy, l.f0()), loc(origin, d, l.r1(), dy, l.f1()), s);
        for (Line w : l.walls()) Builder.wall(e, loc(origin, d, w.r0(), dy, w.f0()), loc(origin, d, w.r1(), dy, w.f1()), s);
        for (Spot p : l.doorways()) {
            e.set(loc(origin, d, p.r(), dy, p.f()), Blocks.AIR.defaultBlockState());
            e.set(loc(origin, d, p.r(), dy + 1, p.f()), Blocks.AIR.defaultBlockState());
        }
        int winY = dy + 1 + (s.window.h - 1) / 2;
        for (Win w : l.windows()) Builder.window(e, loc(origin, d, w.r(), winY, w.f()), out(d, w.side()), s);
        if (frontDoor && l.doorR() != 99) Builder.door(e, loc(origin, d, l.doorR(), dy, 0), d.getOpposite(), s);
    }

    private static void roof(Edit e, BlockPos origin, Direction d, Layout l, BuildSettings s, int topDy) {
        BlockPos a = loc(origin, d, l.r0(), topDy, l.f0()), b = loc(origin, d, l.r1(), topDy, l.f1());
        Builder.roofOn(e, new Footprint(Math.min(a.getX(), b.getX()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()), Math.max(a.getZ(), b.getZ()), a.getY()), s);
    }

    /** Line furniture up along each room's back wall, then put something in the middle. */
    private static void furnish(Edit e, BlockPos origin, Direction d, Layout l, BuildSettings s, int dy) {
        for (Room room : l.rooms()) {
            int x = room.r0();
            for (String id : backItems(room.type())) {
                if (!(FurnitureCatalog.byId(id) instanceof BlockFurniture f)) continue;
                int w = f.width();
                if (x + w - 1 > room.r1()) break;
                int centre = x + (w - 1) / 2;
                int row = room.f1() - (f.depth() - 1);
                if (tryPlace(e, f, loc(origin, d, centre, dy, row), d, s, room, origin)) x += w + 1;
            }
            int midR = (room.r0() + room.r1()) / 2, midF = (room.f0() + room.f1()) / 2;
            for (String id : middleItems(room.type())) {
                if (!(FurnitureCatalog.byId(id) instanceof BlockFurniture f)) continue;
                if (tryPlace(e, f, loc(origin, d, midR, dy, midF - f.depth() / 2), d, s, room, origin)) break;
            }
        }
    }

    private static boolean tryPlace(Edit e, BlockFurniture f, BlockPos at, Direction d, BuildSettings s, Room room, BlockPos origin) {
        BuildSettings plain = s.copy();
        plain.mirror = false;
        for (BlockPos c : f.cells(at, d, false)) {
            if (!e.peek(c).canBeReplaced()) return false;
            if (!inside(c, origin, d, room)) return false;
        }
        f.place(e, at, d, plain);
        return true;
    }

    /** Is world cell {@code c} inside the room's interior (in local coordinates)? */
    private static boolean inside(BlockPos c, BlockPos origin, Direction d, Room room) {
        Direction right = d.getClockWise();
        int dx = c.getX() - origin.getX(), dz = c.getZ() - origin.getZ();
        int r = dx * right.getStepX() + dz * right.getStepZ();
        int f = dx * d.getStepX() + dz * d.getStepZ();
        return r >= room.r0() && r <= room.r1() && f >= room.f0() && f <= room.f1();
    }
}

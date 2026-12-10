package com.simbuild.client;

import com.simbuild.api.SimBuildApi;
import com.simbuild.blueprint.BlueprintFurniture;
import com.simbuild.build.Builder;
import com.simbuild.build.BuildSettings;
import com.simbuild.build.Palette;
import com.simbuild.build.Palette.*;
import com.simbuild.furniture.Furniture;
import com.simbuild.furniture.Furniture.Category;
import com.simbuild.furniture.FurnitureCatalog;
import com.simbuild.net.Network;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The Sims-style Build/Buy catalog. Tools down the left; a grid of cards with little 3D renders
 * in the middle; a big spinning preview with buttons on the right.
 */
public class BuildScreen extends Screen {
    @Override
    public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {}

    enum Tab { STYLE, WALLS, FLOORS, ROOFS, WINDOWS, DOORS, STAIRS, FENCES, ROADS, LAND, HOUSES, SIGNS, TOWN, DRAWING, FURNITURE, EDIT, SAVE }

    /** What the furniture page is showing. */
    enum View { ROOM, FAVORITES, RECENT, SEARCH }

    private static Tab tab = Tab.STYLE;
    private static Category category = Category.LIVING;
    /** The theme picked on the Kit Pieces page. */
    private static String kitGroup = "";
    private static View view = View.ROOM;
    private static String query = "";

    private static final int PAD = 6, PILL = 20, CARD = 34, GAP = 3, TOOL_W = 92, PREVIEW_W = 176, HEADER = 24;
    private static final int BG = 0xF00E1420, PANEL = 0xC0162030, ACCENT = 0xFF4FA3E0, GOLD = 0xFFFFD34D, MUTED = 0xFF8A9BB0, CARD_BG = 0xB0000000;

    /**
     * A clickable tile. {@code apply} changes settings (it is also run on a copy to preview on hover).
     * Cards show a 3D render: a furniture piece, a block, or a sample built with {@code sample}.
     */
    private record Tile(int x, int y, int w, int h, ItemStack icon, String text, String tip, boolean selected,
                        Consumer<BuildSettings> apply, Furniture furniture, BlockState block, Mode sample, boolean preview) {}
    private record Header(int x, int y, String text) {}
    private record Button(int x, int y, int w, int h, String label, String tip, boolean on, Runnable run) {}

    private final List<Tile> tiles = new ArrayList<>();
    private final List<Header> headers = new ArrayList<>();
    private final List<Button> buttons = new ArrayList<>();
    private int left, top, W, H, contentX, contentW, contentTop, viewH, contentH, styleX = -1000;
    private int previewX, previewY, previewH;
    private float scroll, scrollTarget;
    private boolean draggingScroll, draggingPreview;
    private EditBox search;
    private final EditBox[] signLines = new EditBox[4];
    private EditBox townBox;
    private String flash = "";
    private float yaw = 35, pitch = 25, spin;
    /** Hover lift per tile (0..1), the tile last pointed at (for the hover tick) and keyboard focus. */
    private final Map<String, Float> lift = new HashMap<>();
    private String lastHover;
    private long lastTick;
    private int focus = -1;
    private boolean scaled;

    private final BuildSettings s = ClientBuild.SETTINGS;

    /** Cache of built previews keyed by settings. */
    private static final Map<String, Map<BlockPos, BlockState>> PREVIEWS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Map<BlockPos, BlockState>> e) {
            return size() > 160;
        }
    };

    public BuildScreen() {
        super(Component.literal("SimBuild Catalog"));
        ClientPrefs.load();
    }

    // ================================================================== layout

    @Override
    protected void init() {
        applyScale();
        W = Math.min(width - 8, 700);
        H = Math.min(height - 8, 420);
        left = (width - W) / 2;
        top = (height - H) / 2;
        contentX = left + PAD + TOOL_W + PAD;
        previewX = left + W - PAD - PREVIEW_W;
        contentW = previewX - PAD * 2 - contentX;
        contentTop = top + HEADER + 6;
        viewH = top + H - 18 - contentTop;
        previewY = top + HEADER + 6;
        previewH = Math.min(150, H / 2 - 20);

        search = new EditBox(font, left + W - 150, top + 5, 120, 14, Component.literal("Search"));
        search.setHint(Component.literal("⌕ Search: red, modern, small...").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        search.setValue(query);
        search.setResponder(v -> {
            query = v;
            if (!v.isBlank()) {
                tab = Tab.FURNITURE;
                view = View.SEARCH;
            } else if (view == View.SEARCH) view = View.ROOM;
            scrollTarget = scroll = 0;
            layout();
        });
        addRenderableWidget(Ui.styleField(search));

        if (tab == Tab.SIGNS) {
            String[] cur = s.signText.split("\\|", -1);
            for (int i = 0; i < 4; i++) {
                EditBox b = new EditBox(font, previewX + 4, previewY + previewH + 40 + i * 16, PREVIEW_W - 8, 14, Component.literal("Line " + (i + 1)));
                b.setMaxLength(15);
                b.setValue(i < cur.length ? cur[i] : "");
                b.setHint(Component.literal("Line " + (i + 1)).withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
                b.setResponder(v -> updateSignText());
                signLines[i] = b;
                addRenderableWidget(Ui.styleField(b));
            }
        } else {
            Arrays.fill(signLines, null);
        }
        townBox = null;
        if (tab == Tab.TOWN) {
            townBox = new EditBox(font, previewX + 2, previewY + previewH + 36, PREVIEW_W - 4, 14, Component.literal("Town"));
            townBox.setMaxLength(60);
            townBox.setValue(s.townQuery);
            townBox.setHint(Component.literal("Town name or lat, lon").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            townBox.setResponder(v -> s.townQuery = v);
            addRenderableWidget(Ui.styleField(townBox));
        }
        layout();
    }

    private void updateSignText() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) sb.append('|');
            sb.append(signLines[i] == null ? "" : signLines[i].getValue().replace("|", ""));
        }
        s.signText = sb.toString();
    }

    private void layout() {
        tiles.clear();
        headers.clear();
        contentH = build(0) + 4;
        scrollTarget = Math.max(0, Math.min(scrollTarget, Math.max(0, contentH - viewH)));
    }

    private boolean realistic() {
        return s.detailed && SimBuildApi.hasDetail();
    }

    // ================================================================== pages

    private int build(int y) {
        switch (tab) {
            case STYLE -> {
                if (SimBuildApi.hasDetail()) {
                    y = header(y, "Build quality");
                    int x = contentX;
                    x = pill(x, y, "Blocky", "Classic full-block building", !s.detailed, c -> c.detailed = false);
                    pill(x, y, "✦ " + SimBuildApi.detail().name(), "Thin walls, real window frames, smooth roofs, detailed furniture", s.detailed, c -> c.detailed = true);
                    y += PILL + 8;
                }
                y = header(y, "Style packs – one click sets everything");
                y = samples(y, Theme.values(), c -> null, (c, t) -> c.applyTheme(t), null, Mode.ROOM);
                y = header(y, "Weathering – mix in mossy, cracked and aged blocks");
                y = numbers(y, new String[]{"None", "Light", "Medium", "Heavy"}, 0, c -> c.weathering, (c, v) -> c.weathering = v, null);
            }
            case WALLS -> {
                y = blocks(y, "Wall material", WallMat.values(), c -> c.wall, (c, v) -> c.wall = v, Mode.ROOM);
                y = blocks(y, "Corner posts", Trim.values(), c -> c.trim, (c, v) -> c.trim = v, Mode.ROOM);
                y = header(y, "Wall height");
                y = numbers(y, range(BuildSettings.MIN_HEIGHT, BuildSettings.MAX_HEIGHT), BuildSettings.MIN_HEIGHT, c -> c.height, (c, v) -> c.height = v, Mode.ROOM);
                y = toggle(y, "Two-tone walls (bottom row in a second material)", c -> c.twoTone, (c, v) -> c.twoTone = v);
                if (s.twoTone) y = blocks(y, "Lower wall material", WallMat.values(), c -> c.wall2, (c, v) -> c.wall2 = v, Mode.ROOM);
                y = toggle(y, "Beam along the top of the wall", c -> c.topBand, (c, v) -> c.topBand = v);
                y = blocks(y, "Foundation", Foundation.values(), c -> c.foundation, (c, v) -> c.foundation = v, Mode.ROOM);
                y = toggle(y, "Rooms inside a building match its height", c -> c.autoHeight, (c, v) -> c.autoHeight = v);
            }
            case FLOORS -> {
                y = blocks(y, "Floor material", FloorMat.values(), c -> c.floor, (c, v) -> c.floor = v, Mode.FLOOR);
                y = pills(y, "Pattern", FloorPattern.values(), c -> c.floorPattern, (c, v) -> c.floorPattern = v, Mode.FLOOR);
                if (s.floorPattern != FloorPattern.SOLID) y = blocks(y, "Second material", FloorMat.values(), c -> c.floor2, (c, v) -> c.floor2 = v, Mode.FLOOR);
                y = toggle(y, "Rooms get a floor automatically", c -> c.autoFloor, (c, v) -> c.autoFloor = v);
                y = toggle(y, "Rooms get a ceiling (the floor of the next storey)", c -> c.ceiling, (c, v) -> c.ceiling = v);
            }
            case ROOFS -> {
                y = samples(y, RoofStyle.values(), c -> c.roofStyle, (c, v) -> c.roofStyle = v, Mode.ROOF, Mode.ROOM);
                y = blocks(y, "Roof material", RoofMat.values(), c -> c.roof, (c, v) -> c.roof = v, Mode.ROOF);
                y = header(y, "Overhang");
                y = numbers(y, new String[]{"None", "1 block", "2 blocks"}, 0, c -> c.overhang, (c, v) -> c.overhang = v, Mode.ROOF);
                y = toggle(y, "Chimney with smoke", c -> c.chimney, (c, v) -> c.chimney = v);
            }
            case WINDOWS -> {
                y = pills(y, "Size (wide x tall)", WindowStyle.values(), c -> c.window, (c, v) -> c.window = v, Mode.WINDOW);
                y = blocks(y, "Glass", Glass.values(), c -> c.glass, (c, v) -> c.glass = v, Mode.WINDOW);
                y = pills(y, "Decoration", Frame.values(), c -> c.frame, (c, v) -> c.frame = v, Mode.WINDOW);
                y = blocks(y, "Frame, shutter & sill wood", Wood.values(), c -> c.wood, (c, v) -> c.wood = v, Mode.WINDOW);
                y = toggle(y, "Snap to sill height (like the Sims)", c -> c.windowSnap, (c, v) -> c.windowSnap = v);
                y = header(y, s.windowSnap ? "Raise above the sill" : "Height from where you click");
                y = numbers(y, new String[]{"-1", "0", "+1", "+2"}, -1, c -> c.windowRaise, (c, v) -> c.windowRaise = v, Mode.WINDOW);
            }
            case DOORS -> {
                y = pills(y, "Door type", DoorStyle.values(), c -> c.door, (c, v) -> c.door = v, Mode.DOOR);
                y = blocks(y, "Material", Wood.values(), c -> c.wood, (c, v) -> c.wood = v, Mode.DOOR);
                y = pills(y, "Extras", DoorExtra.values(), c -> c.doorExtra, (c, v) -> c.doorExtra = v, Mode.DOOR);
            }
            case STAIRS -> {
                y = note(y, "Click a floor: stairs climb to the storey above and cut through the ceiling.");
                y = blocks(y, "Stair material", RoofMat.values(), c -> c.stairMat, (c, v) -> c.stairMat = v, Mode.STAIRS);
                y = header(y, "Width");
                y = numbers(y, range(1, 3), 1, c -> c.stairWidth, (c, v) -> c.stairWidth = v, Mode.STAIRS);
                y = toggle(y, "Solid underneath", c -> c.stairBase, (c, v) -> c.stairBase = v);
            }
            case FENCES -> {
                y = note(y, "Drag a line, or a box to fence in a whole yard.");
                y = samples(y, FenceMat.values(), c -> c.fence, (c, v) -> c.fence = v, Mode.FENCE, Mode.FENCE);
                y = header(y, "Height");
                y = numbers(y, range(1, 3), 1, c -> c.fenceHeight, (c, v) -> c.fenceHeight = v, Mode.FENCE);
                y = toggle(y, "Add a gate", c -> c.fenceGate, (c, v) -> c.fenceGate = v);
                y = toggle(y, "Lanterns on the posts", c -> c.fenceLamps, (c, v) -> c.fenceLamps = v);
            }
            case ROADS -> {
                y = note(y, "Drag along the ground. Roads go straight, with lines, pavements and lamps.");
                y = samples(y, RoadMat.values(), c -> c.road, (c, v) -> c.road = v, Mode.ROAD, Mode.ROAD);
                y = header(y, "Width");
                y = numbers(y, new String[]{"1", "3", "5", "7", "9"}, 0, c -> c.roadWidth / 2, (c, v) -> c.roadWidth = v * 2 + 1, Mode.ROAD);
                y = toggle(y, "Road markings", c -> c.roadLines, (c, v) -> c.roadLines = v);
                y = toggle(y, "Pavements with kerbs", c -> c.roadSidewalk, (c, v) -> c.roadSidewalk = v);
                y = toggle(y, "Street lamps", c -> c.roadLamps, (c, v) -> c.roadLamps = v);
            }
            case LAND -> {
                y = note(y, "Drag across the ground. Everything can be undone with Z.");
                y = samples(y, LandAction.values(), c -> c.land, (c, v) -> c.land = v, Mode.LAND, Mode.LAND);
                y = blocks(y, "Tree type (for Plant Trees)", FurnWood.values(), c -> c.furnWood, (c, v) -> c.furnWood = v, Mode.LAND);
            }
            case HOUSES -> {
                y = note(y, "Click the ground: a whole house appears, front door facing you. R turns it.");
                y = header(y, "Inside");
                int x = contentX;
                x = pill(x, y, "⌂ Furnished", "Every room filled with furniture", s.furnished, c -> { c.furnished = true; c.mode = Mode.HOUSE; });
                pill(x, y, "□ Empty", "Just the walls, floors, windows, doors and roof", !s.furnished, c -> { c.furnished = false; c.mode = Mode.HOUSE; });
                y += PILL + 8;
                y = samples(y, HouseKit.values(), c -> c.kit, (c, v) -> c.kit = v, Mode.HOUSE, Mode.HOUSE);
                y = header(y, "Style – the house uses your walls, roof, windows and door");
                y = samples(y, Theme.values(), c -> null, (c, t) -> { c.applyTheme(t); c.mode = Mode.HOUSE; }, null, Mode.HOUSE);
                y = header(y, "Wall height");
                y = numbers(y, range(3, 6), 3, c -> c.height, (c, v) -> c.height = v, Mode.HOUSE);
            }
            case SIGNS -> {
                y = note(y, "Type your text on the right, then click where the sign goes.");
                y = samples(y, SignStyle.values(), c -> c.sign, (c, v) -> c.sign = v, Mode.SIGN, Mode.SIGN);
                y = blocks(y, "Text colour", Fabric.values(), c -> c.fabric, (c, v) -> c.fabric = v, Mode.SIGN);
                y = blocks(y, "Sign wood", FurnWood.values(), c -> c.furnWood, (c, v) -> c.furnWood = v, Mode.SIGN);
                y = toggle(y, "Glowing text", c -> c.signGlow, (c, v) -> c.signGlow = v);
                y = blocks(y, "Big Letters material", WallMat.values(), c -> c.letters, (c, v) -> c.letters = v, Mode.SIGN);
            }
            case TOWN -> {
                y = note(y, "Copy a real place: type a town or \"lat, lon\" on the right, press Look up,");
                y = note(y, "then click the ground. Every building is marked out where it really is.");
                y = note(y, "\u00a78Map data \u00a9 OpenStreetMap contributors. 1 block = 1 metre.");
                y += 4;
                y = header(y, "How far around the centre");
                y = numbers(y, new String[]{"50 m", "100 m", "150 m", "250 m", "400 m"}, 0, c -> c.townRadius, (c, v) -> c.townRadius = v, Mode.TOWN);
                y = pills(y, "Draw buildings as", TownStyle.values(), c -> c.townStyle, (c, v) -> c.townStyle = v, Mode.TOWN);
                y = header(y, "Scale");
                y = numbers(y, new String[]{"Real size", "Half size", "Double size"}, 0, c -> c.townScale, (c, v) -> c.townScale = v, Mode.TOWN);
                y = toggle(y, "Include roads and paths", c -> c.townRoads, (c, v) -> c.townRoads = v);
                y = blocks(y, "Wall / outline material", WallMat.values(), c -> c.wall, (c, v) -> c.wall = v, Mode.TOWN);
                y = blocks(y, "Road surface", RoadMat.values(), c -> c.road, (c, v) -> c.road = v, Mode.TOWN);
                if (s.townStyle == TownStyle.PLAN) y = blocks(y, "Floor (Floor Plan style)", FloorMat.values(), c -> c.floor, (c, v) -> c.floor = v, Mode.TOWN);
            }
            case DRAWING -> {
                y = note(y, "Turn a drawing of a layout into walls. Draw on paper and take a photo,");
                y = note(y, "or use any paint program. Dark lines become walls.");
                y = note(y, "\u00a7cRed\u00a77 = doors  \u00a79Blue\u00a77 = windows  \u00a7aGreen\u00a77 = garden  \u00a76Yellow/brown\u00a77 = floor");
                y += 4;
                int x = contentX;
                // these do something real, so they're chips (never run on hover-preview)
                x = chip(x, y, "\u2750 Choose a picture...", false, ImageDrawing::choose);
                chip(x, y, "Open drawings folder", false, () -> net.minecraft.Util.getPlatform().openFile(ImageDrawing.folder().toFile()));
                y += PILL + 6;
                y = note(y, "You can also drag a picture straight onto this window.");
                java.util.List<java.nio.file.Path> files = ImageDrawing.folderImages();
                if (!files.isEmpty()) {
                    y = header(y, "In your drawings folder");
                    x = contentX;
                    for (java.nio.file.Path f : files) {
                        String n = f.getFileName().toString();
                        int w = font.width(n) + 12;
                        if (x + w > contentX + contentW) { x = contentX; y += PILL + 2; }
                        boolean sel = f.toString().equals(ImageDrawing.file);
                        x = chip(x, y, n, sel, () -> ImageDrawing.load(f));
                    }
                    y += PILL + 8;
                }
                y = header(y, "Size (blocks wide)");
                y = numbers(y, java.util.Arrays.stream(BuildSettings.IMG_WIDTHS).mapToObj(String::valueOf).toArray(String[]::new), 0,
                        c -> c.imgWidth, (c, v) -> c.imgWidth = v, Mode.IMAGE);
                y = header(y, "Line sensitivity (higher picks up fainter pencil)");
                y = numbers(y, new String[]{"Low", "Normal", "High"}, 0, c -> c.imgSense, (c, v) -> c.imgSense = v, Mode.IMAGE);
                y = toggle(y, "Colours mean doors, windows, garden and floor", c -> c.imgColors, (c, v) -> c.imgColors = v);
                y = toggle(y, "Fill rooms with floor", c -> c.imgFloors, (c, v) -> c.imgFloors = v);
                y = toggle(y, "Invert (light lines on a dark background)", c -> c.imgInvert, (c, v) -> c.imgInvert = v);
                y = header(y, "Wall height");
                y = numbers(y, range(2, 8), 2, c -> c.height, (c, v) -> c.height = v, Mode.IMAGE);
                y = blocks(y, "Walls", WallMat.values(), c -> c.wall, (c, v) -> c.wall = v, Mode.IMAGE);
                y = blocks(y, "Floors", FloorMat.values(), c -> c.floor, (c, v) -> c.floor = v, Mode.IMAGE);
                y = blocks(y, "Window glass", Glass.values(), c -> c.glass, (c, v) -> c.glass = v, Mode.IMAGE);
                y = blocks(y, "Doors", Wood.values(), c -> c.wood, (c, v) -> c.wood = v, Mode.IMAGE);
            }
            case FURNITURE -> y = furniture(y);
            case EDIT -> {
                y = note(y, "Right-click anything you built. These are what things change into:");
                y = blocks(y, "Walls", WallMat.values(), c -> c.wall, (c, v) -> c.wall = v, null);
                y = blocks(y, "Floors", FloorMat.values(), c -> c.floor, (c, v) -> c.floor = v, null);
                y = blocks(y, "Roofs", RoofMat.values(), c -> c.roof, (c, v) -> c.roof = v, null);
                y = blocks(y, "Glass", Glass.values(), c -> c.glass, (c, v) -> c.glass = v, null);
                y = blocks(y, "Furniture wood", FurnWood.values(), c -> c.furnWood, (c, v) -> c.furnWood = v, null);
                y = blocks(y, "Fabric colour", Fabric.values(), c -> c.fabric, (c, v) -> c.fabric = v, null);
            }
            case SAVE -> {
                y = note(y, "Drag a box around anything, any size (or Shift+right-click two corners),");
                y = note(y, "name it, and it appears in Furniture → My Builds.");
                y = note(y, "Everyone in this world can use it, and it's kept in your build");
                y = note(y, "library so it shows up in your other worlds too.");
                y += 4;
                pill(contentX, y, "Open My Builds →", null, false, c -> c.mode = Mode.FURNITURE);
                y += PILL + 8;
            }
        }
        return y;
    }

    private int furniture(int y) {
        int x = contentX;
        // room chips, plus favourites and recent
        x = chip(x, y, "★ Favorites", view == View.FAVORITES, () -> { view = View.FAVORITES; clearSearch(); });
        x = chip(x, y, "⟲ Recent", view == View.RECENT, () -> { view = View.RECENT; clearSearch(); });
        x = chip(x, y, SimBuildApi.importer() != null ? "\uff0b Import" : "\uff0b Import code", false, () -> minecraft.setScreen(new ImportScreen(this)));
        for (Category c : Category.values()) {
            int w = font.width(c.label) + 10;
            if (x + w > contentX + contentW) { x = contentX; y += PILL + 2; }
            x = chip(x, y, c.label, view == View.ROOM && category == c, () -> { category = c; view = View.ROOM; clearSearch(); });
        }
        y += PILL + 8;

        List<Furniture> items;
        String title;
        switch (view) {
            case SEARCH -> { items = new ArrayList<>(FurnitureCatalog.search(query, realistic())); title = items.size() + " results for \"" + query + "\""; }
            case FAVORITES -> { items = idsToItems(ClientPrefs.FAVORITES); title = "Favorites · click ☆ on any item to add it"; }
            case RECENT -> { items = idsToItems(ClientPrefs.RECENT); title = "Recently used"; }
            default -> { items = FurnitureCatalog.list(category, realistic()); title = category.label + " · " + items.size() + " items" + (realistic() ? " (realistic)" : ""); }
        }
        // pages with themes (Kit Pieces) get a second row of chips, one per theme
        if (view == View.ROOM) {
            List<String> groups = new ArrayList<>();
            for (Furniture f : items) if (!f.group.isEmpty() && !groups.contains(f.group)) groups.add(f.group);
            if (!groups.isEmpty()) {
                if (!groups.contains(kitGroup)) kitGroup = groups.get(0);
                x = contentX;
                for (String gr : groups) {
                    int w = font.width(gr) + 10;
                    if (x + w > contentX + contentW) { x = contentX; y += PILL + 2; }
                    x = chip(x, y, gr, gr.equals(kitGroup), () -> kitGroup = gr);
                }
                y += PILL + 8;
                int all = items.size();
                items.removeIf(f -> !f.group.equals(kitGroup));
                title = category.label + " · " + kitGroup + " · " + items.size() + " of " + all;
            }
        }
        y = header(y, title);
        if (items.isEmpty()) {
            y = note(y, view == View.ROOM && category == Category.SAVED ? "Nothing saved yet – use the Save tool to drag a box around a build."
                    : view == View.ROOM && !realistic() && (category == Category.STREET || category == Category.HOUSES || category == Category.SHOPS || category == Category.VEHICLES
                    || category == Category.BRIDGES || category == Category.LANDMARKS || category == Category.KIT)
                    ? category.label + " items are LittleTiles builds: switch Style → Realistic."
                    : "Nothing here yet.");
        } else {
            x = contentX;
            for (Furniture f : items) {
                if (x + CARD > contentX + contentW) { x = contentX; y += CARD + GAP; }
                String tip = f.name + (ClientPrefs.FAVORITES.contains(f.id) ? "  ★" : "");
                tiles.add(new Tile(x, y, CARD, CARD, f.icon(s), null, tip, f.id.equals(s.furniture), c -> {
                    c.furniture = f.id;
                    c.mode = Mode.FURNITURE;
                }, f, null, null, true));
                x += CARD + GAP;
            }
            y += CARD + 8;
        }
        y = blocks(y, "Wood", FurnWood.values(), c -> c.furnWood, (c, v) -> c.furnWood = v, Mode.FURNITURE);
        y = blocks(y, "Fabric colour", Fabric.values(), c -> c.fabric, (c, v) -> c.fabric = v, Mode.FURNITURE);
        y = toggle(y, "Turn to face away from walls automatically", c -> c.autoFace, (c, v) -> c.autoFace = v);
        y = toggle(y, "New colour after every placement", c -> c.randomColor, (c, v) -> c.randomColor = v);
        if (SimBuildApi.hasDetail()) {
            y = toggle(y, "Repaint LittleTiles builds in the fabric colour", c -> c.paint, (c, v) -> c.paint = v);
            y = toggle(y, "Vehicles get a random real car colour each time", c -> c.randomCars, (c, v) -> c.randomCars = v);
        }
        y = header(y, "Scatter brush – drop several at once, turned at random");
        y = numbers(y, new String[]{"Off", "3", "6", "10", "16"}, 0, c -> c.scatter, (c, v) -> c.scatter = v, Mode.FURNITURE);
        if (s.scatter > 0) {
            y = header(y, "Spread");
            y = numbers(y, new String[]{"3 blocks", "6 blocks", "10 blocks"}, 0, c -> c.scatterRadius, (c, v) -> c.scatterRadius = v, Mode.FURNITURE);
            y = toggle(y, "Mix in other pieces from the same page and theme", c -> c.scatterMix, (c, v) -> c.scatterMix = v);
        }
        y = note(y, "Matching pieces line up end to end as you place them (hold Alt to place freely).");
        return y;
    }

    private void clearSearch() {
        query = "";
        if (search != null) search.setValue("");
    }

    private static List<Furniture> idsToItems(Collection<String> ids) {
        List<Furniture> out = new ArrayList<>();
        for (String id : ids) {
            Furniture f = FurnitureCatalog.byId(id);
            if (f != null) out.add(f);
        }
        return out;
    }

    // ================================================================== tile helpers

    private interface Setter<T> { void set(BuildSettings s, T v); }

    private static String[] range(int lo, int hi) {
        String[] out = new String[hi - lo + 1];
        for (int i = lo; i <= hi; i++) out[i - lo] = String.valueOf(i);
        return out;
    }

    private int header(int y, String text) {
        headers.add(new Header(contentX, y, text));
        return y + 12;
    }

    private int note(int y, String text) {
        headers.add(new Header(contentX, y, "§7" + text));
        return y + 12;
    }

    private int pill(int x, int y, String text, String tip, boolean selected, Consumer<BuildSettings> apply) {
        int w = font.width(text) + 12;
        tiles.add(new Tile(x, y, w, PILL, ItemStack.EMPTY, text, tip, selected, apply, null, null, null, true));
        return x + w + GAP;
    }

    /** A chip that changes the page rather than the settings (so it's never previewed). */
    private int chip(int x, int y, String text, boolean selected, Runnable run) {
        int w = font.width(text) + 10;
        tiles.add(new Tile(x, y, w, PILL, ItemStack.EMPTY, text, null, selected, c -> run.run(), null, null, null, false));
        return x + w + 2;
    }

    private int numbers(int y, String[] labels, int first, Function<BuildSettings, Integer> get, Setter<Integer> set, Mode tool) {
        int x = contentX;
        for (int i = 0; i < labels.length; i++) {
            final int v = first + i;
            if (x + font.width(labels[i]) + 12 > contentX + contentW) { x = contentX; y += PILL + 2; }
            x = pill(x, y, labels[i], null, get.apply(s) == v, c -> { set.set(c, v); if (tool != null) c.mode = tool; });
        }
        return y + PILL + 8;
    }

    private int toggle(int y, String title, Function<BuildSettings, Boolean> get, Setter<Boolean> set) {
        boolean on = get.apply(s);
        int w = font.width(title) + 30;
        tiles.add(new Tile(contentX, y, Math.min(w, contentW), PILL, ItemStack.EMPTY, (on ? "☑ " : "☐ ") + title, null, on,
                c -> set.set(c, !get.apply(c)), null, null, null, true));
        return y + PILL + 4;
    }

    /** Text options. */
    private <T extends Enum<T> & Palette.Option> int pills(int y, String title, T[] values, Function<BuildSettings, T> get, Setter<T> set, Mode tool) {
        y = header(y, title);
        int x = contentX;
        T cur = get.apply(s);
        for (T v : values) {
            int w = font.width(v.label()) + 12;
            if (x + w > contentX + contentW) { x = contentX; y += PILL + 2; }
            x = pill(x, y, v.label(), v.label(), cur == v, c -> { set.set(c, v); if (tool != null) c.mode = tool; });
        }
        return y + PILL + 8;
    }

    /** Materials: each card shows the block in 3D. */
    private <T extends Enum<T> & Palette.Option> int blocks(int y, String title, T[] values, Function<BuildSettings, T> get, Setter<T> set, Mode tool) {
        y = header(y, title);
        int x = contentX, size = 26;
        T cur = get.apply(s);
        for (T v : values) {
            if (x + size > contentX + contentW) { x = contentX; y += size + GAP; }
            ItemStack icon = v.icon();
            BlockState block = icon.getItem() instanceof BlockItem bi ? bi.getBlock().defaultBlockState() : null;
            tiles.add(new Tile(x, y, size, size, icon, block == null && icon.isEmpty() ? v.label() : null, v.label(), cur == v,
                    c -> { set.set(c, v); if (tool != null) c.mode = tool; }, null, block, null, true));
            x += size + GAP;
        }
        return y + size + 8;
    }

    /** Options whose card is a little sample built with that option (houses, roofs, fences, roads...). */
    private <T extends Enum<T> & Palette.Option> int samples(int y, T[] values, Function<BuildSettings, T> get, Setter<T> set, Mode tool, Mode sample) {
        int x = contentX, size = 46;
        T cur = get.apply(s);
        for (T v : values) {
            if (x + size > contentX + contentW) { x = contentX; y += size + 12; }
            tiles.add(new Tile(x, y, size, size, v.icon(), v.label(), v.label(), cur == v,
                    c -> { set.set(c, v); if (tool != null) c.mode = tool; }, null, null, sample, true));
            x += size + GAP;
        }
        return y + size + 14;
    }

    private static Tab tabFor(Mode m) {
        return switch (m) {
            case ROOM, WALL -> Tab.WALLS;
            case FLOOR -> Tab.FLOORS;
            case ROOF -> Tab.ROOFS;
            case WINDOW -> Tab.WINDOWS;
            case DOOR -> Tab.DOORS;
            case STAIRS -> Tab.STAIRS;
            case FENCE -> Tab.FENCES;
            case ROAD -> Tab.ROADS;
            case LAND -> Tab.LAND;
            case HOUSE -> Tab.HOUSES;
            case SIGN -> Tab.SIGNS;
            case TOWN -> Tab.TOWN;
            case IMAGE -> Tab.DRAWING;
            case FURNITURE -> Tab.FURNITURE;
            case EDIT -> Tab.EDIT;
            case SAVE -> Tab.SAVE;
        };
    }

    private static Mode modeFor(Tab t) {
        return switch (t) {
            case WALLS -> Mode.ROOM;
            case FLOORS -> Mode.FLOOR;
            case ROOFS -> Mode.ROOF;
            case WINDOWS -> Mode.WINDOW;
            case DOORS -> Mode.DOOR;
            case STAIRS -> Mode.STAIRS;
            case FENCES -> Mode.FENCE;
            case ROADS -> Mode.ROAD;
            case LAND -> Mode.LAND;
            case HOUSES -> Mode.HOUSE;
            case SIGNS -> Mode.SIGN;
            case TOWN -> Mode.TOWN;
            case DRAWING -> Mode.IMAGE;
            case FURNITURE -> Mode.FURNITURE;
            case EDIT -> Mode.EDIT;
            case SAVE -> Mode.SAVE;
            case STYLE -> ClientBuild.SETTINGS.mode;
        };
    }

    private static Mode sampleFor(Tab t) {
        return switch (t) {
            case HOUSES -> Mode.HOUSE;
            case STAIRS -> Mode.STAIRS;
            case FENCES -> Mode.FENCE;
            case ROADS -> Mode.ROAD;
            case LAND -> Mode.LAND;
            case SIGNS -> Mode.SIGN;
            default -> Mode.ROOM;
        };
    }

    private static String toolHelp(Mode m) {
        return switch (m) {
            case ROOM -> "Hold right-click and drag out a room. Draw inside a house for inner rooms.";
            case WALL -> "Hold right-click and drag a straight wall.";
            case FLOOR -> "Drag across the ground to re-floor it with your pattern.";
            case ROOF -> "Right-click any wall of a building – the roof sizes itself.";
            case WINDOW -> "Right-click the side of a wall.";
            case DOOR -> "Right-click the side of a wall. Doors snap to the floor.";
            case STAIRS -> "Right-click a floor. Stairs go up the way you face (R turns them).";
            case FENCE -> "Drag a line or a box.";
            case ROAD -> "Drag along the ground for a road with lines, pavements and lamps.";
            case LAND -> "Drag to flatten, plant gardens or trees, dig a pond or lay stepping stones.";
            case HOUSE -> "Right-click the ground for a whole house. R turns it.";
            case SIGN -> "Right-click a wall, the ground or a ceiling. Type the text in the catalog.";
            case TOWN -> "Look a town up in the catalog, then right-click the ground where its centre should go.";
            case IMAGE -> "Load a drawing in the catalog, then right-click the ground. R turns it.";
            case FURNITURE -> "Right-click the floor, a wall or a ceiling. R rotates, M mirrors.";
            case EDIT -> "Right-click anything you've built to move, repaint, re-floor, rotate or remove it.";
            case SAVE -> "Drag a box around a build to save it to My Builds.";
        };
    }

    // ================================================================== previews

    private Map<BlockPos, BlockState> sampleBlocks(BuildSettings c, Mode mode) {
        String key = mode + "|" + Arrays.toString(c.toArray()) + "|" + c.signText;
        return PREVIEWS.computeIfAbsent(key, k -> {
            try {
                return new LinkedHashMap<>(Builder.samplePreview(c, mode).blocks);
            } catch (RuntimeException e) {
                return Map.of();
            }
        });
    }

    /** Draw the catalog at its own size (Settings -> Catalog size), separate from the game's GUI scale. */
    private void applyScale() {
        if (ClientPrefs.catalogScale <= 0) return;
        com.mojang.blaze3d.platform.Window win = minecraft.getWindow();
        int max = win.calculateScale(0, minecraft.isEnforceUnicode());
        int want = Math.max(1, Math.min(max, ClientPrefs.catalogScale + 1));
        if ((int) win.getGuiScale() != want) {
            win.setGuiScale(want);
            scaled = true;
        }
        width = win.getGuiScaledWidth();
        height = win.getGuiScaledHeight();
    }

    private static String key(Tile t) {
        return t.x + "," + t.y + "," + (t.furniture != null ? t.furniture.id : t.text) + "," + t.tip;
    }

    /** Ease a tile's lift towards 1 while pointed at (or focused), back to 0 otherwise. */
    private int lift(Tile t, boolean over, float pt) {
        if (!ClientPrefs.animations) return 0;
        String k = key(t);
        float a = lift.getOrDefault(k, 0f);
        a += ((over ? 1f : 0f) - a) * Math.min(1f, pt * 0.45f);
        if (a < 0.02f && !over) { lift.remove(k); return 0; }
        lift.put(k, a);
        return Math.round(a * 2);
    }

    private void hoverTick(Tile hovered) {
        String k = hovered == null ? null : key(hovered);
        if (k != null && !k.equals(lastHover) && ClientPrefs.sounds && System.currentTimeMillis() - lastTick > 45) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.9f, 0.18f));
            lastTick = System.currentTimeMillis();
        }
        lastHover = k;
    }

    private void drawCard(GuiGraphics g, Tile t, int y, boolean over) {
        float cardYaw = 30 + (over && ClientPrefs.animations ? spin * 3 : 0);
        if (t.furniture != null) {
            MiniRender.draw(g, t.furniture, s, t.x + 1, y + 1, t.w - 2, t.h - 2, cardYaw, 25, 1f);
        } else if (t.block != null) {
            MiniRender.draw(g, Map.of(BlockPos.ZERO, t.block), t.x + 2, y + 2, t.w - 4, t.h - 4, cardYaw, 25, 1.25f);
        } else if (t.sample != null) {
            BuildSettings c = s.copy();
            t.apply.accept(c);
            Map<BlockPos, BlockState> blocks = sampleBlocks(c, t.sample);
            if (blocks.isEmpty()) g.renderItem(t.icon, t.x + (t.w - 16) / 2, y + (t.h - 16) / 2);
            else MiniRender.draw(g, blocks, t.x + 1, y + 1, t.w - 2, t.h - 2, cardYaw, 30, 1f);
        }
    }

    private void drawPreview(GuiGraphics g, Tile hovered, int mx, int my, float pt) {
        Ui.inset(g, previewX, previewY, PREVIEW_W, previewH);
        BuildSettings c = s;
        Furniture f = null;
        if (hovered != null && hovered.preview) {
            c = s.copy();
            hovered.apply.accept(c);
            f = hovered.furniture;
        }
        boolean furnitureView = tab == Tab.FURNITURE;
        if (furnitureView && f == null) f = FurnitureCatalog.byId(c.furniture);
        if (!draggingPreview) yaw += pt * 0.6f;
        if (tab == Tab.TOWN) {
            drawTownMap(g, c, mx, my);
            return;
        }
        if (tab == Tab.DRAWING) {
            drawPlan(g, c, mx, my);
            return;
        }

        String title, sub;
        if (furnitureView && f != null) {
            MiniRender.draw(g, f, c, previewX, previewY, PREVIEW_W, previewH, yaw, pitch, 1f);
            title = f.name;
            sub = f.width() + " x " + f.depth() + " x " + f.height() + (f instanceof BlueprintFurniture bp ? "  by " + bp.blueprint.author : "")
                    + (f.category == Category.ANIMATED ? "  · animated" : "");
        } else {
            MiniRender.draw(g, sampleBlocks(c, sampleFor(tab)), previewX, previewY, PREVIEW_W, previewH, yaw, pitch, 1f);
            switch (tab) {
                case HOUSES -> { title = c.kit.label() + (c.furnished ? " (furnished)" : " (empty)"); sub = c.kit.info; }
                case STAIRS -> { title = c.stairMat.label() + " stairs"; sub = c.stairWidth + " wide"; }
                case FENCES -> { title = c.fence.label(); sub = c.fenceHeight + " high" + (c.fenceGate ? ", with gate" : ""); }
                case ROADS -> { title = c.road.label(); sub = c.roadWidth + " wide" + (c.roadSidewalk ? ", pavements" : ""); }
                case LAND -> { title = c.land.label(); sub = "Drag over the ground"; }
                case SIGNS -> { title = c.sign.label(); sub = "\"" + c.signText.replace("|", " / ") + "\""; }
                default -> { title = c.wall.label() + " house"; sub = c.roofStyle.label() + " " + c.roof.label() + " roof"; }
            }
        }
        g.drawString(font, "§8drag to spin", previewX + PREVIEW_W - font.width("drag to spin") - 3, previewY + previewH - 10, 0xFFFFFFFF);
        int ty = previewY + previewH + 4;
        Ui.text(g, font, font.plainSubstrByWidth(title, PREVIEW_W), previewX + 2, ty, Ui.text());
        Ui.text(g, font, font.plainSubstrByWidth(sub, PREVIEW_W), previewX + 2, ty + 10, Ui.muted());

        // action buttons
        buttons.clear();
        int by = ty + 22;
        if (tab == Tab.SIGNS) {
            Ui.text(g, font, "Sign text:", previewX + 2, by + 6, Ui.heading());
            return;
        }
        int bx = previewX;
        if (furnitureView && f != null) {
            Furniture ff = f;
            boolean fav = ClientPrefs.FAVORITES.contains(ff.id);
            bx = addButton(bx, by, fav ? "★" : "☆", fav ? "Remove from favorites" : "Add to favorites", fav, () -> {
                ClientPrefs.toggleFavorite(ff.id);
                flash = fav ? "Removed from favorites" : "Added to favorites";
            });
            bx = addButton(bx, by, "↻ " + s.rotation * 90 + "°", "Rotate (R)", false, () -> s.rotation = (s.rotation + 1) % 4);
            bx = addButton(bx, by, "⇄", "Mirror (M)", s.mirror, () -> s.mirror = !s.mirror);
            if (ff instanceof BlueprintFurniture)
                bx = addButton(bx, by, "⇪", "Share: copy a code (and save a .simbuild file) that friends can import", false, () -> {
                    Network.CHANNEL.sendToServer(new Network.SharePacket(ff.id));
                    flash = "Making a share code...";
                });
            if (ff instanceof BlueprintFurniture)
                addButton(bx, by, "✖", "Delete this saved build", false, () -> {
                    Network.CHANNEL.sendToServer(new Network.DeletePacket(ff.id));
                    flash = "Deleting...";
                });
            by += 22;
        }
        if (tab != Tab.EDIT && tab != Tab.SAVE && tab != Tab.STYLE) {
            addButton(previewX, by, "▶ Place it", "Close the catalog and start placing", false, () -> {
                s.mode = modeFor(tab);
                onClose();
            });
        }
        drawButtons(g, mx, my);
    }

    /** A top-down map of the looked-up town in the preview box, plus Look up / Place buttons. */
    private void drawTownMap(GuiGraphics g, BuildSettings c, int mx, int my) {
        int x0 = previewX + 2, y0 = previewY + 2, w = PREVIEW_W - 4, h = previewH - 4;
        g.fill(x0, y0, x0 + w, y0 + h, 0xFF1B2A1E);
        com.simbuild.build.TownData.Result r = TownPreview.result;
        if (r != null) {
            float radius = (float) (BuildSettings.TOWN_RADII[c.townRadius] * BuildSettings.TOWN_SCALES[c.townScale]);
            float k = Math.min(w, h) / (2f * radius);
            int cx = x0 + w / 2, cy = y0 + h / 2;
            g.enableScissor(x0, y0, x0 + w, y0 + h);
            if (c.townRoads) for (com.simbuild.build.TownData.Shape road : r.roads()) {
                for (int i = 0; i + 1 < road.xs().length; i++) mapLine(g, cx, cy, k, road.xs()[i], road.zs()[i], road.xs()[i + 1], road.zs()[i + 1], 0xFF8A8F99);
            }
            for (com.simbuild.build.TownData.Shape b : r.buildings()) {
                for (int i = 0; i + 1 < b.xs().length; i++) mapLine(g, cx, cy, k, b.xs()[i], b.zs()[i], b.xs()[i + 1], b.zs()[i + 1], 0xFFFFC870);
            }
            g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFF4040);
            g.disableScissor();
            g.drawString(font, "N \u2191", x0 + 3, y0 + 3, 0xFFFFFFFF);
        } else {
            g.drawCenteredString(font, "\u00a77No town yet", x0 + w / 2, y0 + h / 2 - 4, 0xFFFFFFFF);
        }
        int ty = previewY + previewH + 4;
        String title = r != null ? r.name() : "Real Town";
        Ui.text(g, font, font.plainSubstrByWidth(title, PREVIEW_W), previewX + 2, ty, Ui.text());
        Ui.text(g, font, font.plainSubstrByWidth(TownPreview.loading ? "Looking up..." : TownPreview.status, PREVIEW_W), previewX + 2, ty + 10, Ui.muted());
        g.drawString(font, "Town or coordinates:", previewX + 2, ty + 22, Ui.heading());
        buttons.clear();
        int by = ty + 50;
        int bx = addButton(previewX, by, TownPreview.loading ? "\u231b..." : "\u2315 Look up", "Find it on OpenStreetMap and show a map", false, () -> TownPreview.lookup(s));
        addButton(bx, by, "\u25b6 Place it", "Close the catalog, then right-click the ground for the town centre", false, () -> {
            s.mode = Mode.TOWN;
            onClose();
        });
        drawButtons(g, mx, my);
    }

    /** The floor plan read from the drawing, as a coloured map. */
    private void drawPlan(GuiGraphics g, BuildSettings c, int mx, int my) {
        int x0 = previewX + 2, y0 = previewY + 2, w = PREVIEW_W - 4, h = previewH - 4;
        g.fill(x0, y0, x0 + w, y0 + h, 0xFFF2EEE2);
        com.simbuild.build.ImageAnalyzer.Plan p = ImageDrawing.plan(c);
        if (p != null) {
            float k = Math.min(w / (float) p.w(), h / (float) p.h());
            int ox = x0 + (int) ((w - p.w() * k) / 2), oy = y0 + (int) ((h - p.h() * k) / 2);
            for (int y = 0; y < p.h(); y++)
                for (int x = 0; x < p.w(); x++) {
                    int col = switch (p.grid()[y * p.w() + x]) {
                        case com.simbuild.build.ImagePlan.WALL -> 0xFF2A2A30;
                        case com.simbuild.build.ImagePlan.WINDOW -> 0xFF4070E0;
                        case com.simbuild.build.ImagePlan.DOOR -> 0xFFD03030;
                        case com.simbuild.build.ImagePlan.GARDEN -> 0xFF5AAA50;
                        case com.simbuild.build.ImagePlan.FLOOR, com.simbuild.build.ImagePlan.INSIDE -> c.imgFloors ? 0xFFD8B880 : 0;
                        default -> 0;
                    };
                    if (col == 0) continue;
                    g.fill(ox + (int) (x * k), oy + (int) (y * k), ox + (int) ((x + 1) * k), oy + (int) ((y + 1) * k), col);
                }
            g.drawString(font, "\u2191 away from you", x0 + 2, y0 + 2, 0xFF606060, false);
        } else {
            g.drawCenteredString(font, "\u00a78No drawing yet", x0 + w / 2, y0 + h / 2 - 4, 0xFFFFFFFF);
        }
        int ty = previewY + previewH + 4;
        Ui.text(g, font, font.plainSubstrByWidth(ImageDrawing.name(), PREVIEW_W), previewX + 2, ty, Ui.text());
        Ui.text(g, font, font.plainSubstrByWidth(ImageDrawing.status, PREVIEW_W), previewX + 2, ty + 10, Ui.muted());
        buttons.clear();
        int bx = addButton(previewX, ty + 24, "\u2750 Choose...", "Pick a picture with your file picker", false, ImageDrawing::choose);
        addButton(bx, ty + 24, "\u25b6 Place it", "Close the catalog, then right-click the ground", false, () -> {
            s.mode = Mode.IMAGE;
            onClose();
        });
        drawButtons(g, mx, my);
    }

    /** Drag a picture onto the catalog to load it as a drawing. */
    @Override
    public void onFilesDrop(java.util.List<java.nio.file.Path> paths) {
        for (java.nio.file.Path p : paths) {
            String n = p.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            if (n.endsWith(".simbuild") || ((n.endsWith(".txt") || n.endsWith(".snbt")) && SimBuildApi.importer() != null)) {
                minecraft.setScreen(new ImportScreen(this, p));
                return;
            }
            if (ImageDrawing.isImage(p)) {
                ImageDrawing.load(p);
                s.mode = Mode.IMAGE;
                setTab(Tab.DRAWING);
                flash = "Loaded " + p.getFileName();
                return;
            }
        }
        flash = "That isn't a picture (PNG, JPG, BMP or GIF)";
    }

    private static void mapLine(GuiGraphics g, int cx, int cy, float k, int ax, int az, int bx, int bz, int color) {
        int x0 = cx + Math.round(ax * k), y0 = cy + Math.round(az * k), x1 = cx + Math.round(bx * k), y1 = cy + Math.round(bz * k);
        for (int[] p : com.simbuild.build.TownData.line(x0, y0, x1, y1)) g.fill(p[0], p[1], p[0] + 1, p[1] + 1, color);
    }

    /** Action buttons: Place is green, delete is red, toggled-on ones blue; the favourite button shows a star. */
    private void drawButtons(GuiGraphics g, int mx, int my) {
        for (Button b : buttons) {
            boolean over = mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h;
            boolean star = b.label.equals("\u2605") || b.label.equals("\u2606");
            Ui.Color c = b.label.startsWith("\u25b6") ? Ui.Color.GREEN : b.label.startsWith("\u2716") ? Ui.Color.RED
                    : b.on && !star ? Ui.Color.BLUE : Ui.Color.WHITE;
            if (star && Ui.paper()) {
                Ui.button(g, b.x, b.y, b.w, b.h, c, over, false, true);
                Ui.star(g, font, b.x + (b.w - 13) / 2, b.y + 2, 13, b.on);
            } else {
                Ui.button(g, font, b.x, b.y, b.w, b.h, b.label, c, over, b.on && !Ui.paper(), true);
            }
        }
    }

    private int addButton(int x, int y, String label, String tip, boolean on, Runnable run) {
        int w = Math.max(22, font.width(label) + 12);
        buttons.add(new Button(x, y, w, 18, label, tip, on, run));
        return x + w + 3;
    }

    // ================================================================== rendering

    private int rowH() {
        return Math.max(15, Math.min(22, (H - HEADER - 24) / (Mode.values().length + 1)));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        // searching can jump to the Furniture page without rebuilding; hide text boxes from other pages
        for (EditBox b : signLines) if (b != null) b.visible = tab == Tab.SIGNS;
        if (townBox != null) townBox.visible = tab == Tab.TOWN;
        spin += pt * 1.5f;
        scroll += (scrollTarget - scroll) * Math.min(1, pt * 0.6f);
        super.renderBackground(g, mx, my, pt);
        Ui.window(g, left, top, W, H);
        Ui.titleBar(g, left, top, W, HEADER);
        g.drawString(font, "§lSimBuild", left + 8, top + 8, Ui.titleText());
        g.drawString(font, "Build & Buy" + (realistic() ? "  §d✦ Realistic" : ""), left + 62, top + 8, 0xFFFFFFFF);
        // the look switch, left of the search box
        styleX = left + W - 150 - 58;
        boolean styleOver = mx >= styleX && mx < styleX + 52 && my >= top + 4 && my < top + 20;
        Ui.button(g, font, styleX, top + 4, 52, 16, "\u2699 Settings", Ui.Color.WHITE, styleOver, false, true);
        for (net.minecraft.client.gui.components.Renderable r : renderables)
            if (r instanceof EditBox b) Ui.field(g, b);

        // sidebar: Style page + every tool
        String toolHover = null;
        int ty = top + HEADER + 6, rowH = rowH();
        for (int i = -1; i < Mode.values().length; i++) {
            Mode m = i < 0 ? null : Mode.values()[i];
            boolean sel = m == null ? tab == Tab.STYLE : s.mode == m && tab != Tab.STYLE;
            boolean over = mx >= left + PAD && mx < left + PAD + TOOL_W && my >= ty && my < ty + rowH - 2;
            Ui.tab(g, left + PAD, ty, TOOL_W, rowH - 2, sel, over);
            g.renderItem(m == null ? new ItemStack(Items.PAINTING) : m.icon(), left + PAD + 4, ty + (rowH - 18) / 2);
            Ui.text(g, font, m == null ? "Style" : m.label(), left + PAD + 24, ty + (rowH - 8) / 2 - 1, Ui.tabText(sel));
            if (over) toolHover = m == null ? "Style packs, build quality and weathering" : toolHelp(m);
            ty += rowH;
        }

        // content
        int viewTop = contentTop, oy = viewTop - (int) scroll;
        g.enableScissor(contentX - 2, viewTop - 2, contentX + contentW + 2, viewTop + viewH);
        for (Header h : headers) {
            int hy = h.y + oy;
            if (hy > viewTop - 12 && hy < viewTop + viewH) Ui.text(g, font, Ui.fix(h.text), h.x, hy, Ui.heading());
        }
        Tile hovered = null;
        Tile focused = focus >= 0 && focus < tiles.size() ? tiles.get(focus) : null;
        for (Tile t : tiles) {
            int y = t.y + oy;
            if (y + t.h + 12 < viewTop || y > viewTop + viewH) continue;
            boolean over = my >= viewTop && my < viewTop + viewH && mx >= t.x && mx < t.x + t.w && my >= y && my < y + t.h;
            if (over) hovered = t;
            y -= lift(t, over || t == focused, pt);
            if (t == focused) g.renderOutline(t.x - 2, y - 2, t.w + 4, t.h + 4, Ui.paper() ? 0xFF2F5FB0 : 0xFFFFD34D);
            boolean card = t.furniture != null || t.block != null || t.sample != null;
            if (card) {
                Ui.card(g, t.x, y, t.w, t.h, t.selected, over);
                drawCard(g, t, y, over); // its scissor nests inside ours (GuiGraphics keeps a stack)
            } else {
                int col = Ui.chip(g, t.x, y, t.w, t.h, t.selected, over);
                int tx = t.x + 6;
                if (!t.icon.isEmpty()) { g.renderItem(t.icon, t.x + 3, y + 2); tx = t.x + 22; }
                if (t.text != null) g.drawString(font, t.text, tx, y + (t.h - 8) / 2 - (Ui.paper() ? 1 : 0), col, !Ui.paper() || t.selected);
            }
            if (card && t.sample != null && t.text != null)
                Ui.centred(g, font, font.plainSubstrByWidth(t.text, t.w + 2), t.x + t.w / 2, y + t.h + 2, t.selected ? (Ui.paper() ? 0xFF2F5FB0 : GOLD) : Ui.muted());
            if (card && t.furniture != null && ClientPrefs.FAVORITES.contains(t.furniture.id))
                Ui.star(g, font, t.x + t.w - 10, y + 1, 9, true);
        }
        g.disableScissor();

        // scrollbar (drag it, or use the wheel)
        if (contentH > viewH) {
            int barX = contentX + contentW + 3;
            int barH = Math.max(16, viewH * viewH / contentH);
            int barY = viewTop + (int) ((viewH - barH) * scroll / Math.max(1, contentH - viewH));
            Ui.scrollbar(g, barX, viewTop, viewH, barY, barH, draggingScroll);
        }

        hoverTick(hovered);
        if (hovered == null && focused != null) hovered = focused;
        drawPreview(g, hovered, mx, my, pt);

        // footer
        String foot = toolHover != null ? toolHover : flash.isEmpty() ? toolHelp(s.mode) : "§a" + flash;
        Ui.footer(g, left, top + H - 15, W, 15);
        Ui.text(g, font, font.plainSubstrByWidth(Ui.fix(foot.replace("§a", Ui.paper() ? "§2" : "§a")), W - 200), left + 8, top + H - 11, Ui.muted());
        String keys = "B close · arrows+Enter pick · Tab tool · Z/Y undo/redo";
        Ui.text(g, font, keys, left + W - font.width(keys) - 8, top + H - 11, Ui.paper() ? 0xFFA89080 : 0xFF5A6B80);

        super.render(g, mx, my, pt);
        String tip = hovered != null ? hovered.tip : null;
        for (Button b : buttons) if (mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h) tip = b.tip;
        if (tip != null) g.renderTooltip(font, Component.literal(tip), mx, my);
    }

    // ================================================================== input

    private void click() {
        if (ClientPrefs.sounds) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.2f, 0.35f));
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        // switch between the paper and classic looks
        if (mx >= styleX && mx < styleX + 52 && my >= top + 4 && my < top + 20) {
            click();
            minecraft.setScreen(new SettingsScreen(this));
            return true;
        }
        // sidebar
        int ty = top + HEADER + 6, rowH = rowH();
        for (int i = -1; i < Mode.values().length; i++) {
            if (mx >= left + PAD && mx < left + PAD + TOOL_W && my >= ty && my < ty + rowH) {
                click();
                if (i < 0) setTab(Tab.STYLE);
                else {
                    s.mode = Mode.values()[i];
                    setTab(tabFor(s.mode));
                }
                flash = "";
                return true;
            }
            ty += rowH;
        }
        for (Button b : buttons) {
            if (mx >= b.x && mx < b.x + b.w && my >= b.y && my < b.y + b.h) {
                click();
                b.run.run();
                if (minecraft.screen == this) layout();
                return true;
            }
        }
        // scrollbar
        int barX = contentX + contentW + 3;
        if (contentH > viewH && mx >= barX - 2 && mx < barX + 6 && my >= contentTop && my < contentTop + viewH) {
            draggingScroll = true;
            return true;
        }
        if (mx >= previewX && mx < previewX + PREVIEW_W && my >= previewY && my < previewY + previewH) {
            draggingPreview = true;
            return true;
        }
        if (my < contentTop || my >= contentTop + viewH) return false;
        int oy = contentTop - (int) scroll;
        for (Tile t : tiles) {
            if (mx >= t.x && mx < t.x + t.w && my >= t.y + oy && my < t.y + oy + t.h) {
                click();
                focus = -1;
                t.apply.accept(s);
                if (t.furniture != null) flash = "Selected " + t.furniture.name + " – right-click in the world to place";
                Tab want = tabFor(s.mode);
                if (tab != Tab.STYLE && tab != Tab.EDIT && want != tab && t.furniture == null) setTab(want);
                else layout();
                return true;
            }
        }
        return false;
    }

    /** Keyboard: move focus to the nearest tile in a direction. */
    private void moveFocus(int dx, int dy) {
        if (tiles.isEmpty()) return;
        if (focus < 0 || focus >= tiles.size()) {
            focus = 0;
            reveal();
            return;
        }
        Tile cur = tiles.get(focus);
        int cx = cur.x + cur.w / 2, cy = cur.y + cur.h / 2, best = -1;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < tiles.size(); i++) {
            if (i == focus) continue;
            Tile t = tiles.get(i);
            int tx = t.x + t.w / 2, ty = t.y + t.h / 2;
            int along = dx != 0 ? (tx - cx) * dx : (ty - cy) * dy, across = dx != 0 ? Math.abs(ty - cy) : Math.abs(tx - cx);
            if (along <= 2) continue;
            // stay on the same row/column where possible
            double d = along + across * 3.0;
            if (d < bestD) { bestD = d; best = i; }
        }
        if (best >= 0) {
            focus = best;
            reveal();
            if (ClientPrefs.sounds) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.9f, 0.18f));
        }
    }

    /** Scroll so the focused tile is in view. */
    private void reveal() {
        if (focus < 0 || focus >= tiles.size()) return;
        Tile t = tiles.get(focus);
        float maxScroll = Math.max(0, contentH - viewH);
        int rel = t.y; // tiles are laid out in content space (0 = top of the list)
        if (rel - 14 < scrollTarget) scrollTarget = Math.max(0, rel - 14);
        else if (rel + t.h + 14 > scrollTarget + viewH) scrollTarget = Math.min(maxScroll, rel + t.h + 14 - viewH);
    }

    private void setTab(Tab t) {
        if (tab != t) {
            tab = t;
            focus = -1;
            scroll = scrollTarget = 0;
            rebuildWidgets();
        } else {
            layout();
        }
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingPreview) {
            yaw += (float) dx * 2;
            pitch = Math.max(-10, Math.min(80, pitch + (float) dy));
            return true;
        }
        if (draggingScroll) {
            float frac = (float) (my - contentTop) / viewH;
            scroll = scrollTarget = Math.max(0, Math.min(contentH - viewH, frac * contentH - viewH / 2f));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        draggingPreview = false;
        draggingScroll = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double delta) {
        if (contentH <= viewH) return false;
        scrollTarget = Math.max(0, Math.min(contentH - viewH, scrollTarget - (float) delta * 30));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean typing = (search != null && search.isFocused()) || (townBox != null && townBox.isFocused())
                || Arrays.stream(signLines).anyMatch(b -> b != null && b.isFocused());
        if (townBox != null && townBox.isFocused() && (key == 257 || key == 335)) {
            TownPreview.lookup(s);
            return true;
        }
        if (typing) {
            if (key == 256) { onClose(); return true; }
            // down from the search box goes into the results
            if (key == 264 && search != null && search.isFocused() && !tiles.isEmpty()) {
                search.setFocused(false);
                setFocused(null);
                focus = 0;
                reveal();
                return true;
            }
            return super.keyPressed(key, scan, mods);
        }
        switch (key) {
            case 262, 263, 264, 265 -> { // right, left, down, up
                moveFocus(key == 262 ? 1 : key == 263 ? -1 : 0, key == 264 ? 1 : key == 265 ? -1 : 0);
                return true;
            }
            case 257, 335, 32 -> { // enter, keypad enter, space
                if (focus >= 0 && focus < tiles.size()) {
                    Tile t = tiles.get(focus);
                    click();
                    t.apply.accept(s);
                    if (t.furniture != null) flash = "Selected " + t.furniture.name + " – right-click in the world to place";
                    Tab want = tabFor(s.mode);
                    if (tab != Tab.STYLE && tab != Tab.EDIT && want != tab && t.furniture == null) { focus = -1; setTab(want); }
                    else layout();
                    return true;
                }
            }
            case 258 -> { // tab: next / previous tool
                int n = Mode.values().length, i = tab == Tab.STYLE ? -1 : s.mode.ordinal();
                i = Math.floorMod(i + ((mods & 1) != 0 ? -1 : 1) + 1, n + 1) - 1;
                click();
                focus = -1;
                if (i < 0) setTab(Tab.STYLE);
                else { s.mode = Mode.values()[i]; setTab(tabFor(s.mode)); }
                return true;
            }
            default -> {}
        }
        if (ClientModEvents.CATALOG.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() {
        ClientPrefs.save();
        // back to the game's own GUI scale
        if (scaled) {
            scaled = false;
            minecraft.resizeDisplay();
        }
    }

    @Override
    public void tick() {
        // saved builds can arrive while the screen is open
        if (tab == Tab.FURNITURE && minecraft != null && minecraft.level != null && minecraft.level.getGameTime() % 20 == 0) layout();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}

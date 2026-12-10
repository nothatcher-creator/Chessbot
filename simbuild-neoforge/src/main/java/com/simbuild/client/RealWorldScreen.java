package com.simbuild.client;

import com.simbuild.build.TownData;
import com.simbuild.world.RealChunkGenerator;
import com.simbuild.world.RealSettings;
import com.simbuild.world.RealWorld;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** "Customize" screen for the Real Place world type: type a town and choose what gets built. */
public class RealWorldScreen extends Screen {
    @Override
    public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float pt) {}

    public static final ResourceKey<WorldPreset> PRESET = ResourceKey.create(Registries.WORLD_PRESET, ResourceLocation.fromNamespaceAndPath("simbuild", "real"));

    private final CreateWorldScreen parent;
    private final ChunkGenerator original;
    private RealSettings.Location location;
    private RealSettings.Options o;

    private EditBox place;
    private Button find;
    private Component found = Component.empty();
    private boolean searching;

    // option values
    private int area, buildings, outside, groundY, hills;
    private boolean roofs, windows, floors, doors, roads, pavements, water, rail, parks, trees, terrain, detailed, details, shapes, explore, cover, fences;
    private int treeMode, myHouses;
    private boolean oneHouse;

    private static final double[] AREAS = {0, 1, 2, 4, 8};
    private static final double[] HILLS = {0.5, 1.0, 1.5, 2.0};

    public RealWorldScreen(CreateWorldScreen parent, WorldCreationContext ctx) {
        super(Component.literal("Real Place"));
        this.parent = parent;
        this.original = ctx.selectedDimensions().overworld();
        RealSettings s = original instanceof RealChunkGenerator g ? g.settings
                : new RealSettings(new RealSettings.Location("", 0, 0, 0, 0, 0, 0, 0), RealSettings.Options.defaults());
        location = s.location();
        o = s.options();
        for (int i = 0; i < AREAS.length; i++) if (AREAS[i] == location.areaKm()) area = i;
        buildings = o.buildings();
        roofs = o.pitchedRoofs(); windows = o.windows(); floors = o.floors(); doors = o.doors();
        roads = o.roads(); pavements = o.pavements(); water = o.water(); rail = o.rail(); parks = o.parks(); trees = o.trees();
        treeMode = !o.trees() ? 0 : o.realTrees() ? 2 : 1;
        terrain = o.realTerrain(); outside = o.outside(); groundY = o.groundY(); detailed = o.detailed(); details = o.streetDetails();
        shapes = o.realShapes(); explore = o.explore(); cover = o.landCover(); fences = o.fences();
        myHouses = o.myHouses(); oneHouse = o.oneHouse();
        hills = 1;
        for (int i = 0; i < HILLS.length; i++) if (HILLS[i] == o.hillScale()) hills = i;
        if (location.isSet()) found = describe();
    }

    private static CycleButton<Boolean> toggle(String name, boolean value, String tip, java.util.function.Consumer<Boolean> set) {
        return CycleButton.onOffBuilder(value).withTooltip(v -> Tooltip.create(Component.literal(tip)))
                .create(0, 0, 10, 20, Component.literal(name), (b, v) -> set.accept(v));
    }

    private static <T> CycleButton<T> choice(String name, List<T> values, T value, Function<T, String> label, String tip, java.util.function.Consumer<T> set) {
        return CycleButton.<T>builder(v -> Component.literal(label.apply(v))).withValues(values).withInitialValue(value)
                .withTooltip(v -> Tooltip.create(Component.literal(tip)))
                .create(0, 0, 10, 20, Component.literal(name), (b, v) -> set.accept(v));
    }

    @Override
    protected void init() {
        int cx = width / 2;
        place = new EditBox(font, cx - 155, 38, 230, 20, Component.literal("Place"));
        place.setMaxLength(200);
        place.setHint(Component.literal("Town, address or lat, lon").withStyle(ChatFormatting.DARK_GRAY));
        if (location.isSet()) place.setValue(location.place());
        addRenderableWidget(Ui.styleField(place));
        find = addRenderableWidget(Button.builder(Component.literal("Find"), b -> lookUp()).bounds(cx + 80, 38, 75, 20).build());

        List<CycleButton<?>> opts = new ArrayList<>();
        opts.add(choice("Make", List.of(false, true), oneHouse, v -> v ? "One house" : "A town",
                "One house: type an address and just that building is made, in LittleTiles detail, with its street and garden round it. "
                + "It uses everything the map knows: storeys, height, roof shape, colours, materials and doors. "
                + "If the map only has its outline, you get a plain shell to finish yourself.",
                v -> { oneHouse = v; found = describe(); }));
        opts.add(choice("Area", List.of(0, 1, 2, 3, 4), area, i -> i == 0 ? "Whole town" : (int) AREAS[i] + " km",
                "How much to load. \"Whole town\" uses the town's own outline (up to 10 km across).", v -> { area = v; found = describe(); }));
        opts.add(choice("Buildings", List.of(0, 1, 2, 3, 4), buildings, i -> switch (i) {
                    case 0 -> "None"; case 1 -> "Flat outlines"; case 2 -> "Flat floor plans"; case 3 -> "One storey"; default -> "Full height";
                }, "Flat = just the footprint on the ground to build on yourself. Full height uses real heights and storeys.", v -> buildings = v));
        opts.add(toggle("Pitched roofs", roofs, "Houses get sloped roofs; big and tall buildings stay flat.", v -> roofs = v));
        opts.add(toggle("Real buildings", detailed, "Shops, banks, churches, houses and garages become matching Town Pack and landmark builds "
                + "where one fits the real plot (needs the LittleTiles addon). Also uses real roof shapes, colours and materials.", v -> detailed = v));
        opts.add(choice("Your houses", List.of(0, 1, 2, 3), myHouses, i -> switch (i) {
                    case 0 -> "Off"; case 1 -> "A few"; case 2 -> "Some"; default -> "All that fit";
                }, "Real houses and garages become your own builds where one is about the right size: My House, My Garage "
                + "and LittleTiles builds you've imported. Needs Real buildings on.", v -> myHouses = v));
        opts.add(toggle("Windows", windows, "Glass windows in the walls.", v -> windows = v));
        opts.add(toggle("Floors inside", floors, "A floor every storey inside buildings.", v -> floors = v));
        opts.add(toggle("Doorways", doors, "An opening in the longest wall of each building.", v -> doors = v));
        opts.add(toggle("Roads", roads, "Streets with yellow centre lines, and footpaths.", v -> roads = v));
        opts.add(toggle("Pavements", pavements, "Sidewalks along streets.", v -> pavements = v));
        opts.add(toggle("Water", water, "Rivers, lakes and ponds.", v -> water = v));
        opts.add(toggle("Train tracks", rail, "Railways with rails on gravel.", v -> rail = v));
        opts.add(toggle("Parks & fields", parks, "Parks, grass, forests, farmland, beaches and car parks.", v -> parks = v));
        opts.add(toggle("Bridges & details", details, "Bridges over rivers, roads and railways (with railings, piers and lamps), "
                + "roads and streams in tunnels left out, street lamps, real trees, zebra crossings and sports pitch lines.", v -> details = v));
        opts.add(choice("Trees", List.of(0, 1, 2), treeMode, i -> switch (i) {
                    case 0 -> "None"; case 1 -> "Natural"; default -> "Only real";
                }, "Natural: trees scattered through woods and parks (and the odd one in yards). Only real: a tree only where "
                + "OpenStreetMap has one - single trees, rows of trees and woods - using its type (oak, birch, conifer, "
                + "blossom) and height where they're mapped. Some towns have few trees mapped.", v -> treeMode = v));
        opts.add(toggle("Building shapes", shapes, "Buildings mapped in parts get their real shape: towers on top of lower blocks, "
                + "setbacks, overhangs, domes, spires, pyramids and cones.", v -> shapes = v));
        opts.add(toggle("Fences & walls", fences, "Mapped fences, walls, hedges, railings and gates, in the material the map gives.", v -> fences = v));
        opts.add(toggle("Satellite cover", cover, "Uses ESA WorldCover satellite land cover (10 m) for places the street map leaves blank: "
                + "woods where there really are trees, crops, scrub, wetland, bare ground and snow. Downloads a little more.", v -> cover = v));
        opts.add(toggle("Explore beyond", explore, "Keeps going past the edge of the town: more of the real map downloads as you walk "
                + "out, so you can travel to the next town. Needs internet while you play.", v -> explore = v));
        opts.add(toggle("Real hills", terrain, "Uses real ground heights (downloaded too). Off = perfectly flat.", v -> terrain = v));
        opts.add(choice("Hill height", List.of(0, 1, 2, 3), hills, i -> "x" + HILLS[i], "Makes hills flatter or steeper (with Real hills on).", v -> hills = v));
        opts.add(choice("Outside town", List.of(0, 1, 2), outside, i -> switch (i) {
                    case 0 -> "Grass"; case 1 -> "Forest"; default -> "Ocean";
                }, "What the world looks like past the edge of the map.", v -> outside = v));
        opts.add(choice("Ground height", List.of(-40, 0, 40, 64, 100), groundY, i -> "Y " + i,
                "The height of the town's middle. Lower leaves more room for tall buildings and hills.", v -> groundY = v));

        int cols = width >= 440 ? 4 : 3, w = 102, gap = 2, x0 = cx - (cols * w + (cols - 1) * gap) / 2, y0 = 82;
        for (int i = 0; i < opts.size(); i++) {
            CycleButton<?> b = opts.get(i);
            b.setX(x0 + (i % cols) * (w + gap));
            b.setY(y0 + (i / cols) * 22);
            b.setWidth(w);
            addRenderableWidget(b);
        }
        int bottom = Math.min(height - 26, y0 + ((opts.size() + cols - 1) / cols) * 22 + 22);
        panelBottom = bottom;
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> done()).bounds(cx - 155, bottom, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> onClose()).bounds(cx + 5, bottom, 150, 20).build());
        setInitialFocus(place);
    }

    private int panelBottom;

    /** Status colours (green/red/grey) darkened so they read on paper. */
    private static int darker(int rgb) {
        int r = (rgb >> 16 & 255) * 3 / 5, gr = (rgb >> 8 & 255) * 3 / 5, b = (rgb & 255) * 3 / 5;
        return 0xFF000000 | r << 16 | gr << 8 | b;
    }

    private Component describe() {
        if (!location.isSet()) return Component.empty();
        RealSettings.Location l = new RealSettings.Location(location.place(), location.lat(), location.lon(), location.south(),
                location.north(), location.west(), location.east(), oneHouse ? RealSettings.Options.ONE_HOUSE_KM : AREAS[area]);
        if (oneHouse) return Component.literal("✔ " + location.place()).withStyle(ChatFormatting.GREEN)
                .append(Component.literal("  (just this house)").withStyle(ChatFormatting.GRAY));
        double[] a = l.area();
        double km1 = (a[1] - a[0]) * 110.54, km2 = (a[3] - a[2]) * 111.32 * Math.cos(Math.toRadians(l.lat()));
        String size = String.format(Locale.ROOT, "%.1f x %.1f km", km2, km1);
        return Component.literal("✔ " + location.place()).withStyle(ChatFormatting.GREEN)
                .append(Component.literal("  (" + size + ")").withStyle(ChatFormatting.GRAY));
    }

    private void lookUp() {
        String q = place.getValue().trim();
        if (q.isEmpty() || searching) return;
        searching = true;
        find.active = false;
        found = Component.literal("Searching...").withStyle(ChatFormatting.GRAY);
        CompletableFuture.supplyAsync(() -> {
            try {
                return TownData.findPlace(q, oneHouse);
            } catch (Exception e) {
                throw new RuntimeException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
            }
        }).whenComplete((p, err) -> Minecraft.getInstance().execute(() -> {
            searching = false;
            find.active = true;
            if (err != null || p == null) {
                Throwable c = err != null && err.getCause() != null ? err.getCause() : err;
                found = Component.literal("Couldn't find that: " + (c == null ? "no results" : c.getMessage())).withStyle(ChatFormatting.RED);
                return;
            }
            location = new RealSettings.Location(p.name(), p.lat(), p.lon(), p.south(), p.north(), p.west(), p.east(), AREAS[area]);
            found = describe();
            place.setValue(p.name());
        }));
    }

    private void done() {
        // typed a place but didn't press Find: look it up first
        if (!location.isSet() || !place.getValue().trim().equals(location.place())) {
            if (!place.getValue().isBlank()) lookUp();
            else found = Component.literal(oneHouse ? "Type an address first" : "Type a town first").withStyle(ChatFormatting.RED);
            return;
        }
        RealSettings.Location l = new RealSettings.Location(location.place(), location.lat(), location.lon(), location.south(),
                location.north(), location.west(), location.east(), oneHouse ? RealSettings.Options.ONE_HOUSE_KM : AREAS[area]);
        // one house: the building itself always comes out whole, and there's nothing more to explore
        RealSettings.Options opt = new RealSettings.Options(oneHouse ? RealSettings.Options.FULL : buildings, roofs, windows, floors, doors,
                roads, pavements, water, rail, parks, treeMode > 0, terrain, HILLS[hills], outside, groundY, detailed || oneHouse, details,
                treeMode == 2, shapes, explore && !oneHouse, cover, fences, myHouses, oneHouse);
        RealChunkGenerator gen = new RealChunkGenerator(original.getBiomeSource(), new RealSettings(l, opt));
        parent.getUiState().updateDimensions((reg, dims) -> dims.replaceOverworldGenerator(reg, gen));
        minecraft.setScreen(parent);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && place.isFocused()) {
            lookUp();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        super.renderBackground(g, mx, my, pt);
        if (Ui.paper()) {
            int cx = width / 2, bottom = Math.min(height - 2, panelBottom + 26);
            Ui.window(g, cx - 168, 2, 336, bottom - 2);
            Ui.titleBar(g, cx - 164, 5, 328, 15);
            Ui.fields(g, children());
        }
        Ui.centred(g, font, "§l" + title.getString(), width / 2, 9, Ui.paper() ? Ui.titleText() : 0xFFFFFFFF);
        Ui.centred(g, font, "Turn a real town into your world - map data © OpenStreetMap contributors", width / 2, 24, Ui.muted());
        Ui.text(g, font, found.getString(), width / 2 - 155, 64, found.getStyle().getColor() != null && Ui.paper()
                ? darker(found.getStyle().getColor().getValue()) : 0xFFFFFFFF);
        super.render(g, mx, my, pt);
        Ui.skin(g, font, children(), "Done", "Find");
    }

    /** Shows what a Real Place world is downloading while it opens. */
    @net.neoforged.fml.common.EventBusSubscriber(modid = "simbuild", bus = net.neoforged.fml.common.EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
    public static final class Status {
        private Status() {}

        @SubscribeEvent
        public static void render(ScreenEvent.Render.Post e) {
            String s = RealWorld.status;
            if (s == null) return;
            Screen sc = e.getScreen();
            GuiGraphics g = e.getGuiGraphics();
            Minecraft mc = Minecraft.getInstance();
            g.drawCenteredString(mc.font, Component.literal("Real Place: " + s).withStyle(ChatFormatting.YELLOW), sc.width / 2, sc.height - 30, 0xFFFF55);
            g.drawCenteredString(mc.font, Component.literal("(the first time a big town opens it can take a few minutes)").withStyle(ChatFormatting.GRAY),
                    sc.width / 2, sc.height - 18, 0xAAAAAA);
        }
    }
}

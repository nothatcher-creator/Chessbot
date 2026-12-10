package com.simbuild.build;

import com.simbuild.build.Palette.*;

/** The player's current catalog selections. Lives on the client and is sent with every build action. */
public class BuildSettings {
    public static final int MIN_HEIGHT = 2, MAX_HEIGHT = 12;

    public Mode mode = Mode.ROOM;
    // walls
    public WallMat wall = WallMat.PLASTER;
    public Trim trim = Trim.DARK_OAK_LOG;
    public int height = 4;
    public boolean autoHeight = true;
    /** Bottom row in a second material (wainscoting). */
    public boolean twoTone = false;
    public WallMat wall2 = WallMat.DARK_OAK;
    /** Top row in the trim material, like a timber beam. */
    public boolean topBand = false;
    public Foundation foundation = Foundation.NONE;
    /** 0-3: how much moss/cracks/patina gets mixed in. */
    public int weathering = 0;
    // floors
    public FloorMat floor = FloorMat.SPRUCE;
    public FloorMat floor2 = FloorMat.DARK_OAK;
    public FloorPattern floorPattern = FloorPattern.SOLID;
    public boolean autoFloor = true;
    /** Rooms get a ceiling (which is also the floor of the storey above). */
    public boolean ceiling = false;
    // roofs
    public RoofMat roof = RoofMat.DARK_OAK;
    public RoofStyle roofStyle = RoofStyle.GABLE;
    public int overhang = 1;
    public boolean chimney = false;
    // windows & doors
    public WindowStyle window = WindowStyle.STANDARD;
    public Glass glass = Glass.CLEAR;
    public Frame frame = Frame.BOTH;
    public Wood wood = Wood.SPRUCE;
    /** Moves windows up/down relative to where you click. */
    public int windowRaise = 0;
    public DoorStyle door = DoorStyle.SINGLE;
    public DoorExtra doorExtra = DoorExtra.NONE;
    // quality
    public boolean detailed = false;
    // furniture
    public FurnWood furnWood = FurnWood.OAK;
    public Fabric fabric = Fabric.RED;
    public int rotation = 0;
    public boolean mirror = false;
    /** Pick a new fabric colour after every placement, for variety. */
    public boolean randomColor = false;
    /** Furniture turns its back to a wall it's placed against. */
    public boolean autoFace = true;
    /** Windows sit at a standard sill height above the floor instead of where you click. */
    public boolean windowSnap = true;
    // fences
    public FenceMat fence = FenceMat.OAK;
    public int fenceHeight = 1;
    public boolean fenceLamps = false;
    public boolean fenceGate = true;
    // stairs
    public RoofMat stairMat = RoofMat.OAK;
    public int stairWidth = 1;
    public boolean stairBase = true;
    // house kits
    public HouseKit kit = HouseKit.COTTAGE;
    public boolean furnished = true;
    // roads
    public RoadMat road = RoadMat.ASPHALT;
    public int roadWidth = 5;
    public boolean roadLines = true, roadSidewalk = true, roadLamps = true;
    // landscape
    public LandAction land = LandAction.FLATTEN;
    // signs
    public SignStyle sign = SignStyle.WALL;
    public boolean signGlow = false;
    public WallMat letters = WallMat.WHITE;
    /** Sign / letters text, lines separated by '|' (sent as the packet's extra string). */
    public String signText = "Welcome|Home";
    // real towns (OpenStreetMap)
    public static final int[] TOWN_RADII = {50, 100, 150, 250, 400};
    public static final double[] TOWN_SCALES = {1.0, 0.5, 2.0};
    public int townRadius = 1;
    public TownStyle townStyle = TownStyle.OUTLINE;
    public boolean townRoads = true;
    public int townScale = 0;
    /** Town name or "lat, lon" (sent as the packet's extra string). */
    public String townQuery = "";
    // drawings
    public static final int[] IMG_WIDTHS = {16, 24, 32, 48, 64, 96, 128};
    /** How dark a pencil line has to be to count, per sensitivity setting. */
    public static final int[] IMG_THRESHOLDS = {70, 110, 150};
    public int imgWidth = 2;
    public int imgSense = 1;
    public boolean imgFloors = true, imgColors = true, imgInvert = false;
    /** LittleTiles builds: repaint their main colour in the fabric colour. */
    public boolean paint = false;
    // scatter brush (furniture): how many pieces, how far, mix pieces from the same theme
    public static final int[] SCATTER_COUNTS = {0, 3, 6, 10, 16};
    public static final int[] SCATTER_RADII = {3, 6, 10};
    public int scatter = 0;
    public int scatterRadius = 1;
    public boolean scatterMix = true;
    /** Picks where scattered pieces land; changed after every placement so the preview and the build agree. */
    public int scatterSeed = 1;
    /** Edit tool -> Furnish room: which preset (an index into Furnisher.Preset). */
    public int furnish = 0;
    /** Vehicles get a new realistic paint colour every time one is placed. */
    public boolean randomCars = true;
    /** The paint colour (RGB) the next vehicle gets, or -1 to leave it as it was made. */
    public int carPaint = -1;
    /** Selected furniture / saved build id (sent separately as a string). */
    public String furniture = "sofa";

    public void applyTheme(Theme t) {
        wall = t.wall; trim = t.trim; floor = t.floor; roof = t.roof; roofStyle = t.roofStyle;
        glass = t.glass; frame = t.frame; wood = t.wood; height = t.height;
    }

    public BuildSettings copy() {
        BuildSettings c = fromArray(toArray());
        c.furniture = furniture;
        c.signText = signText;
        c.townQuery = townQuery;
        return c;
    }

    public int[] toArray() {
        return new int[]{mode.ordinal(), wall.ordinal(), trim.ordinal(), floor.ordinal(), autoFloor ? 1 : 0, height,
                roof.ordinal(), roofStyle.ordinal(), window.ordinal(), glass.ordinal(), frame.ordinal(), wood.ordinal(), door.ordinal(),
                autoHeight ? 1 : 0, detailed ? 1 : 0, furnWood.ordinal(), fabric.ordinal(), rotation,
                twoTone ? 1 : 0, wall2.ordinal(), topBand ? 1 : 0, foundation.ordinal(), weathering,
                floor2.ordinal(), floorPattern.ordinal(), ceiling ? 1 : 0, overhang, chimney ? 1 : 0,
                windowRaise, doorExtra.ordinal(), mirror ? 1 : 0, randomColor ? 1 : 0,
                autoFace ? 1 : 0, windowSnap ? 1 : 0, fence.ordinal(), fenceHeight, fenceLamps ? 1 : 0, fenceGate ? 1 : 0,
                stairMat.ordinal(), stairWidth, stairBase ? 1 : 0, kit.ordinal(), furnished ? 1 : 0,
                road.ordinal(), roadWidth, roadLines ? 1 : 0, roadSidewalk ? 1 : 0, roadLamps ? 1 : 0,
                land.ordinal(), sign.ordinal(), signGlow ? 1 : 0, letters.ordinal(),
                townRadius, townStyle.ordinal(), townRoads ? 1 : 0, townScale,
                imgWidth, imgSense, imgFloors ? 1 : 0, imgColors ? 1 : 0, imgInvert ? 1 : 0,
                paint ? 1 : 0, scatter, scatterRadius, scatterMix ? 1 : 0, scatterSeed, furnish,
                randomCars ? 1 : 0, carPaint};
    }

    /** Untrusted input from the network: every index is wrapped/clamped into range. */
    public static BuildSettings fromArray(int[] a) {
        BuildSettings s = new BuildSettings();
        if (a.length < 61) return s;
        s.mode = Palette.get(Mode.values(), a[0]);
        s.wall = Palette.get(WallMat.values(), a[1]);
        s.trim = Palette.get(Trim.values(), a[2]);
        s.floor = Palette.get(FloorMat.values(), a[3]);
        s.autoFloor = a[4] != 0;
        s.height = clamp(a[5], MIN_HEIGHT, MAX_HEIGHT);
        s.roof = Palette.get(RoofMat.values(), a[6]);
        s.roofStyle = Palette.get(RoofStyle.values(), a[7]);
        s.window = Palette.get(WindowStyle.values(), a[8]);
        s.glass = Palette.get(Glass.values(), a[9]);
        s.frame = Palette.get(Frame.values(), a[10]);
        s.wood = Palette.get(Wood.values(), a[11]);
        s.door = Palette.get(DoorStyle.values(), a[12]);
        s.autoHeight = a[13] != 0;
        s.detailed = a[14] != 0;
        s.furnWood = Palette.get(FurnWood.values(), a[15]);
        s.fabric = Palette.get(Fabric.values(), a[16]);
        s.rotation = Math.floorMod(a[17], 4);
        s.twoTone = a[18] != 0;
        s.wall2 = Palette.get(WallMat.values(), a[19]);
        s.topBand = a[20] != 0;
        s.foundation = Palette.get(Foundation.values(), a[21]);
        s.weathering = clamp(a[22], 0, 3);
        s.floor2 = Palette.get(FloorMat.values(), a[23]);
        s.floorPattern = Palette.get(FloorPattern.values(), a[24]);
        s.ceiling = a[25] != 0;
        s.overhang = clamp(a[26], 0, 2);
        s.chimney = a[27] != 0;
        s.windowRaise = clamp(a[28], -1, 2);
        s.doorExtra = Palette.get(DoorExtra.values(), a[29]);
        s.mirror = a[30] != 0;
        s.randomColor = a[31] != 0;
        s.autoFace = a[32] != 0;
        s.windowSnap = a[33] != 0;
        s.fence = Palette.get(FenceMat.values(), a[34]);
        s.fenceHeight = clamp(a[35], 1, 3);
        s.fenceLamps = a[36] != 0;
        s.fenceGate = a[37] != 0;
        s.stairMat = Palette.get(RoofMat.values(), a[38]);
        s.stairWidth = clamp(a[39], 1, 3);
        s.stairBase = a[40] != 0;
        s.kit = Palette.get(HouseKit.values(), a[41]);
        s.furnished = a[42] != 0;
        s.road = Palette.get(RoadMat.values(), a[43]);
        s.roadWidth = clamp(a[44], 1, 9);
        s.roadLines = a[45] != 0;
        s.roadSidewalk = a[46] != 0;
        s.roadLamps = a[47] != 0;
        s.land = Palette.get(LandAction.values(), a[48]);
        s.sign = Palette.get(SignStyle.values(), a[49]);
        s.signGlow = a[50] != 0;
        s.letters = Palette.get(WallMat.values(), a[51]);
        s.townRadius = clamp(a[52], 0, TOWN_RADII.length - 1);
        s.townStyle = Palette.get(TownStyle.values(), a[53]);
        s.townRoads = a[54] != 0;
        s.townScale = clamp(a[55], 0, TOWN_SCALES.length - 1);
        s.imgWidth = clamp(a[56], 0, IMG_WIDTHS.length - 1);
        s.imgSense = clamp(a[57], 0, IMG_THRESHOLDS.length - 1);
        s.imgFloors = a[58] != 0;
        s.imgColors = a[59] != 0;
        s.imgInvert = a[60] != 0;
        if (a.length < 66) return s;
        s.paint = a[61] != 0;
        s.scatter = clamp(a[62], 0, SCATTER_COUNTS.length - 1);
        s.scatterRadius = clamp(a[63], 0, SCATTER_RADII.length - 1);
        s.scatterMix = a[64] != 0;
        s.scatterSeed = a[65];
        if (a.length < 67) return s;
        s.furnish = clamp(a[66], 0, Furnisher.Preset.values().length - 1);
        if (a.length < 69) return s;
        s.randomCars = a[67] != 0;
        s.carPaint = a[68] < 0 ? -1 : a[68] & 0xFFFFFF;
        return s;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}

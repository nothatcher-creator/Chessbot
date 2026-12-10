package com.simbuild.world;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Everything the "Real Place" world type needs to know, saved inside the world. */
public record RealSettings(Location location, Options options) {

    /** Where: the place you typed and the area to load (its outline box, or a square of {@code areaKm}). */
    public record Location(String place, double lat, double lon, double south, double north, double west, double east, double areaKm) {
        public static final Codec<Location> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("place", "").forGetter(Location::place),
                Codec.DOUBLE.optionalFieldOf("lat", 0.0).forGetter(Location::lat),
                Codec.DOUBLE.optionalFieldOf("lon", 0.0).forGetter(Location::lon),
                Codec.DOUBLE.optionalFieldOf("south", 0.0).forGetter(Location::south),
                Codec.DOUBLE.optionalFieldOf("north", 0.0).forGetter(Location::north),
                Codec.DOUBLE.optionalFieldOf("west", 0.0).forGetter(Location::west),
                Codec.DOUBLE.optionalFieldOf("east", 0.0).forGetter(Location::east),
                Codec.DOUBLE.optionalFieldOf("area_km", 0.0).forGetter(Location::areaKm)
        ).apply(i, Location::new));

        public boolean isSet() {
            return !place.isBlank() && (lat != 0 || lon != 0);
        }

        /** South, north, west, east of the area that's actually loaded (capped to 10 km across). */
        public double[] area() {
            double s = south, n = north, w = west, e = east;
            double cos = Math.cos(Math.toRadians(lat));
            if (areaKm > 0 || n <= s || e <= w) {
                double half = (areaKm > 0 ? areaKm : 2) * 500;
                s = lat - half / 110540.0; n = lat + half / 110540.0;
                w = lon - half / (111320.0 * cos); e = lon + half / (111320.0 * cos);
            }
            double maxHalfLat = 5000 / 110540.0, maxHalfLon = 5000 / (111320.0 * cos);
            s = Math.max(s, lat - maxHalfLat); n = Math.min(n, lat + maxHalfLat);
            w = Math.max(w, lon - maxHalfLon); e = Math.min(e, lon + maxHalfLon);
            return new double[]{s, n, w, e};
        }
    }

    /** What to build. */
    public record Options(int buildings, boolean pitchedRoofs, boolean windows, boolean floors, boolean doors,
                          boolean roads, boolean pavements, boolean water, boolean rail, boolean parks, boolean trees,
                          boolean realTerrain, double hillScale, int outside, int groundY, boolean detailed, boolean streetDetails,
                          boolean realTrees, boolean realShapes, boolean explore, boolean landCover, boolean fences,
                          int myHouses, boolean oneHouse) {
        /** How many real houses (and garages) become your own builds: none, a few, some, or every one that fits. */
        public static final int MINE_OFF = 0, MINE_FEW = 1, MINE_SOME = 2, MINE_ALL = 3;
        public static final int NONE = 0, FLAT_OUTLINE = 1, FLAT_MAP = 2, LOW = 3, FULL = 4;
        public static final int OUT_GRASS = 0, OUT_FOREST = 1, OUT_OCEAN = 2;

        /** The first sixteen settings (one codec group can only hold sixteen). */
        private record Base(int buildings, boolean pitchedRoofs, boolean windows, boolean floors, boolean doors,
                            boolean roads, boolean pavements, boolean water, boolean rail, boolean parks, boolean trees,
                            boolean realTerrain, double hillScale, int outside, int groundY, boolean detailed) {}

        private static final com.mojang.serialization.MapCodec<Base> BASE = RecordCodecBuilder.mapCodec(i -> i.group(
                Codec.INT.optionalFieldOf("buildings", FULL).forGetter(Base::buildings),
                Codec.BOOL.optionalFieldOf("pitched_roofs", true).forGetter(Base::pitchedRoofs),
                Codec.BOOL.optionalFieldOf("windows", true).forGetter(Base::windows),
                Codec.BOOL.optionalFieldOf("floors", true).forGetter(Base::floors),
                Codec.BOOL.optionalFieldOf("doors", true).forGetter(Base::doors),
                Codec.BOOL.optionalFieldOf("roads", true).forGetter(Base::roads),
                Codec.BOOL.optionalFieldOf("pavements", true).forGetter(Base::pavements),
                Codec.BOOL.optionalFieldOf("water", true).forGetter(Base::water),
                Codec.BOOL.optionalFieldOf("rail", true).forGetter(Base::rail),
                Codec.BOOL.optionalFieldOf("parks", true).forGetter(Base::parks),
                Codec.BOOL.optionalFieldOf("trees", true).forGetter(Base::trees),
                Codec.BOOL.optionalFieldOf("real_terrain", false).forGetter(Base::realTerrain),
                Codec.DOUBLE.optionalFieldOf("hill_scale", 1.0).forGetter(Base::hillScale),
                Codec.INT.optionalFieldOf("outside", OUT_GRASS).forGetter(Base::outside),
                Codec.INT.optionalFieldOf("ground_y", 64).forGetter(Base::groundY),
                Codec.BOOL.optionalFieldOf("detailed", false).forGetter(Base::detailed)
        ).apply(i, Base::new));

        private Base base() {
            return new Base(buildings, pitchedRoofs, windows, floors, doors, roads, pavements, water, rail, parks, trees,
                    realTerrain, hillScale, outside, groundY, detailed);
        }

        /** realShapes: building parts (towers, setbacks, domes, spires). explore: more map downloads as you walk out of
            the town. landCover: ESA WorldCover satellite land cover (trees, crops, scrub, bare ground). fences: mapped fences,
            walls, hedges and gates. All off for older worlds so they keep generating the same.
            realTrees: trees only where OpenStreetMap maps one (single trees, tree rows and woods), none made up.
            Bridges, street lamps, real trees, zebra crossings and pitch lines: off for worlds made before them, so those generate the same. */
        public static final Codec<Options> CODEC = RecordCodecBuilder.create(i -> i.group(
                BASE.forGetter(Options::base),
                Codec.BOOL.optionalFieldOf("street_details", false).forGetter(Options::streetDetails),
                Codec.BOOL.optionalFieldOf("real_trees", false).forGetter(Options::realTrees),
                Codec.BOOL.optionalFieldOf("real_shapes", false).forGetter(Options::realShapes),
                Codec.BOOL.optionalFieldOf("explore", false).forGetter(Options::explore),
                Codec.BOOL.optionalFieldOf("land_cover", false).forGetter(Options::landCover),
                Codec.BOOL.optionalFieldOf("fences", false).forGetter(Options::fences),
                Codec.INT.optionalFieldOf("my_houses", MINE_OFF).forGetter(Options::myHouses),
                Codec.BOOL.optionalFieldOf("one_house", false).forGetter(Options::oneHouse)
        ).apply(i, (b, sd, rt, rs, ex, lc, fe, mh, oh) -> new Options(b.buildings(), b.pitchedRoofs(), b.windows(), b.floors(), b.doors(), b.roads(), b.pavements(),
                b.water(), b.rail(), b.parks(), b.trees(), b.realTerrain(), b.hillScale(), b.outside(), b.groundY(), b.detailed(), sd, rt,
                rs, ex, lc, fe, mh, oh)));

        /** Explored worlds are made of square tiles this many blocks across, downloaded as players get near. */
        public static final int TILE = 512;

        public static Options defaults() {
            return new Options(FULL, true, true, true, true, true, true, true, true, true, true, false, 1.0, OUT_GRASS, 64, true, true, false, true, true, true, true, MINE_OFF, false);
        }

        /** One house: just the one building at the address, built in LittleTiles, with its street and garden round it. */
        public static final double ONE_HOUSE_KM = 0.2;
    }

    public static final Codec<RealSettings> CODEC = RecordCodecBuilder.create(i -> i.group(
            Location.CODEC.optionalFieldOf("location", new Location("", 0, 0, 0, 0, 0, 0, 0)).forGetter(RealSettings::location),
            Options.CODEC.optionalFieldOf("options", Options.defaults()).forGetter(RealSettings::options)
    ).apply(i, RealSettings::new));

    /** Identifies what was downloaded, so a world's cache is reused only for the same place and area. */
    public String areaKey() {
        double[] a = location.area();
        return String.format(java.util.Locale.ROOT, "%.5f,%.5f,%.5f,%.5f", a[0], a[1], a[2], a[3]);
    }
}

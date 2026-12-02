package com.simbuild.lt;

import com.simbuild.api.SimBuildApi;
import com.simbuild.furniture.FurnitureCatalog;
import net.minecraftforge.fml.common.Mod;

@Mod(SimBuildLT.MODID)
public class SimBuildLT {
    public static final String MODID = "simbuild_lt";

    public SimBuildLT() {
        SimBuildApi.setDetailProvider(new RealisticBuilder());
        FurnitureCatalog.load(SimBuildLT.class.getResourceAsStream("/assets/simbuild_lt/furniture/detailed.txt"),
                (id, name, icon, cat, mount, lines) -> {
                    TileFurniture f = new TileFurniture(id, name, icon, cat, mount);
                    for (String[] t : lines) {
                        if (t.length < 7) continue;
                        f.add(new TileFurniture.Part(Integer.parseInt(t[0]), Integer.parseInt(t[1]), Integer.parseInt(t[2]),
                                Integer.parseInt(t[3]), Integer.parseInt(t[4]), Integer.parseInt(t[5]), t[6]));
                    }
                    return f.parts.isEmpty() ? null : f;
                });
    }
}

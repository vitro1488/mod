package com.smartvillages;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod(SmartVillages.MODID)
public class SmartVillages {
    public static final String MODID = "smartvillages";

    public SmartVillages(FMLJavaModLoadingContext context) {
        MinecraftForge.EVENT_BUS.register(new VillageEvents());
    }
}

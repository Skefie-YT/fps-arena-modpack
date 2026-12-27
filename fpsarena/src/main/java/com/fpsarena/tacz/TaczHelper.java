package com.fpsarena.tacz;

import com.fpsarena.FpsArena;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.registries.BuiltInRegistries;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Reflection-based integration with TaCZ 1.21.1 (and Daffa's Arsenal / LR Tactical).
 * Builds guns, attachments, and ammo without requiring TaCZ at compile time.
 */
public final class TaczHelper {
    private static boolean checked;
    private static Method gunBuilderCreate;
    private static Method gunBuilderSetId;
    private static Method gunBuilderSetAmmo;
    private static Method gunBuilderSetFireMode;
    private static Method gunBuilderBuild;
    private static Method ammoBuilderCreate;
    private static Method ammoBuilderSetId;
    private static Method ammoBuilderSetCount;
    private static Method ammoBuilderBuild;
    private static Method attachBuilderCreate;
    private static Method attachBuilderSetId;
    private static Method attachBuilderBuild;
    private static Method ammoBoxSetCreative;

    private TaczHelper() {}

    private static void init() {
        if (checked) return;
        checked = true;
        try {
            Class<?> gunB = Class.forName("com.tacz.guns.api.item.builder.GunItemBuilder");
            gunBuilderCreate = gunB.getMethod("create");
            gunBuilderSetId = gunB.getMethod("setId", ResourceLocation.class);
            gunBuilderSetAmmo = gunB.getMethod("setAmmoCount", int.class);
            gunBuilderBuild = gunB.getMethod("build");
            try {
                Class<?> fireMode = Class.forName("com.tacz.guns.api.item.gun.FireMode");
                gunBuilderSetFireMode = gunB.getMethod("setFireMode", fireMode);
            } catch (Throwable ignored) {}

            Class<?> ammoB = Class.forName("com.tacz.guns.api.item.builder.AmmoItemBuilder");
            ammoBuilderCreate = ammoB.getMethod("create");
            ammoBuilderSetId = ammoB.getMethod("setId", ResourceLocation.class);
            ammoBuilderSetCount = ammoB.getMethod("setCount", int.class);
            ammoBuilderBuild = ammoB.getMethod("build");

            Class<?> attB = Class.forName("com.tacz.guns.api.item.builder.AttachmentItemBuilder");
            attachBuilderCreate = attB.getMethod("create");
            attachBuilderSetId = attB.getMethod("setId", ResourceLocation.class);
            attachBuilderBuild = attB.getMethod("build");

            Class<?> ammoBox = Class.forName("com.tacz.guns.api.item.IAmmoBox");
            ammoBoxSetCreative = ammoBox.getMethod("setCreative", ItemStack.class, boolean.class);
        } catch (Throwable t) {
            FpsArena.LOGGER.warn("[FPS Arena] TaCZ API not found on classpath; using CustomData fallback.");
        }
    }

    public static ItemStack createGun(String gunId, int ammoCount) {
        init();
        ResourceLocation id = ResourceLocation.tryParse(gunId);
        if (id == null) return ItemStack.EMPTY;
        if (gunBuilderCreate != null) {
            try {
                Object b = gunBuilderCreate.invoke(null);
                gunBuilderSetId.invoke(b, id);
                gunBuilderSetAmmo.invoke(b, ammoCount);
                return (ItemStack) gunBuilderBuild.invoke(b);
            } catch (Throwable t) {
                FpsArena.LOGGER.debug("GunItemBuilder failed for {}: {}", gunId, t.toString());
            }
        }
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("tacz", "modern_kinetic_gun"));
        ItemStack stack = new ItemStack(item);
        CompoundTag tag = new CompoundTag();
        tag.putString("GunId", id.toString());
        tag.putInt("GunCurrentAmmoCount", ammoCount);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    public static ItemStack createAmmo(String ammoId, int count) {
        init();
        ResourceLocation id = ResourceLocation.tryParse(ammoId);
        if (id == null) return ItemStack.EMPTY;
        if (ammoBuilderCreate != null) {
            try {
                Object b = ammoBuilderCreate.invoke(null);
                ammoBuilderSetId.invoke(b, id);
                ammoBuilderSetCount.invoke(b, count);
                return (ItemStack) ammoBuilderBuild.invoke(b);
            } catch (Throwable ignored) {}
        }
        return ItemStack.EMPTY;
    }

    public static ItemStack createAttachment(String attachId) {
        init();
        ResourceLocation id = ResourceLocation.tryParse(attachId);
        if (id == null) return ItemStack.EMPTY;
        if (attachBuilderCreate != null) {
            try {
                Object b = attachBuilderCreate.invoke(null);
                attachBuilderSetId.invoke(b, id);
                return (ItemStack) attachBuilderBuild.invoke(b);
            } catch (Throwable ignored) {}
        }
        return ItemStack.EMPTY;
    }

    public static ItemStack createAllTypeCreativeAmmoBox() {
        init();
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("tacz", "ammo_box"));
        ItemStack stack = new ItemStack(item);
        if (ammoBoxSetCreative != null && item != null) {
            try {
                return (ItemStack) ammoBoxSetCreative.invoke(item, stack, true);
            } catch (Throwable t) {
                FpsArena.LOGGER.debug("IAmmoBox.setCreative failed: {}", t.toString());
            }
        }
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("AllTypeCreative", true);
        tag.putBoolean("Creative", true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    public static final List<String> GUN_GAME_LADDER = List.of(
            "tacz:glock_17",
            "tacz:cz75",
            "tacz:hk_mk23",
            "tacz:deagle",
            "tacz:b93r",
            "tacz:uzi",
            "tacz:hk_mp5a5",
            "tacz:hk_mp7a1",
            "tacz:p90",
            "tacz:m1014",
            "tacz:aa12",
            "tacz:ak47",
            "tacz:m4a1",
            "tacz:hk416d",
            "tacz:scar_h",
            "tacz:aug",
            "tacz:fn_fal",
            "tacz:m249",
            "tacz:ai_awp",
            "tacz:m107"
    );
}

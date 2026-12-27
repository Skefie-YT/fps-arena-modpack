package com.fpsarena.loadout;

import com.fpsarena.profile.ProfileManager;
import com.fpsarena.tacz.TaczHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.List;

public final class ShopCatalog {
    public enum Category { PRIMARY, SECONDARY, OPTIC, MUZZLE, PERK }

    public record ShopItem(String id, String name, Category category, int price, int minLevel, String description) {}

    public static final List<ShopItem> ITEMS = List.of(
            // Primaries (TaCZ + Daffa's Arsenal)
            new ShopItem("tacz:m4a1", "M4A1 Carbine", Category.PRIMARY, 0, 1, "Balanced 5.56mm assault rifle."),
            new ShopItem("tacz:ak47", "AK-47", Category.PRIMARY, 0, 1, "High-impact 7.62mm rifle."),
            new ShopItem("tacz:hk_mp5a5", "MP5A5", Category.PRIMARY, 0, 1, "Fast-handling 9mm SMG."),
            new ShopItem("tacz:hk416d", "HK416D", Category.PRIMARY, 200, 3, "Precision tactical rifle."),
            new ShopItem("tacz:scar_h", "SCAR-H", Category.PRIMARY, 300, 5, "Heavy-hitting battle rifle."),
            new ShopItem("tacz:aug", "Steyr AUG", Category.PRIMARY, 250, 4, "Accurate bullpup rifle."),
            new ShopItem("tacz:p90", "FN P90", Category.PRIMARY, 280, 4, "50-round high-ROF SMG."),
            new ShopItem("tacz:m1014", "M1014 Shotgun", Category.PRIMARY, 220, 3, "Semi-auto tactical shotgun."),
            new ShopItem("tacz:aa12", "AA-12", Category.PRIMARY, 450, 8, "Full-auto close-quarters shotgun."),
            new ShopItem("tacz:m249", "M249 SAW", Category.PRIMARY, 500, 10, "Belt-fed light machine gun."),
            new ShopItem("tacz:ai_awp", "AWP Sniper", Category.PRIMARY, 550, 12, "Bolt-action one-shot sniper."),
            new ShopItem("tacz:m107", "M107 .50 Cal", Category.PRIMARY, 800, 18, "Anti-materiel sniper rifle."),
            new ShopItem("daffas_arsenal:hk417", "HK417 (Daffa)", Category.PRIMARY, 350, 6, "7.62mm marksman rifle."),
            new ShopItem("daffas_arsenal:aks74u", "AKS-74U (Daffa)", Category.PRIMARY, 240, 3, "Compact Russian carbine."),
            new ShopItem("daffas_arsenal:g36c", "G36C (Daffa)", Category.PRIMARY, 300, 5, "Modular tactical carbine."),

            // Secondaries
            new ShopItem("tacz:glock_17", "Glock 17", Category.SECONDARY, 0, 1, "Reliable 9mm sidearm."),
            new ShopItem("tacz:cz75", "CZ-75", Category.SECONDARY, 0, 1, "Crisp 9mm pistol."),
            new ShopItem("tacz:deagle", "Desert Eagle", Category.SECONDARY, 250, 4, "High-caliber .50 AE handgun."),
            new ShopItem("tacz:b93r", "Beretta 93R", Category.SECONDARY, 300, 6, "3-round burst machine pistol."),

            // Optics & Muzzles
            new ShopItem("tacz:sight_sro_dot", "SRO Red Dot", Category.OPTIC, 0, 1, "Clean reflex optic."),
            new ShopItem("tacz:sight_552", "EOTech 552", Category.OPTIC, 100, 2, "Holographic sight."),
            new ShopItem("tacz:scope_acog_ta31", "ACOG 4x", Category.OPTIC, 180, 5, "Medium-range 4x optic."),
            new ShopItem("tacz:muzzle_brake_pioneer", "Pioneer Brake", Category.MUZZLE, 0, 1, "Reduces vertical recoil."),
            new ShopItem("tacz:muzzle_silencer_knight_qd", "QD Suppressor", Category.MUZZLE, 150, 4, "Quiet shots, reduced flash."),

            // Perks
            new ShopItem("SCAVENGER", "Scavenger", Category.PERK, 0, 1, "Resupply ammo on every kill."),
            new ShopItem("FAST_HANDS", "Fast Hands", Category.PERK, 0, 1, "Speed I movement boost."),
            new ShopItem("JUGGERNAUT", "Juggernaut", Category.PERK, 300, 5, "+4 Absorption HP on spawn."),
            new ShopItem("GHOST", "Ghost", Category.PERK, 400, 8, "Hidden from enemy UAVs.")
    );

    public static ShopItem find(String id) {
        return ITEMS.stream().filter(i -> i.id().equalsIgnoreCase(id)).findFirst().orElse(null);
    }

    public static void giveLoadout(ServerPlayer p, ProfileManager.LoadoutSlot slot, boolean redTeam, boolean teamBased) {
        p.getInventory().clearContent();
        p.removeAllEffects();

        ItemStack primary = TaczHelper.createGun(slot.primary, 30);
        ItemStack secondary = TaczHelper.createGun(slot.secondary, 15);
        p.getInventory().setItem(0, primary);
        p.getInventory().setItem(1, secondary);
        p.getInventory().setItem(2, new ItemStack(Items.IRON_SWORD));
        p.getInventory().setItem(3, new ItemStack(Items.ENDER_PEARL, 8));
        p.getInventory().setItem(7, TaczHelper.createAllTypeCreativeAmmoBox());
        p.getInventory().setItem(8, new ItemStack(Items.GOLDEN_APPLE, 2));

        // Team / tactical armor
        ItemStack chest = new ItemStack(Items.IRON_CHESTPLATE);
        ItemStack legs = new ItemStack(Items.IRON_LEGGINGS);
        ItemStack boots = new ItemStack(Items.IRON_BOOTS);
        ItemStack helm = new ItemStack(teamBased ? (redTeam ? Items.GOLDEN_HELMET : Items.RED_WOOL) : Items.IRON_HELMET);
        p.setItemSlot(EquipmentSlot.HEAD, helm);
        p.setItemSlot(EquipmentSlot.CHEST, chest);
        p.setItemSlot(EquipmentSlot.LEGS, legs);
        p.setItemSlot(EquipmentSlot.FEET, boots);

        if ("FAST_HANDS".equalsIgnoreCase(slot.perk)) {
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 20 * 600, 0, false, false));
        } else if ("JUGGERNAUT".equalsIgnoreCase(slot.perk)) {
            p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 20 * 600, 0, false, false));
        }
    }

    public static boolean buy(ServerPlayer p, ProfileManager.PlayerProfile prof, String id) {
        ShopItem item = find(id);
        if (item == null) {
            p.sendSystemMessage(Component.literal("Unknown item: " + id).withStyle(ChatFormatting.RED));
            return false;
        }
        if (prof.unlocked.contains(item.id())) {
            p.sendSystemMessage(Component.literal("You already own " + item.name() + ".").withStyle(ChatFormatting.YELLOW));
            return false;
        }
        if (prof.level < item.minLevel()) {
            p.sendSystemMessage(Component.literal("Requires Level " + item.minLevel() + " to unlock " + item.name() + ".").withStyle(ChatFormatting.RED));
            return false;
        }
        if (prof.coins < item.price()) {
            p.sendSystemMessage(Component.literal("Not enough Coins! Need $" + item.price() + " (you have $" + prof.coins + ").").withStyle(ChatFormatting.RED));
            return false;
        }
        prof.coins -= item.price();
        prof.unlocked.add(item.id());
        ProfileManager.save();
        p.sendSystemMessage(Component.literal("Purchased " + item.name() + " for $" + item.price() + "!").withStyle(ChatFormatting.GREEN));
        return true;
    }
}

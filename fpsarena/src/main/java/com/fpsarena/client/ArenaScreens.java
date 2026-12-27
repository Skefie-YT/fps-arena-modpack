package com.fpsarena.client;

import com.fpsarena.loadout.ShopCatalog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ArenaScreens {
    private static void cmd(String command) {
        var conn = Minecraft.getInstance().getConnection();
        if (conn != null) conn.sendCommand(command);
    }

    public static class LoadoutScreen extends Screen {
        public LoadoutScreen() {
            super(Component.literal("FPS Arena - Loadouts"));
        }

        @Override
        protected void init() {
            int cx = this.width / 2;
            int y = 42;
            for (int i = 1; i <= 5; i++) {
                int slot = i;
                addRenderableWidget(Button.builder(Component.literal("Equip Slot #" + slot), b -> {
                    cmd("loadout " + slot);
                    onClose();
                }).bounds(cx - 190 + (i - 1) * 78, y, 74, 20).build());
            }

            int py = 80;
            int col = 0;
            for (ShopCatalog.ShopItem item : ShopCatalog.ITEMS) {
                if (item.category() == ShopCatalog.Category.OPTIC || item.category() == ShopCatalog.Category.MUZZLE) continue;
                int x = cx - 190 + (col % 2) * 195;
                int rowY = py + (col / 2) * 24;
                if (rowY > this.height - 50) break;
                String field = switch (item.category()) {
                    case PRIMARY -> "primary";
                    case SECONDARY -> "secondary";
                    case PERK -> "perk";
                    default -> "primary";
                };
                addRenderableWidget(Button.builder(Component.literal(item.name()), b -> cmd("loadout set " + field + " " + item.id()))
                        .bounds(x, rowY, 185, 20).build());
                col++;
            }

            addRenderableWidget(Button.builder(Component.literal("Open Shop (K)"), b -> Minecraft.getInstance().setScreen(new ShopScreen()))
                    .bounds(cx - 105, this.height - 30, 100, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                    .bounds(cx + 5, this.height - 30, 100, 20).build());
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            this.renderBackground(g, mouseX, mouseY, partialTick);
            g.drawCenteredString(this.font, "FPS ARENA - CUSTOM LOADOUTS", this.width / 2, 16, 0xFFFFD700);
            g.drawCenteredString(this.font, "Select a slot (1-5) or click a weapon/perk to equip:", this.width / 2, 66, 0xFFAAAAAA);
            super.render(g, mouseX, mouseY, partialTick);
        }
    }

    public static class ShopScreen extends Screen {
        public ShopScreen() {
            super(Component.literal("FPS Arena - Weapon & Perk Shop"));
        }

        @Override
        protected void init() {
            int cx = this.width / 2;
            int y = 46;
            int col = 0;
            for (ShopCatalog.ShopItem item : ShopCatalog.ITEMS) {
                if (item.price() <= 0) continue;
                int x = cx - 200 + (col % 2) * 205;
                int rowY = y + (col / 2) * 24;
                if (rowY > this.height - 45) break;
                String label = item.name() + " ($" + item.price() + " | Lvl " + item.minLevel() + ")";
                addRenderableWidget(Button.builder(Component.literal(label), b -> cmd("shop buy " + item.id()))
                        .bounds(x, rowY, 195, 20).build());
                col++;
            }
            addRenderableWidget(Button.builder(Component.literal("Check Balance (/stats)"), b -> cmd("stats"))
                    .bounds(cx - 140, this.height - 30, 135, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                    .bounds(cx + 5, this.height - 30, 100, 20).build());
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            this.renderBackground(g, mouseX, mouseY, partialTick);
            g.drawCenteredString(this.font, "WEAPON & PERK SHOP", this.width / 2, 16, 0xFFFFD700);
            g.drawCenteredString(this.font, "Earn Coins & XP from kills, captures, and match wins!", this.width / 2, 30, 0xFFAAAAAA);
            super.render(g, mouseX, mouseY, partialTick);
        }
    }

    public static class VoteScreen extends Screen {
        public VoteScreen() {
            super(Component.literal("FPS Arena - Map & Mode Vote"));
        }

        @Override
        protected void init() {
            int cx = this.width / 2;
            for (int i = 1; i <= 4; i++) {
                int choice = i;
                addRenderableWidget(Button.builder(Component.literal("Vote Option #" + choice), b -> {
                    cmd("vote " + choice);
                    onClose();
                }).bounds(cx - 100, 60 + (i - 1) * 28, 200, 22).build());
            }
            addRenderableWidget(Button.builder(Component.literal("Show Options in Chat"), b -> cmd("vote"))
                    .bounds(cx - 100, 185, 200, 20).build());
            addRenderableWidget(Button.builder(Component.literal("Close"), b -> onClose())
                    .bounds(cx - 50, 215, 100, 20).build());
        }

        @Override
        public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            this.renderBackground(g, mouseX, mouseY, partialTick);
            g.drawCenteredString(this.font, "MAP & MODE VOTE", this.width / 2, 24, 0xFFFFD700);
            g.drawCenteredString(this.font, "Click an option below or use /vote 1-4 in chat", this.width / 2, 40, 0xFFAAAAAA);
            super.render(g, mouseX, mouseY, partialTick);
        }
    }
}

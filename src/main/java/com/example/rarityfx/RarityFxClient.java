package com.example.rarityfx;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

public class RarityFxClient implements ClientModInitializer {

    // ---------- data ----------
    static final class P { float ox, oy, vx, vy, g, size, life; int rgb; }

    static final class Fx {
        long start; int tier; ItemStack stack; String name; float dur;
        List<P> ps = new ArrayList<>();
        float[] beamX = new float[0];
    }

    static final String[] TIER_NAMES = {"COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY"};
    static final int[] TIER_COLORS = {0xAAAAAA, 0xFFFF55, 0x55FFFF, 0xFF55FF, 0xFFAA00};
    static final float[] TIER_DUR = {0.9f, 1.3f, 1.8f, 2.4f, 3.4f};

    static final Random RNG = new Random();
    static volatile Fx current;
    static boolean enabled = true;
    static boolean sound = true;
    static long lastTier0 = 0;

    // pickup tracking
    static Player lastPlayer;
    static Map<Item, Integer> lastInv = new HashMap<>();
    static Set<Item> lastNearbyDrops = new HashSet<>();

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(RarityFxClient::tick);

        HudElementRegistry.attachElementAfter(
                VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath("rarityfx", "overlay"),
                (graphics, deltaTracker) -> render(graphics));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
                dispatcher.register(ClientCommandManager.literal("rarityfx")
                        .then(ClientCommandManager.literal("toggle").executes(c -> {
                            enabled = !enabled;
                            c.getSource().sendFeedback(Component.literal("Rarity FX " + (enabled ? "on" : "off")));
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("sound").executes(c -> {
                            sound = !sound;
                            c.getSource().sendFeedback(Component.literal("Rarity FX sound " + (sound ? "on" : "off")));
                            return 1;
                        }))
                        // preview only: /rarityfx test 0..4
                        .then(ClientCommandManager.literal("test")
                                .then(ClientCommandManager.argument("tier", IntegerArgumentType.integer(0, 4))
                                        .executes(c -> {
                                            int t = IntegerArgumentType.getInteger(c, "tier");
                                            Item[] demo = {Items.DIRT, Items.IRON_INGOT, Items.GOLD_INGOT,
                                                    Items.DIAMOND, Items.NETHERITE_INGOT};
                                            trigger(new ItemStack(demo[t]), t);
                                            return 1;
                                        })))));
    }

    // ---------- pickup detection (no mixin) ----------
    // An item counts as picked up when its inventory count goes up while no screen is open
    // AND a dropped item of that type was within ~4 blocks of you on the previous tick.
    static void tick(Minecraft mc) {
        Player p = mc.player;
        if (p == null || mc.level == null) { lastPlayer = null; return; }

        Map<Item, Integer> inv = new HashMap<>();
        Map<Item, ItemStack> sample = new HashMap<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty()) continue;
            inv.merge(s.getItem(), s.getCount(), Integer::sum);
            sample.putIfAbsent(s.getItem(), s);
        }

        if (p == lastPlayer && mc.screen == null && enabled) {
            ItemStack best = null;
            int bestTier = -1;
            for (Map.Entry<Item, Integer> e : inv.entrySet()) {
                int before = lastInv.getOrDefault(e.getKey(), 0);
                if (e.getValue() > before && lastNearbyDrops.contains(e.getKey())) {
                    ItemStack s = sample.get(e.getKey());
                    int t = tierOf(s);
                    if (t > bestTier) { bestTier = t; best = s; }
                }
            }
            if (best != null) trigger(best.copyWithCount(1), bestTier);
        }

        Set<Item> nearby = new HashSet<>();
        for (ItemEntity ie : mc.level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4.0))) {
            nearby.add(ie.getItem().getItem());
        }

        lastPlayer = p;
        lastInv = inv;
        lastNearbyDrops = nearby;
    }

    // ---------- rarity ----------
    static int tierOf(ItemStack s) {
        String p = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        int t = Math.min(3, s.getRarity().ordinal());

        if (p.contains("netherite") || p.equals("totem_of_undying") || p.equals("elytra")
                || p.equals("nether_star") || p.equals("enchanted_golden_apple") || p.equals("dragon_egg")
                || p.equals("beacon") || p.equals("heart_of_the_sea") || p.equals("trident")
                || p.equals("mace") || p.equals("ancient_debris") || p.equals("dragon_head")
                || p.equals("shulker_shell") || p.equals("end_crystal") || p.equals("wither_skeleton_skull")) {
            return 4;
        }
        if (p.contains("diamond") || p.equals("emerald_block") || p.equals("enchanted_book")
                || p.equals("golden_apple") || p.contains("shulker_box")) t = Math.max(t, 3);
        if (p.contains("gold") || p.contains("emerald") || p.equals("ender_pearl") || p.equals("blaze_rod")
                || p.equals("obsidian") || p.equals("experience_bottle") || p.equals("ender_chest")
                || p.equals("spawner") || p.equals("crying_obsidian")) t = Math.max(t, 2);
        if (p.contains("iron") || p.contains("redstone") || p.contains("lapis") || p.contains("quartz")
                || p.contains("copper") || p.contains("coal") || p.contains("amethyst")
                || p.equals("slime_ball") || p.equals("ender_eye") || p.equals("gunpowder")) t = Math.max(t, 1);
        if (s.isEnchanted()) t = Math.max(t, 2);
        return t;
    }

    // ---------- trigger ----------
    static void trigger(ItemStack stack, int tier) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();

        Fx cur = current;
        if (cur != null && now - cur.start < cur.dur * 1000f && cur.tier > tier) return; // don't override a bigger one
        if (tier == 0) {
            if (now - lastTier0 < 600) return;
            lastTier0 = now;
        }

        Fx fx = new Fx();
        fx.start = now;
        fx.tier = tier;
        fx.stack = stack;
        fx.name = stack.getHoverName().getString();
        fx.dur = TIER_DUR[tier];

        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        float ox = w / 2f, oy = tier == 0 ? h - 70 : h / 3f;

        switch (tier) {
            case 1 -> burst(fx, 14, ox, oy, 50, 110, 120, 2, 0.8f, new int[]{0xFFFFFF, 0xFFFF55});
            case 2 -> burst(fx, 40, ox, oy, 80, 200, 140, 2, 1.2f, new int[]{0x55FFFF, 0xFFFFFF, 0x5555FF});
            case 3 -> burst(fx, 90, ox, oy, 100, 300, 160, 3, 1.6f, new int[]{0xFF55FF, 0x55FFFF, 0xFFFFFF, 0xFFD700});
            case 4 -> {
                burst(fx, 220, ox, oy, 100, 450, 180, 4, 2.6f, null);
                for (int i = 0; i < 140; i++) { // confetti falling from the top
                    P q = new P();
                    q.ox = RNG.nextFloat() * w; q.oy = -10 - RNG.nextFloat() * 40;
                    q.vx = (RNG.nextFloat() - 0.5f) * 40; q.vy = 80 + RNG.nextFloat() * 140;
                    q.g = 0; q.size = 2 + RNG.nextInt(3); q.life = 2.5f + RNG.nextFloat() * 0.9f;
                    q.rgb = Color.HSBtoRGB(RNG.nextFloat(), 0.8f, 1f) & 0xFFFFFF;
                    fx.ps.add(q);
                }
                fx.beamX = new float[12];
                for (int i = 0; i < 12; i++) fx.beamX[i] = w * (i + 0.5f) / 12f;
            }
            default -> { }
        }
        current = fx;

        if (sound && tier > 0) {
            SoundEvent se = switch (tier) {
                case 1, 2 -> SoundEvents.EXPERIENCE_ORB_PICKUP;
                case 3 -> SoundEvents.PLAYER_LEVELUP;
                default -> SoundEvents.UI_TOAST_CHALLENGE_COMPLETE;
            };
            float pitch = tier == 1 ? 1.2f : tier == 2 ? 1.5f : 1.0f;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(se, pitch, tier >= 3 ? 1.0f : 0.5f));
        }
    }

    static void burst(Fx fx, int n, float ox, float oy, float minS, float maxS, float grav,
                      float size, float life, int[] colors) {
        for (int i = 0; i < n; i++) {
            P q = new P();
            double a = RNG.nextDouble() * Math.PI * 2;
            float sp = minS + RNG.nextFloat() * (maxS - minS);
            q.ox = ox; q.oy = oy;
            q.vx = (float) Math.cos(a) * sp; q.vy = (float) Math.sin(a) * sp - 40;
            q.g = grav; q.size = size - (RNG.nextBoolean() ? 1 : 0); q.life = life * (0.6f + RNG.nextFloat() * 0.4f);
            q.rgb = colors == null ? (Color.HSBtoRGB(RNG.nextFloat(), 0.75f, 1f) & 0xFFFFFF)
                    : colors[RNG.nextInt(colors.length)];
            fx.ps.add(q);
        }
    }

    // ---------- render ----------
    static int argb(float a, int rgb) {
        int al = Math.max(0, Math.min(255, (int) (a * 255)));
        return (al << 24) | (rgb & 0xFFFFFF);
    }

    static void render(GuiGraphics g) {
        Fx fx = current;
        if (fx == null || !enabled) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;

        float t = (System.currentTimeMillis() - fx.start) / 1000f;
        if (t > fx.dur) { current = null; return; }

        int w = g.guiWidth(), h = g.guiHeight();
        float k = t / fx.dur;
        float fade = k < 0.7f ? 1f : Math.max(0f, (1f - k) / 0.3f);
        int tier = fx.tier;
        int tc = TIER_COLORS[tier];
        float time = t;

        // tier 4: full-screen flash
        if (tier == 4 && t < 0.3f) g.fill(0, 0, w, h, argb((1f - t / 0.3f) * 0.65f, 0xFFFFFF));

        // tier 4: light beams from the top
        if (tier == 4) {
            for (int i = 0; i < fx.beamX.length; i++) {
                float a = fade * (0.25f + 0.25f * (float) Math.sin(time * 6 + i));
                int col = Color.HSBtoRGB((time * 0.5f + i / 12f) % 1f, 0.6f, 1f) & 0xFFFFFF;
                int bx = (int) fx.beamX[i];
                g.fillGradient(bx - 3, 0, bx + 3, h, argb(a, col), argb(0f, col));
            }
        }

        // tier 2+: pulsing edge glow
        if (tier >= 2) {
            float pulse = (0.6f + 0.4f * (float) Math.sin(time * (tier >= 4 ? 10 : 6))) * fade;
            int col = tier == 4 ? (Color.HSBtoRGB((time * 0.7f) % 1f, 0.7f, 1f) & 0xFFFFFF) : tc;
            for (int i = 0; i < 8; i++) {
                float a = pulse * (1f - i / 8f) * (tier >= 3 ? 0.4f : 0.28f);
                int c = argb(a, col), th = 4;
                int in = i * th;
                g.fill(in, in, w - in, in + th, c);
                g.fill(in, h - in - th, w - in, h - in, c);
                g.fill(in, in + th, in + th, h - in - th, c);
                g.fill(w - in - th, in + th, w - in, h - in - th, c);
            }
        }

        float cx = w / 2f, cy = tier == 0 ? h - 70 : h / 3f;

        // shockwave rings (tier 3: 1, tier 4: 3)
        if (tier >= 3) {
            int rings = tier == 4 ? 3 : 1;
            for (int r = 0; r < rings; r++) {
                float rt = t - r * 0.25f;
                if (rt <= 0 || rt > 1.4f) continue;
                float rad = rt * 260f;
                float a = (1f - rt / 1.4f) * 0.9f;
                int col = tier == 4 ? (Color.HSBtoRGB((time * 0.6f + r * 0.2f) % 1f, 0.6f, 1f) & 0xFFFFFF) : tc;
                int dots = Math.max(40, (int) (rad / 2));
                for (int d = 0; d < dots; d++) {
                    double ang = d * Math.PI * 2 / dots;
                    int x = (int) (cx + Math.cos(ang) * rad), y = (int) (cy + Math.sin(ang) * rad);
                    g.fill(x, y, x + 2, y + 2, argb(a, col));
                }
            }
        }

        // particles
        for (P q : fx.ps) {
            if (t > q.life) continue;
            float x = q.ox + q.vx * t;
            float y = q.oy + q.vy * t + 0.5f * q.g * t * t;
            float a = 1f - t / q.life;
            g.fill((int) x, (int) y, (int) (x + q.size), (int) (y + q.size), argb(a, q.rgb));
        }

        // item icon + text with a pop-in scale
        float base = tier == 0 ? 1.0f : 1.0f + tier * 0.25f;
        float pop = 1f + 0.6f * Math.max(0f, 1f - t * 6f);
        float s = base * pop;
        float shakeX = 0, shakeY = 0;
        if (tier == 4 && t < 0.5f) {
            float m = (1f - t / 0.5f) * 3f;
            shakeX = (RNG.nextFloat() - 0.5f) * 2 * m;
            shakeY = (RNG.nextFloat() - 0.5f) * 2 * m;
        }
        int nameColor = tier == 4 ? (Color.HSBtoRGB((time * 0.8f) % 1f, 0.55f, 1f) & 0xFFFFFF) : (tier == 0 ? 0xDDDDDD : tc);

        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(cx + shakeX, cy + shakeY);
        pose.scale(s, s);
        g.renderItem(fx.stack, -8, -28);
        g.drawCenteredString(mc.font, Component.literal(fx.name), 0, -6, argb(fade, nameColor));
        if (tier > 0) {
            g.drawCenteredString(mc.font, Component.literal("* " + TIER_NAMES[tier] + " *"), 0, 6, argb(fade, tc));
        }
        pose.popMatrix();
    }
}

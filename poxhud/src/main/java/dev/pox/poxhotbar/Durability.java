package dev.pox.poxhotbar;

import dev.pox.poxhotbar.ui.Gfx;
import dev.pox.poxhotbar.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * Durability panel (held tools, optionally the armour) and the vitals warnings (low health / low food, once until it
 * recovers). With PoxInventory installed the panel also shows where its tool protection starts (read by reflection,
 * PoxInventory is optional). HUD part {@code poxhotbar:durability} (movable with PoxKeyAtlas "Move HUD").
 */
public final class Durability {
	private Durability() {}

	public static final int W = 132, ROW = 26;
	private static boolean healthWarned, foodWarned;
	private static int ticks;

	// ------------------------------------------------------------------ PoxInventory tool protection (optional)

	private static boolean guardLooked;
	private static Method isProtected;
	private static Field guardOn, guardPercent;

	private static void lookUpGuard() {
		if (guardLooked) return;
		guardLooked = true;
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("poxinventory")) return;
		try {
			isProtected = Class.forName("dev.pox.inventory.ToolGuard").getMethod("isProtected", ItemStack.class);
			Class<?> cfg = Class.forName("dev.pox.inventory.Config");
			guardOn = cfg.getField("toolGuard");
			guardPercent = cfg.getField("toolGuardPercent");
		} catch (ReflectiveOperationException | LinkageError e) {
			isProtected = null;
		}
	}

	/** protection threshold in %, or -1 when there is none */
	private static int guardPercent() {
		lookUpGuard();
		try {
			return isProtected != null && guardOn.getBoolean(null) ? guardPercent.getInt(null) : -1;
		} catch (ReflectiveOperationException e) {
			return -1;
		}
	}

	private static boolean protectedNow(ItemStack st) {
		lookUpGuard();
		try {
			return isProtected != null && (boolean) isProtected.invoke(null, st);
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}

	// ------------------------------------------------------------------ panel

	private static List<ItemStack> items(MinecraftClient mc) {
		List<ItemStack> l = new ArrayList<>();
		l.add(mc.player.getMainHandStack());
		l.add(mc.player.getOffHandStack());
		if (Config.durabilityArmor) {
			List<ItemStack> armor = new ArrayList<>();
			for (ItemStack a : mc.player.getArmorItems()) armor.add(a);
			java.util.Collections.reverse(armor); // helmet first
			l.addAll(armor);
		}
		l.removeIf(st -> st == null || st.isEmpty() || !st.isDamageable() || st.getMaxDamage() <= 0);
		return l;
	}

	public static final String PART = "poxhotbar:durability";

	/** Rows the player can switch off in "Move HUD". */
	public static void declarePanel() {
		dev.pox.poxhotbar.core.PoxPanel.declare(PART, "Durability", dev.pox.poxhotbar.core.PoxPanel.row("offhand", "Offhand"),
			dev.pox.poxhotbar.core.PoxPanel.row("details", "Uses left / protection"));
	}

	public static void renderHud(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.durabilityPanel || mc.player == null || mc.options.hudHidden || mc.currentScreen != null) return;
		List<ItemStack> items = items(mc);
		if (!dev.pox.poxhotbar.core.PoxPanel.rowShown(PART, "offhand")) items.remove(mc.player.getOffHandStack());
		if (items.isEmpty()) return;
		dev.pox.poxhotbar.core.PoxPanel.Builder p = panel(items);
		int h = p.height(), w = p.width();
		int sw = g.getScaledWindowWidth(), sh = g.getScaledWindowHeight();
		int x, y;
		switch (Config.durabilityCorner) {
			case 1 -> { x = sw - w - 6; y = 6; }
			case 2 -> { x = 6; y = sh - h - 6; }
			case 3 -> { x = sw - w - 6; y = sh - h - 6; }
			default -> { x = 6; y = 6; }
		}
		p.draw(g, x, y);
	}

	static void draw(DrawContext g, int x, int y, List<ItemStack> items) {
		panel(items).draw(g, x, y);
	}

	private static dev.pox.poxhotbar.core.PoxPanel.Builder panel(List<ItemStack> items) {
		dev.pox.poxhotbar.core.PoxPanel.Builder p = dev.pox.poxhotbar.core.PoxPanel.begin(PART, dev.pox.poxhotbar.core.PoxPanel.DEFAULT_WIDTH);
		int guard = guardPercent();
		boolean details = p.shown("details");
		for (ItemStack st : items) {
			p.custom(null, details ? 20 : 15, (g, x, y, iw) -> {
				int max = st.getMaxDamage(), left = max - st.getDamage();
				int pct = (int) Math.floor(left * 100.0 / max);
				boolean prot = protectedNow(st);
				int c = prot ? Theme.DANGER : pct <= 25 ? Theme.CONFLICT : Theme.GOOD;
				g.drawItem(st, x - 2, y - 1);
				int bx = x + 18, bw = iw - 18;
				Gfx.textRight(g, pct + "%", x + iw, y, c);
				Gfx.text(g, Gfx.trim(st.getName().getString(), bw - Gfx.width(pct + "%") - 4), bx, y, Theme.TEXT);
				int by = y + 10;
				Gfx.fill(g, bx, by, bw, 3, Theme.PANEL_BORDER);
				Gfx.fill(g, bx, by, Math.round(bw * left / (float) max), 3, c);
				if (guard >= 0) Gfx.fill(g, bx + Math.round(bw * guard / 100f), by - 2, 1, 7, Theme.WHITE); // protection starts here
				if (!details) return;
				String info = left + " / " + max + (prot ? "  blocked (Alt)" : guard >= 0 ? "  stop at " + guard + "%" : "");
				g.getMatrices().push();
				g.getMatrices().translate(bx, by + 5, 0);
				g.getMatrices().scale(0.5f, 0.5f, 1f);
				g.drawText(Gfx.font(), info, 0, 0, prot ? Theme.DANGER : Theme.TEXT_MUTED, false);
				g.getMatrices().pop();
			});
		}
		return p;
	}

	// ------------------------------------------------------------------ vitals warnings

	public static void tick(MinecraftClient mc) {
		if (mc.player == null || ++ticks % 10 != 0) return;
		if (!Config.vitalsWarning) {
			healthWarned = foodWarned = false;
			return;
		}
		float hp = mc.player.getHealth(), max = Math.max(1, mc.player.getMaxHealth());
		if (hp > 0 && hp / max <= Config.lowHealthThreshold && !healthWarned) {
			healthWarned = true;
			warn(mc, "Low health!", 0xEF4444);
		} else if (hp / max > Config.lowHealthThreshold + 0.15) healthWarned = false;
		int food = mc.player.getHungerManager().getFoodLevel();
		if (food <= 6 && !foodWarned) {
			foodWarned = true;
			warn(mc, "You are hungry", 0xF59E0B);
		} else if (food > 10) foodWarned = false;
	}

	private static void warn(MinecraftClient mc, String msg, int rgb) {
		mc.inGameHud.setOverlayMessage(Text.literal(msg).styled(s -> s.withColor(rgb)), false);
		if (Config.sounds) mc.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.7f, 1.4f);
	}
}

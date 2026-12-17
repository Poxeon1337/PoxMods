package dev.pox.poxhotbar;

import dev.pox.poxhotbar.ui.Col;
import dev.pox.poxhotbar.ui.Gfx;
import dev.pox.poxhotbar.ui.Icon;
import dev.pox.poxhotbar.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.JumpingMount;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.Collection;
import java.util.List;
import dev.pox.poxhotbar.design.Art;
import dev.pox.poxhotbar.design.CustomDraw;
import dev.pox.poxhotbar.design.Design;
import dev.pox.poxhotbar.design.Skin;

/**
 * Draws the PoxHotbar HUD in one of three styles:
 * GLASS (round glass sockets, liquid symbol, wing bars), MINIMAL (floating items, thin lines)
 * and POXUI (flat dark panel like the other Pox mods).
 * Replaces the vanilla hotbar, status bars, XP bar, mount health and held item name (see InGameHudMixin).
 */
public final class PoxHud {
	private PoxHud() {}

	public static final int STYLE_POXUI = 0, STYLE_GLASS = 1, STYLE_MINIMAL = 2;
	public static final String[] STYLES;
	/** Saved ids of the selectable styles (same order as STYLES). */
	public static final String[] STYLE_IDS;
	static {
		String[] base = {"PoxUI", "Minimal"};
		STYLES = new String[base.length + ArtStyle.NAMES.length];
		System.arraycopy(base, 0, STYLES, 0, base.length);
		System.arraycopy(ArtStyle.NAMES, 0, STYLES, base.length, ArtStyle.NAMES.length);
		STYLE_IDS = new String[STYLES.length];
		STYLE_IDS[0] = "poxui";
		STYLE_IDS[1] = "minimal";
		System.arraycopy(ArtStyle.IDS, 0, STYLE_IDS, base.length, ArtStyle.IDS.length);
	}
	/** First style index that is a pre-rendered ArtStyle. */
	public static final int ART_START = 2;
	public static final int SYM_HEART = 0, SYM_GLOBE = 1, SYM_RING = 2, SYM_CUSTOM = 3;
	public static final String[] SYMBOLS = {"Heart", "Globe", "Ring", "Custom"};
	public static final String[] HP_COLOURS = {"Green", "Red"};

	// layout (GUI px, relative to the screen centre cx and the bottom edge b)
	public static final int SLOT = 20, GAP = 2;
	static final int LEFT_X = -110;          // first of the 4 left slots
	static final int RIGHT_X = 24;           // first of the 5 right slots
	static final int RIGHT_END = RIGHT_X + 5 * SLOT + 4 * GAP; // 132
	static final int OFFHAND_X = LEFT_X - 6 - SLOT;           // -136
	static final int GAUGE_W = 8;
	static final int SLOT_Y = -37;           // slot row top
	static final int CELL_Y = -52;           // emblem cell top (cell 54x52, shape box 46x44 at +4)

	// status colours
	static final int HP_GREEN = 0xFF3FD14A, HP_RED = 0xFFE0313B, HP_LOW = 0xFFE53935;
	static final int POISON = 0xFF8A9E2E, WITHER = 0xFF4A4E57, FROZEN = 0xFF4FB3D1;
	static final int GOLD = 0xFFE8B84A, GOLD_LIGHT = 0xFFFFE07A, SILVER = 0xFFC3CAD4;
	static final int AIR = 0xFF7DD3FC, HUNGER = 0xFF8A9E2E;
	static final int ARMOR_C = 0xFF9EC5EE, FOOD_C = 0xFFF5B731, FOOD_LOW = 0xFFF57C1A, XP_C = 0xFF3A86FF;
	static final int GLASS_DARK = 0xFF161A22;
	static final int POX_HEALTH = 0xFFC2373A;

	// animation state
	private static float shownHealth = -1, lagHealth = -1, shownSel = -1;
	private static long lastNanos;
	// held item name
	private static int tooltipTicks;
	private static int lastSlot = -1;
	private static Item lastItem;
	private static String lastName = "";

	/** True when PoxHotbar should replace the vanilla HUD elements right now. */
	public static boolean active() {
		MinecraftClient c = MinecraftClient.getInstance();
		return Config.enabled && c.player != null && !c.player.isSpectator();
	}

	/** Called every client tick: timer for the held item name (like vanilla). */
	public static void tick(MinecraftClient c) {
		ClientPlayerEntity p = c.player;
		if (p == null) return;
		int slot = p.getInventory().selectedSlot;
		ItemStack st = p.getMainHandStack();
		if (st.isEmpty()) {
			tooltipTicks = 0;
			lastItem = null;
			lastName = "";
		} else {
			String name = st.getName().getString();
			if (slot == lastSlot && st.getItem() == lastItem && name.equals(lastName)) {
				if (tooltipTicks > 0) tooltipTicks--;
			} else {
				double t = 1.0;
				try {
					Object v = c.options.getNotificationDisplayTime().getValue();
					if (v instanceof Double d) t = d;
				} catch (Throwable ignored) {
				}
				tooltipTicks = (int) (40.0 * t);
			}
			lastItem = st.getItem();
			lastName = name;
		}
		lastSlot = slot;
	}

	/** Entry from the mixin. */
	public static void render(DrawContext g) {
		MinecraftClient c = MinecraftClient.getInstance();
		if (c.player == null) return;
		draw(g, c.player, g.getScaledWindowWidth() / 2, g.getScaledWindowHeight(), false);
	}

	public static int slotX(int i) {
		return i < 4 ? LEFT_X + i * (SLOT + GAP) : RIGHT_X + (i - 4) * (SLOT + GAP);
	}

	private static boolean effect(LivingEntity e, String id) {
		try {
			Collection<StatusEffectInstance> list = e.getStatusEffects();
			Identifier want = Identifier.of("minecraft", id);
			for (StatusEffectInstance inst : list) {
				if (inst.getEffectType().matchesId(want)) return true;
			}
		} catch (Throwable ignored) {
		}
		return false;
	}

	/** Arrows (or rockets) a bow / crossbow can shoot: -1 for other items, MAX_VALUE in creative mode. */
	public static int ammo(ClientPlayerEntity p, ItemStack st) {
		if (st.isEmpty() || !(st.getItem() instanceof net.minecraft.item.RangedWeaponItem rw)) return -1;
		if (p.getAbilities().creativeMode) return Integer.MAX_VALUE;
		java.util.function.Predicate<ItemStack> pred = rw.getProjectiles();
		net.minecraft.entity.player.PlayerInventory inv = p.getInventory();
		int n = 0;
		for (int i = 0; i < inv.size(); i++) {
			ItemStack s = inv.getStack(i);
			if (!s.isEmpty() && pred.test(s)) n += s.getCount();
		}
		return n;
	}

	/** Small arrow count in the top right corner of a slot (20 px slot at x / y). */
	static void ammoMark(DrawContext g, ClientPlayerEntity p, ItemStack st, int x, int y) {
		if (!Config.ammoCount) return;
		int n = ammo(p, st);
		if (n < 0) return;
		String t = n == Integer.MAX_VALUE ? "\u221E" : n > 999 ? "999+" : String.valueOf(n);
		int col = n == 0 ? 0xFFFF6B6B : 0xFFBFE3FF;
		g.getMatrices().push();
		g.getMatrices().translate(x + SLOT - 2 - Gfx.width(t) * 0.6f, y + 2, 260);
		g.getMatrices().scale(0.6f, 0.6f, 1f);
		g.drawText(Gfx.font(), t, 0, 0, col, true);
		g.getMatrices().pop();
	}

	/** Gold frame around the offhand slot while it holds a totem. */
	static void totemMark(DrawContext g, ItemStack off, int x, int y) {
		if (!Config.totemMark || !off.isOf(net.minecraft.item.Items.TOTEM_OF_UNDYING)) return;
		Gfx.outline(g, x - 2, y - 2, SLOT + 4, SLOT + 4, 0x66FFD54A);
		Gfx.outline(g, x - 1, y - 1, SLOT + 2, SLOT + 2, 0xFFFFD54A);
	}

	/** Food points the held food gives (main hand first), 0 when there is none or it cannot be eaten now. */
	public static int foodGain(ClientPlayerEntity p) {
		if (!Config.foodPreview) return 0;
		for (ItemStack st : new ItemStack[] {p.getMainHandStack(), p.getOffHandStack()}) {
			net.minecraft.component.type.FoodComponent f = st.get(net.minecraft.component.DataComponentTypes.FOOD);
			if (f != null) return p.canConsume(f.canAlwaysEat()) ? f.nutrition() : 0;
		}
		return 0;
	}

	private static int alpha(int c, double f) {
		return Col.withAlpha(c, (int) Math.round(Col.a(c) * Math.max(0, Math.min(1, f))));
	}

	private static void text(DrawContext g, String s, float x, float y, int col, boolean shadow) {
		g.drawText(Gfx.font(), s, Math.round(x), Math.round(y), col, shadow);
	}

	private static void textC(DrawContext g, String s, float cx, float y, int col, boolean shadow) {
		text(g, s, cx - Gfx.width(s) / 2f, y, col, shadow);
	}

	/** Text scaled around its centre. */
	private static void textScaled(DrawContext g, String s, float cx, float cy, float scale, int col, boolean shadow) {
		g.getMatrices().push();
		g.getMatrices().translate(cx, cy, 0);
		g.getMatrices().scale(scale, scale, 1f);
		text(g, s, -Gfx.width(s) / 2f, -4, col, shadow);
		g.getMatrices().pop();
	}

	/**
	 * Draws the whole HUD.
	 * @param cx centre x, @param b bottom y of the area, @param preview true inside the settings screen
	 */
	public static void draw(DrawContext g, ClientPlayerEntity p, int cx, int b, boolean preview) {
		MinecraftClient c = MinecraftClient.getInstance();
		long now = System.nanoTime();
		float dt = lastNanos == 0 ? 0f : Math.min(0.25f, (now - lastNanos) / 1e9f);
		lastNanos = now;
		float time = (now / 1_000_000L % 10_000_000L) / 1000f;
		boolean anim = Config.animations;

		ClientPlayerInteractionManager im = c.interactionManager;
		boolean statusBars = preview || im == null || im.hasStatusBars();
		boolean xpAllowed = preview || im == null || im.hasExperienceBar();
		double op = Config.opacity;
		int active = Config.activeStyle();
		if (active >= ART_START) {
			ArtStyle art = ArtStyle.get(active - ART_START);
			if (art != null) {
				drawArt(g, p, cx, b, preview, art, dt, time);
				return;
			}
		}
		int style = active == 1 ? STYLE_MINIMAL : STYLE_POXUI;
		boolean pox = style == STYLE_POXUI, glass = style == STYLE_GLASS;
		boolean shadow = !pox;
		boolean art = HudArt.available();

		float s = (float) Config.scale;
		g.getMatrices().push();
		if (s != 1f) {
			g.getMatrices().translate(cx, b, 0);
			g.getMatrices().scale(s, s, 1f);
			g.getMatrices().translate(-cx, -b, 0);
		}

		List<ItemStack> main = p.getInventory().main;
		List<ItemStack> armor = p.getInventory().armor;
		ItemStack off = p.getOffHandStack();
		int sel = Math.max(0, Math.min(8, p.getInventory().selectedSlot));
		boolean showOff = Config.offhandAlways || !off.isEmpty();
		boolean showGauge = Config.armorGauge && statusBars;
		int sy = b + SLOT_Y;
		int offX = cx + OFFHAND_X;

		// ---------------------------------------------------------------- health state
		float hp = Math.max(0f, p.getHealth());
		float max = Math.max(1f, p.getMaxHealth());
		float absorb = Math.max(0f, p.getAbsorptionAmount());
		if (shownHealth < 0 || !anim) { shownHealth = hp; lagHealth = hp; }
		else {
			shownHealth += (hp - shownHealth) * Math.min(1f, dt * 10f);
			if (Math.abs(hp - shownHealth) < 0.02f) shownHealth = hp;
			if (hp >= lagHealth) lagHealth = shownHealth;
			else lagHealth = Math.max(shownHealth, lagHealth - dt * max * 0.35f);
		}
		int baseHp = pox ? POX_HEALTH : (Config.hpColour == 1 ? HP_RED : HP_GREEN);
		int healthCol = baseHp;
		if (Config.effects) {
			if (effect(p, "wither")) healthCol = WITHER;
			else if (effect(p, "poison")) healthCol = POISON;
			else if (p.isFrozen()) healthCol = FROZEN;
		}
		boolean low = Config.lowHealth && statusBars && hp > 0 && hp <= max * Config.lowHealthThreshold;
		float pulse = 0f, beat = 1f;
		if (low) {
			float speed = hp <= max * 0.15f ? 2.4f : 1.4f;
			pulse = anim ? 0.5f + 0.5f * (float) Math.sin(time * Math.PI * 2 * speed) : 1f;
			if (anim) {
				// heartbeat: two quick bumps per cycle
				float ph = (time * speed) % 1f;
				float bump = (float) (Math.exp(-Math.pow((ph - 0.08) / 0.05, 2)) + 0.6 * Math.exp(-Math.pow((ph - 0.26) / 0.05, 2)));
				beat = 1f + 0.07f * bump;
			}
			if (healthCol == baseHp) healthCol = Col.lerp(HP_LOW, 0xFFFF6E6E, pulse * 0.4f);
		}
		boolean showAbs = absorb > 0 && Config.effects;

		// own design (HUD Designer) on PoxUI / Minimal
		Design dsg = Design.forStyle(STYLE_IDS[Math.max(0, Math.min(STYLE_IDS.length - 1, active))]);
		boolean ownPlate = dsg != null && dsg.plate != null && dsg.plate.bg != null && !"design".equals(dsg.plate.bg.type);
		boolean ownSlots = dsg != null && (dsg.slots != null || ownPlate);
		Design.Slots slotCfg = dsg != null && dsg.slots != null ? dsg.slots : CustomDraw.DEFAULT_SLOTS;
		Design.Heart ownHeart = dsg != null && dsg.heart != null && !"design".equals(dsg.heart.shape) ? dsg.heart : null;
		if (ownHeart != null && !ownHeart.beat) beat = 1f;

		// ---------------------------------------------------------------- PoxUI panel
		if (ownPlate) {
			int left = cx + (showOff ? OFFHAND_X : LEFT_X) - 4 - (showGauge ? GAUGE_W + 4 : 0);
			int right = cx + RIGHT_END + 4;
			int panelY = sy - 3;
			Skin.fill(g, dsg.plate.bg, left, panelY, right - left, b - panelY);
		} else if (pox) {
			int left = cx + (showOff ? OFFHAND_X : LEFT_X) - 4 - (showGauge ? GAUGE_W + 4 : 0);
			int right = cx + RIGHT_END + 4;
			int panelY = sy - 3;
			Gfx.box(g, left, panelY, right - left, b - panelY, alpha(Theme.PANEL, op), alpha(Theme.PANEL_BORDER, op + 0.15));
		}

		// ---------------------------------------------------------------- XP / jump bar (behind the symbol)
		int bx0 = cx + LEFT_X, bx1 = cx + RIGHT_END;
		int ry = b - 16;  // bottom text row (armour / food / level)
		JumpingMount jm = p.getJumpingMount();
		float barLevel = -1;
		int barCol = XP_C;
		if (jm != null) {
			barLevel = Math.max(0f, Math.min(1f, p.getMountJumpStrength()));
			barCol = jm.getJumpCooldown() > 0 ? Theme.TEXT_MUTED : GOLD;
		} else if (Config.xpBar && xpAllowed) {
			barLevel = p.experienceProgress;
			barCol = dsg != null && dsg.xp != null ? dsg.xp.color : pox ? Theme.GOOD : XP_C;
		}
		if (barLevel >= 0 && jm == null && dsg != null && dsg.xp != null) {
			CustomDraw.bar(g, dsg, dsg.xp, bx0, bx1, b - 3.5f, glass ? 5 : 3, barLevel, false, String.valueOf(p.experienceLevel));
		} else if (barLevel >= 0) {
			if (pox || !art) {
				int by = b - 5, w = bx1 - bx0;
				Gfx.fill(g, bx0, by, w, 3, alpha(Theme.KEY_FILL, Math.max(0.7, op)));
				Gfx.fill(g, bx0, by, Math.round(Math.max(0, Math.min(1, barLevel)) * w), 3, barCol);
			} else if (glass) {
				float by = b - 7, h = 5;
				HudArt.capsule(g, HudArt.C_FILL, bx0, by, bx1 - bx0, h, 1f, alpha(GLASS_DARK, Math.max(0.75, op)));
				HudArt.capsule(g, HudArt.C_FILL, bx0, by, bx1 - bx0, h, barLevel, barCol);
				HudArt.capsule(g, HudArt.C_SHINE, bx0, by, bx1 - bx0, h, barLevel, 0xFFFFFFFF);
				HudArt.capsule(g, HudArt.C_RIM, bx0, by, bx1 - bx0, h, 1f, alpha(SILVER, 0.9));
			} else {
				float by = b - 5, h = 3;
				HudArt.capsule(g, HudArt.C_FILL, bx0, by, bx1 - bx0, h, 1f, alpha(0xFF000000, 0.35));
				HudArt.capsule(g, HudArt.C_FILL, bx0, by, bx1 - bx0, h, barLevel, barCol);
			}
		}

		// ---------------------------------------------------------------- wings: armour (left) and food (right)
		int food = p.getHungerManager().getFoodLevel();
		boolean hunger = Config.effects && effect(p, "hunger");
		int foodCol = hunger ? HUNGER : food <= 6 ? FOOD_LOW : FOOD_C;
		if (!pox && art && statusBars && Config.wings) {
			float lx = cx - 21 - HudArt.WING_START_X, wy = b - 40 - HudArt.WING_START_Y;
			float rx = cx + 21 - (HudArt.WING_W - HudArt.WING_START_X);
			int track = glass ? alpha(0xFF2B313C, Math.max(0.85, op)) : alpha(0xFF000000, 0.35);
			boolean ownArm = dsg != null && dsg.armour != null, ownFood = dsg != null && dsg.food != null;
			if (!ownArm) {
				HudArt.wingTrack(g, false, lx, wy, track);
				HudArt.wingFill(g, false, lx, wy, Math.min(1f, p.getArmor() / 20f), ARMOR_C);
				if (glass) HudArt.wingShine(g, false, lx, wy, 0xAAFFFFFF);
			}
			if (!ownFood) {
				HudArt.wingTrack(g, true, rx, wy, track);
				int gain = foodGain(p);
				if (gain > 0 && food < 20) HudArt.wingFill(g, true, rx, wy, Math.min(1f, (food + gain) / 20f), alpha(foodCol, 0.35));
				HudArt.wingFill(g, true, rx, wy, food / 20f, foodCol);
				float sat = Math.min(food, p.getHungerManager().getSaturationLevel());
				if (Config.saturation && sat > 0) HudArt.wingFill(g, true, rx, wy, sat / 20f, 0x99FFE58A);
				if (glass) HudArt.wingShine(g, true, rx, wy, 0xAAFFFFFF);
			}
		}
		// own armour / food bars (HUD Designer) above the two slot groups
		if (statusBars && dsg != null && (dsg.armour != null || dsg.food != null)) {
			float wy = sy - 5;
			if (dsg.armour != null) CustomDraw.bar(g, dsg, dsg.armour, cx + LEFT_X + 2, cx - 18, wy, 3, Math.min(1f, p.getArmor() / 20f), true, String.valueOf(p.getArmor()));
			if (dsg.food != null) CustomDraw.bar(g, dsg, dsg.food, cx + 18, cx + RIGHT_END - 2, wy, 3, food / 20f, false, String.valueOf(food));
		}

		// ---------------------------------------------------------------- slots
		float target = slotX(sel);
		if (shownSel < 0 || !anim) shownSel = target;
		else shownSel += (target - shownSel) * Math.min(1f, dt * 18f);
		if (Math.abs(target - shownSel) < 0.3f) shownSel = target;
		float hx = cx + shownSel;
		if (ownSlots) {
			for (int i = 0; i < 9; i++)
				if (!CustomDraw.slotImage(g, dsg, slotCfg, cx + slotX(i), sy, SLOT)) CustomDraw.slot(g, slotCfg, cx + slotX(i), sy, SLOT);
			if (showOff && !CustomDraw.slotImage(g, dsg, slotCfg, offX, sy, SLOT)) CustomDraw.slot(g, slotCfg, offX, sy, SLOT);
			CustomDraw.selected(g, slotCfg, dsg.sel, hx, sy, SLOT, anim ? 0.85f + 0.15f * (float) Math.sin(time * 3.2) : 1f);
		} else if (pox || !art) {
			int slotFill = alpha(Theme.PANEL_LIGHT, op), slotBorder = alpha(Theme.PANEL_BORDER, op + 0.15);
			for (int i = 0; i < 9; i++) Gfx.box(g, cx + slotX(i), sy, SLOT, SLOT, slotFill, slotBorder);
			if (showOff) Gfx.box(g, offX, sy, SLOT, SLOT, alpha(Theme.INPUT_BG, op), slotBorder);
			int ihx = Math.round(hx);
			Gfx.box(g, ihx, sy, SLOT, SLOT, Col.withAlpha(Theme.SELECTED, (int) Math.round(255 * Math.max(0.55, op))), Theme.ACCENT);
			Gfx.outline(g, ihx + 1, sy + 1, SLOT - 2, SLOT - 2, 0x553B82F6);
		} else if (glass) {
			HudArt.socket(g, HudArt.S_HALO, hx, sy, alpha(GOLD, 0.75 + 0.25 * (anim ? Math.sin(time * 3) : 1)));
			for (int i = 0; i < 9; i++) socket(g, cx + slotX(i), sy, op);
			if (showOff) socket(g, offX, sy, op);
			HudArt.socket(g, HudArt.S_BACK, hx, sy, 0x40E8B84A);
			HudArt.socket(g, HudArt.S_RIM, hx, sy, GOLD_LIGHT);
		} else {
			HudArt.socket(g, HudArt.S_HALO, hx, sy, 0x66FFFFFF);
			HudArt.capsule(g, HudArt.C_FILL, hx + 4, sy + 18.5f, 12, 2.2f, 1f, GOLD_LIGHT);
		}

		// ---------------------------------------------------------------- armour durability gauge
		if (showGauge) {
			int gx = (showOff ? offX : cx + LEFT_X) - 4 - GAUGE_W;
			for (int k = 0; k < 4; k++) {
				ItemStack a = armor.size() > 3 - k ? armor.get(3 - k) : ItemStack.EMPTY;
				float f = 1f;
				if (!a.isEmpty() && a.isDamageable() && a.getMaxDamage() > 0) f = 1f - a.getDamage() / (float) a.getMaxDamage();
				int col = a.isEmpty() ? 0 : !a.isDamageable() ? Theme.TEXT_DIM : f > 0.5f ? Theme.GOOD : f > 0.2f ? Theme.CONFLICT : Theme.DANGER;
				if (pox || !art) {
					int gy = sy + 2 + k * 5;
					Gfx.fill(g, gx, gy, GAUGE_W, 2, alpha(Theme.KEY_FILL, Math.max(0.6, op)));
					if (col != 0) Gfx.fill(g, gx, gy, Math.max(1, Math.round(GAUGE_W * f)), 2, col);
				} else {
					float gcx = gx + GAUGE_W - 2.5f, gcy = sy + 2.5f + k * 5;
					HudArt.disc(g, gcx, gcy, 2.2f, alpha(0xFF000000, 0.45));
					if (col != 0) HudArt.disc(g, gcx, gcy, 1.7f, col);
				}
			}
		}

		// ---------------------------------------------------------------- centre symbol
		int sym = Math.max(0, Math.min(3, Config.symbol));
		if (sym == SYM_CUSTOM && !CustomSymbol.available()) sym = SYM_HEART;
		float ex = cx - HudArt.CELL_W / 2f, ey = b + CELL_Y;
		g.getMatrices().push();
		if (beat != 1f) {
			float pcy = ey + HudArt.CELL_H / 2f;
			g.getMatrices().translate(cx, pcy, 0);
			g.getMatrices().scale(beat, beat, 1f);
			g.getMatrices().translate(-cx, -pcy, 0);
		}
		if (ownHeart != null) {
			int state = heartState(p, ownHeart, low, absorb);
			float hcy = ey + HudArt.CELL_H / 2f - ownHeart.up;
			float size = CustomDraw.heart(g, dsg, ownHeart, cx, hcy, shownHealth / max, state, low, pulse);
			heartNumber(g, ownHeart, hp, max, cx, hcy, 1.5f * Math.max(0.6f, ownHeart.size / 100f), low, pulse);
			if (showAbs) textScaled(g, "+" + (int) Math.ceil(absorb), cx, hcy - size / 2f - 4, 0.75f, GOLD_LIGHT, true);
		} else {
		float lvl = shownHealth / max, lagLvl = lagHealth / max;
		float amp = anim && !pox ? 0.9f : 0f;
		int rimCol = pox ? Theme.PANEL_BORDER : glass ? GOLD : alpha(0xFFFFFFFF, 0.55);
		if (low) rimCol = Col.lerp(rimCol, Theme.DANGER, 0.35f + 0.65f * pulse);
		else if (showAbs) rimCol = pox ? GOLD : GOLD_LIGHT;
		int glowCol = low ? alpha(Theme.DANGER, 0.35 + 0.5 * pulse) : showAbs ? alpha(GOLD_LIGHT, 0.6) : glass ? 0x30000000 : 0;
		if (!art) {
			Gfx.box(g, Math.round(ex + 4), Math.round(ey + 4), 46, 44, Theme.PANEL, rimCol);
		} else if (sym == SYM_RING) {
			if (!pox && Col.a(glowCol) > 0) HudArt.ring(g, HudArt.R_GLOW, ex, ey, glowCol);
			HudArt.ring(g, HudArt.R_BACK, ex, ey, pox ? alpha(Theme.PANEL, Math.max(0.8, op)) : alpha(GLASS_DARK, Math.max(0.85, op)));
			HudArt.ring(g, HudArt.R_TRACK, ex, ey, pox ? Theme.KEY_FILL : 0xFF2B313C);
			if (lagLvl > lvl + 0.01f) HudArt.ringLevel(g, ex, ey, lagLvl, 0x99FFFFFF);
			HudArt.ringLevel(g, ex, ey, lvl, healthCol);
			HudArt.ring(g, HudArt.R_RIMS, ex, ey, rimCol);
			if (!pox) HudArt.ring(g, HudArt.R_SHINE, ex, ey, 0xCCFFFFFF);
		} else if (sym == SYM_CUSTOM) {
			if (!pox && Col.a(glowCol) > 0) CustomSymbol.draw(g, ex, ey, alpha(glowCol, 0.5));
			CustomSymbol.draw(g, ex, ey, 0xE0383C46);
			if (lagLvl > lvl + 0.01f) CustomSymbol.liquid(g, ex, ey, lagLvl, time, amp, 0x99FFFFFF);
			CustomSymbol.liquid(g, ex, ey, lvl, time, amp, healthCol != baseHp ? Col.lerp(0xFFFFFFFF, healthCol, 0.6f) : 0xFFFFFFFF);
		} else {
			int row = sym == SYM_GLOBE ? 1 : 0;
			if (!pox && Col.a(glowCol) > 0) HudArt.emblem(g, row, HudArt.GLOW, ex, ey, glowCol);
			HudArt.emblem(g, row, pox ? HudArt.FILL : HudArt.BACK, ex, ey, pox ? alpha(Theme.PANEL, Math.max(0.8, op)) : alpha(GLASS_DARK, Math.max(0.9, op)));
			if (lagLvl > lvl + 0.01f) HudArt.liquid(g, row, ex, ey, lagLvl, time, amp, 0x99FFFFFF);
			HudArt.liquid(g, row, ex, ey, lvl, time, amp, healthCol);
			if (!pox) {
				HudArt.emblem(g, row, HudArt.SHADE, ex, ey, glass ? 0xB0000000 : 0x70000000);
				HudArt.emblem(g, row, HudArt.SHINE, ex, ey, glass ? 0xE0FFFFFF : 0x90FFFFFF);
			}
			HudArt.emblem(g, row, HudArt.RIM, ex, ey, rimCol);
		}
		// numbers
		float ncy = ey + (sym == SYM_HEART ? 22 : 26);
		if (pox) {
			String hpText = (int) Math.ceil(hp) + "/" + (int) Math.ceil(max);
			int ty = Math.round(ncy - 4 - (showAbs ? 4 : 0));
			textC(g, hpText, cx, ty, Theme.WHITE, false);
			if (showAbs) textC(g, "+" + (int) Math.ceil(absorb), cx, ty + 10, GOLD, false);
		} else {
			textScaled(g, String.valueOf((int) Math.ceil(hp)), cx, ncy - 2, 1.5f, Theme.WHITE, true);
			textScaled(g, "/" + (int) Math.ceil(max), cx, ncy + 8, 0.75f, 0xFFD5D9E0, true);
			if (showAbs) textScaled(g, "+" + (int) Math.ceil(absorb), cx, ncy - 12, 0.75f, GOLD_LIGHT, true);
		}
		}
		g.getMatrices().pop();

		// ---------------------------------------------------------------- items
		for (int i = 0; i < 9; i++) {
			ItemStack st = i < main.size() ? main.get(i) : ItemStack.EMPTY;
			if (st.isEmpty()) continue;
			int x = cx + slotX(i) + 2, y = sy + 2;
			g.drawItem(p, st, x, y, i + 1);
			g.drawItemInSlot(c.textRenderer, st, x, y);
		}
		if (showOff && !off.isEmpty()) {
			g.drawItem(p, off, offX + 2, sy + 2, 10);
			g.drawItemInSlot(c.textRenderer, off, offX + 2, sy + 2);
			ammoMark(g, p, off, offX, sy);
			totemMark(g, off, offX, sy);
		}
		for (int i = 0; i < 9 && i < main.size(); i++) ammoMark(g, p, main.get(i), cx + slotX(i), sy);
		if (Config.slotNumbers) {
			g.getMatrices().push();
			g.getMatrices().translate(0, 0, 250);
			for (int i = 0; i < 9; i++) {
				g.getMatrices().push();
				g.getMatrices().translate(cx + slotX(i) + (pox ? 2 : 4), sy + (pox ? 2 : 3), 0);
				g.getMatrices().scale(0.5f, 0.5f, 1f);
				text(g, String.valueOf(i + 1), 0, 0, i == sel ? (pox ? Theme.ACCENT_LIGHT : GOLD_LIGHT) : (pox ? Theme.TEXT_MUTED : 0xFFB0B6C0), shadow);
				g.getMatrices().pop();
			}
			g.getMatrices().pop();
		}

		// ---------------------------------------------------------------- bottom text row
		int muted = pox ? Theme.TEXT_MUTED : 0xFFC8CCD4;
		if (statusBars && Config.statNumbers) {
			String av = String.valueOf(p.getArmor());
			int aw = Gfx.width(av + "/20");
			int ax = cx - 16 - aw;
			Gfx.icon(g, Icon.CHESTPLATE, ax - 11, ry - 1, 9, Theme.TEXT, pox ? Theme.TEXT_DIM : ARMOR_C, Theme.TEXT_MUTED);
			text(g, av, ax, ry, pox ? Theme.TEXT : Theme.WHITE, shadow);
			text(g, "/20", ax + Gfx.width(av), ry, muted, shadow);
			int fx = cx + 16;
			Gfx.icon(g, Icon.DRUMSTICK, fx, ry - 1, 9, Theme.TEXT, pox ? (hunger ? HUNGER : 0xFFC98A5A) : foodCol, Theme.TEXT_MUTED);
			String fv = String.valueOf(food);
			text(g, fv, fx + 11, ry, food <= 6 ? (pox ? Theme.CONFLICT : FOOD_LOW) : (pox ? Theme.TEXT : Theme.WHITE), shadow);
			text(g, "/20", fx + 11 + Gfx.width(fv), ry, muted, shadow);
			int gain = foodGain(p);
			if (gain > 0 && food < 20) text(g, "+" + Math.min(gain, 20 - food), fx + 11 + Gfx.width(fv + "/20") + 3, ry, pox ? Theme.GOOD : 0xFF7CF0A0, shadow);
		}
		if (jm == null && Config.xpBar && xpAllowed) {
			String lv = String.valueOf(p.experienceLevel);
			int lw = Gfx.width(lv);
			String label = pox ? "LVL " : "LV ";
			text(g, lv, bx1 - lw, ry, pox ? Theme.GOOD : 0xFF8EC5FF, shadow);
			text(g, label, bx1 - lw - Gfx.width(label), ry, muted, shadow);
		}

		// ---------------------------------------------------------------- side infos (mount health, air)
		int infoY = pox ? sy - 13 : b - 66;
		int halfFree = 120;
		Entity v = p.getVehicle();
		if (Config.mount && v instanceof LivingEntity le) {
			int mh = (int) Math.ceil(le.getHealth()), mm = (int) Math.ceil(le.getMaxHealth());
			int x = cx + LEFT_X;
			int mw = Gfx.width(mh + "/" + mm) + 17;
			halfFree = Math.min(halfFree, -LEFT_X - mw - 6);
			if (pox) infoBox(g, x, infoY, mw, op);
			Gfx.icon(g, Icon.HORSE, x + 3, infoY + 1, 9, Theme.TEXT, pox ? POX_HEALTH : HP_GREEN, Theme.TEXT_MUTED);
			text(g, String.valueOf(mh), x + 14, infoY + 2, mh <= mm * 0.3f ? Theme.CONFLICT : pox ? Theme.TEXT : Theme.WHITE, shadow);
			text(g, "/" + mm, x + 14 + Gfx.width(String.valueOf(mh)), infoY + 2, muted, shadow);
		}
		int air = p.getAir(), maxAir = p.getMaxAir();
		if (Config.air && statusBars && air < maxAir) {
			int secs = Math.max(0, (int) Math.ceil(air / 20f));
			String t = secs + "s";
			int w = Gfx.width(t) + 17;
			int x = cx + RIGHT_END - w;
			halfFree = Math.min(halfFree, RIGHT_END - w - 6);
			if (pox) infoBox(g, x, infoY, w, op);
			int col = air <= 0 ? Theme.DANGER : secs <= 5 ? Theme.CONFLICT : AIR;
			Gfx.icon(g, Icon.BUBBLE, x + 3, infoY + 1, 9, Theme.TEXT, AIR, Theme.TEXT_MUTED);
			text(g, t, x + 14, infoY + 2, col, shadow);
		}

		// ---------------------------------------------------------------- held item name (+ durability)
		if (Config.itemName) {
			ItemStack st = p.getMainHandStack();
			int ticks = preview ? 40 : tooltipTicks;
			if (!st.isEmpty() && ticks > 0) {
				int a = Math.min(255, ticks * 256 / 10);
				if (a > 8) {
					String name = st.getName().getString();
					int nameCol = Theme.WHITE;
					try {
						Formatting f = st.getRarity().getFormatting();
						Integer cv = f == null ? null : f.getColorValue();
						if (cv != null) nameCol = 0xFF000000 | cv;
					} catch (Throwable ignored) {
					}
					String dur = "";
					int durCol = pox ? Theme.TEXT_DIM : 0xFFC8CCD4;
					if (Config.heldDurability && st.isDamageable() && st.getMaxDamage() > 0) {
						int left2 = st.getMaxDamage() - st.getDamage();
						float f = left2 / (float) st.getMaxDamage();
						dur = left2 + "/" + st.getMaxDamage();
						if (f <= 0.1f) durCol = Theme.DANGER;
						else if (f <= 0.25f) durCol = Theme.CONFLICT;
					}
					int maxW = halfFree * 2 - 10;
					int durW = dur.isEmpty() ? 0 : Gfx.width(dur) + 8;
					name = Gfx.trim(name, maxW - durW);
					int tw = Gfx.width(name) + durW;
					int nx = cx - tw / 2, ny = pox ? b + CELL_Y + 9 - 14 : infoY + 2;
					float fa = a / 255f;
					if (pox) Gfx.box(g, nx - 5, ny - 3, tw + 10, 14, alpha(Theme.PANEL, op * fa), alpha(Theme.PANEL_BORDER, (op + 0.15) * fa));
					else if (art) HudArt.capsule(g, HudArt.C_FILL, nx - 8, ny - 3, tw + 16, 13, 1f, alpha(0xFF000000, 0.45 * fa * Math.max(0.4, op)));
					text(g, name, nx, ny, Col.withAlpha(nameCol, a), shadow);
					if (!dur.isEmpty()) text(g, dur, nx + Gfx.width(name) + 8, ny, Col.withAlpha(durCol, a), shadow);
				}
			}
		}

		g.getMatrices().pop();
	}

	// ------------------------------------------------------------------ pre-rendered styles
	static final int A_L0 = -118, A_R0 = 32, A_RE = 140, A_OFF = -144, A_SLOT_Y = -46, A_ROW_Y = -25;

	static int artSlotX(int i) {
		return i < 4 ? A_L0 + i * (SLOT + GAP) : A_R0 + (i - 4) * (SLOT + GAP);
	}

	private static void drawArt(DrawContext g, ClientPlayerEntity p, int cx, int b, boolean preview, ArtStyle st, float dt, float time) {
		MinecraftClient c = MinecraftClient.getInstance();
		boolean anim = Config.animations;
		ClientPlayerInteractionManager im = c.interactionManager;
		boolean statusBars = preview || im == null || im.hasStatusBars();
		boolean xpAllowed = preview || im == null || im.hasExperienceBar();
		// designed styles: 85 % (default) and more = fully opaque plate, less = see-through
		int bgA = (int) Math.round(255 * Math.max(0.2, Math.min(1.0, Config.opacity / 0.85)));

		float s = (float) Config.scale;
		g.getMatrices().push();
		if (s != 1f) {
			g.getMatrices().translate(cx, b, 0);
			g.getMatrices().scale(s, s, 1f);
			g.getMatrices().translate(-cx, -b, 0);
		}
		List<ItemStack> main = p.getInventory().main;
		List<ItemStack> armor = p.getInventory().armor;
		ItemStack off = p.getOffHandStack();
		int sel = Math.max(0, Math.min(8, p.getInventory().selectedSlot));
		int sy = b + A_SLOT_Y;

		// health state
		float hp = Math.max(0f, p.getHealth());
		float max = Math.max(1f, p.getMaxHealth());
		float absorb = Math.max(0f, p.getAbsorptionAmount());
		if (shownHealth < 0 || !anim) { shownHealth = hp; lagHealth = hp; }
		else {
			shownHealth += (hp - shownHealth) * Math.min(1f, dt * 10f);
			if (Math.abs(hp - shownHealth) < 0.02f) shownHealth = hp;
		}
		boolean low = Config.lowHealth && statusBars && hp > 0 && hp <= max * Config.lowHealthThreshold;
		float pulse = 0f, beat = 1f;
		if (low) {
			float speed = hp <= max * 0.15f ? 2.4f : 1.4f;
			pulse = anim ? 0.5f + 0.5f * (float) Math.sin(time * Math.PI * 2 * speed) : 1f;
			if (anim) {
				float ph = (time * speed) % 1f;
				float bump = (float) (Math.exp(-Math.pow((ph - 0.08) / 0.05, 2)) + 0.6 * Math.exp(-Math.pow((ph - 0.26) / 0.05, 2)));
				beat = 1f + 0.08f * bump;
			}
		}
		int tint = 0xFFFFFFFF;
		if (Config.effects) {
			if (effect(p, "wither")) tint = 0xFF7A7A85;
			else if (effect(p, "poison")) tint = 0xFFA8E070;
			else if (p.isFrozen()) tint = 0xFFB0E8FF;
		}

		// plate + empty slots, bars (the offhand slot only when set or holding something)
		boolean showOff = Config.offhandAlways || !off.isEmpty();
		// own design (HUD Designer): plate, slot shapes, heart and bars that are set to Custom
		Design dsg = Design.forStyle(st.id);
		boolean ownPlate = dsg != null && dsg.plate != null && dsg.plate.bg != null && !"design".equals(dsg.plate.bg.type);
		boolean ownSlots = dsg != null && (dsg.slots != null || ownPlate);
		Design.Slots slotCfg = dsg != null && dsg.slots != null ? dsg.slots : CustomDraw.DEFAULT_SLOTS;
		boolean gaugeOn = Config.armorGauge && statusBars;
		if (ownPlate) {
			int left = cx + (showOff ? A_OFF : A_L0) - (gaugeOn ? 10 : 5);
			Skin.fill(g, dsg.plate.bg, left, sy - 6, cx + A_RE + 5 - left, b - 1 - (sy - 6));
		} else if (ownSlots) {
			if (!st.drawPlate(g, cx, b, showOff, Col.withAlpha(0xFFFFFFFF, bgA))) st.drawBase(g, cx, b, showOff, Col.withAlpha(0xFFFFFFFF, bgA));
		} else {
			st.drawBase(g, cx, b, showOff, Col.withAlpha(0xFFFFFFFF, bgA));
		}
		if (ownSlots) {
			for (int i = 0; i < 9; i++)
				if (!CustomDraw.slotImage(g, dsg, slotCfg, cx + artSlotX(i), sy, SLOT)) CustomDraw.slot(g, slotCfg, cx + artSlotX(i), sy, SLOT);
			if (showOff && !CustomDraw.slotImage(g, dsg, slotCfg, cx + A_OFF, sy, SLOT)) CustomDraw.slot(g, slotCfg, cx + A_OFF, sy, SLOT);
		}
		int food = p.getHungerManager().getFoodLevel();
		if (statusBars && Config.wings) {
			if (dsg != null && dsg.armour != null) artBar(g, st, "arm", cx, b, Math.min(1f, p.getArmor() / 20f), dsg.armour, String.valueOf(p.getArmor()));
			else st.bar(g, "arm", cx, b, Math.min(1f, p.getArmor() / 20f), 0xFFFFFFFF);
			int gain = foodGain(p);
			if (dsg != null && dsg.food != null) {
				artBar(g, st, "food", cx, b, food / 20f, dsg.food, String.valueOf(food));
			} else {
				if (gain > 0 && food < 20) st.bar(g, "food", cx, b, Math.min(1f, (food + gain) / 20f), 0x66FFFFFF);
				st.bar(g, "food", cx, b, food / 20f, Config.effects && effect(p, "hunger") ? 0xFFB8E070 : 0xFFFFFFFF);
				float sat = Math.min(food, p.getHungerManager().getSaturationLevel());
				if (Config.saturation && sat > 0) st.barShine(g, "food", cx, b, sat / 20f, 0x70FFE9A0);
			}
		}
		JumpingMount jm = p.getJumpingMount();
		Design.Bar xpBar = dsg != null && dsg.xp != null ? dsg.xp : ownPlate ? TRACK_ONLY : null;
		if (jm != null) st.bar(g, "xp", cx, b, Math.max(0f, Math.min(1f, p.getMountJumpStrength())), jm.getJumpCooldown() > 0 ? 0xFF888888 : 0xFFFFE070);
		else if (Config.xpBar && xpAllowed) {
			if (xpBar != null) artBar(g, st, "xp", cx, b, xpBar == TRACK_ONLY ? 0 : p.experienceProgress, xpBar, String.valueOf(p.experienceLevel));
			if (xpBar == null || xpBar == TRACK_ONLY) st.bar(g, "xp", cx, b, p.experienceProgress, 0xFFFFFFFF);
		}

		// selected slot (slides)
		float target = artSlotX(sel);
		if (shownSel < 0 || !anim || Math.abs(target - shownSel) > 400) shownSel = target;
		else shownSel += (target - shownSel) * Math.min(1f, dt * 18f);
		if (Math.abs(target - shownSel) < 0.3f) shownSel = target;
		float glowA = anim ? 0.85f + 0.15f * (float) Math.sin(time * 3.2) : 1f;
		if (ownSlots) CustomDraw.selected(g, slotCfg, dsg.sel, cx + shownSel, sy, SLOT, glowA);
		else st.draw(g, "sel", cx, b, shownSel - st.selRef(), 0, Col.withAlpha(0xFFFFFFFF, Math.round(255 * glowA)));

		// armour durability dots left of the offhand slot
		if (Config.armorGauge && statusBars) {
			for (int k = 0; k < 4; k++) {
				ItemStack a = armor.size() > 3 - k ? armor.get(3 - k) : ItemStack.EMPTY;
				float gcx = cx + A_OFF - 4.5f + st.offShift(showOff), gcy = sy + 3.5f + k * 4.5f;
				HudArt.disc(g, gcx, gcy, 1.9f, 0x99000000);
				if (a.isEmpty()) continue;
				float f = 1f;
				if (a.isDamageable() && a.getMaxDamage() > 0) f = 1f - a.getDamage() / (float) a.getMaxDamage();
				int col = !a.isDamageable() ? 0xFFC8CCD4 : f > 0.5f ? 0xFF34D399 : f > 0.2f ? 0xFFF59E0B : 0xFFEF4444;
				HudArt.disc(g, gcx, gcy, 1.4f, col);
			}
		}

		// health symbol (heartbeat when low)
		float hcy = b + st.hpY;
		Design.Heart ownHeart = dsg != null && dsg.heart != null && !"design".equals(dsg.heart.shape) ? dsg.heart : null;
		if (ownHeart != null && !ownHeart.beat) beat = 1f;
		g.getMatrices().push();
		if (beat != 1f) {
			g.getMatrices().translate(cx, hcy, 0);
			g.getMatrices().scale(beat, beat, 1f);
			g.getMatrices().translate(-cx, -hcy, 0);
		}
		if (ownHeart != null) {
			int state = heartState(p, ownHeart, low, absorb);
			float oy = hcy - ownHeart.up;
			float size = CustomDraw.heart(g, dsg, ownHeart, cx, oy, shownHealth / max, state, low, pulse);
			heartNumber(g, ownHeart, hp, max, cx, oy, st.hpScale * Math.max(0.6f, ownHeart.size / 100f), low, pulse);
			if (absorb > 0 && Config.effects) textScaled(g, "+" + (int) Math.ceil(absorb), cx, oy - size / 2f - 4, 0.75f, 0xFFFFE070, true);
		} else {
			int symTint = low ? Col.lerp(tint, 0xFFFF9090, pulse * 0.6f) : tint;
			st.health(g, cx, b, shownHealth / max, symTint);
			int hpCol = low ? Col.lerp(st.hpColor, 0xFFFF5050, 0.4f + 0.6f * pulse) : st.hpColor;
			textScaled(g, String.valueOf((int) Math.ceil(hp)), cx, hcy, st.hpScale, hpCol, st.hpShadow);
			if (absorb > 0 && Config.effects) textScaled(g, "+" + (int) Math.ceil(absorb), cx, hcy - 6 * st.hpScale - 3, 0.75f, 0xFFFFE070, true);
		}
		g.getMatrices().pop();

		// items
		for (int i = 0; i < 9; i++) {
			ItemStack it = i < main.size() ? main.get(i) : ItemStack.EMPTY;
			if (it.isEmpty()) continue;
			int x = cx + artSlotX(i) + 2, y = sy + 2;
			g.drawItem(p, it, x, y, i + 1);
			g.drawItemInSlot(c.textRenderer, it, x, y);
		}
		if (!off.isEmpty()) {
			g.drawItem(p, off, cx + A_OFF + 2, sy + 2, 10);
			g.drawItemInSlot(c.textRenderer, off, cx + A_OFF + 2, sy + 2);
			ammoMark(g, p, off, cx + A_OFF, sy);
			totemMark(g, off, cx + A_OFF, sy);
		}
		for (int i = 0; i < 9 && i < main.size(); i++) ammoMark(g, p, main.get(i), cx + artSlotX(i), sy);
		if (Config.slotNumbers) {
			g.getMatrices().push();
			g.getMatrices().translate(0, 0, 250);
			for (int i = 0; i < 9; i++) {
				g.getMatrices().push();
				g.getMatrices().translate(cx + artSlotX(i) + 3, sy + 3, 0);
				g.getMatrices().scale(0.5f, 0.5f, 1f);
				text(g, String.valueOf(i + 1), 0, 0, i == sel ? 0xFFFFFFFF : 0xFFB0B6C0, true);
				g.getMatrices().pop();
			}
			g.getMatrices().pop();
		}

		// numbers row
		int ry = b + A_ROW_Y;
		boolean sh = st.numShadow;
		if (statusBars && Config.statNumbers) {
			String av = String.valueOf(p.getArmor());
			text(g, av, cx - 36 - Gfx.width(av), ry, st.armColor, sh);
			text(g, String.valueOf(food), cx + 36, ry, food <= 6 ? 0xFFF57C1A : st.foodColor, sh);
			int gain = foodGain(p);
			if (gain > 0 && food < 20) text(g, "+" + Math.min(gain, 20 - food), cx + 36 + Gfx.width(String.valueOf(food)) + 3, ry, 0xFF7CF0A0, sh);
		}
		if (jm == null && Config.xpBar && xpAllowed) {
			String lv = st.lvLabel + " " + p.experienceLevel;
			text(g, lv, cx + A_RE - Gfx.width(lv), ry, st.lvColor, sh);
		}

		// mount health / air above the bars, held item name above the symbol
		int infoY = b - 72;
		int halfFree = 120;
		Entity v = p.getVehicle();
		if (Config.mount && v instanceof LivingEntity le) {
			int mh = (int) Math.ceil(le.getHealth()), mm = (int) Math.ceil(le.getMaxHealth());
			int x = cx + A_L0;
			Gfx.icon(g, Icon.HORSE, x, infoY - 1, 9, Theme.TEXT, HP_GREEN, Theme.TEXT_MUTED);
			text(g, mh + "/" + mm, x + 11, infoY, mh <= mm * 0.3f ? Theme.CONFLICT : Theme.WHITE, true);
			halfFree = Math.min(halfFree, -A_L0 - Gfx.width(mh + "/" + mm) - 18);
		}
		int air = p.getAir(), maxAir = p.getMaxAir();
		if (Config.air && statusBars && air < maxAir) {
			int secs = Math.max(0, (int) Math.ceil(air / 20f));
			String t = secs + "s";
			int w = Gfx.width(t) + 11;
			int x = cx + A_RE - w;
			Gfx.icon(g, Icon.BUBBLE, x, infoY - 1, 9, Theme.TEXT, AIR, Theme.TEXT_MUTED);
			text(g, t, x + 11, infoY, air <= 0 ? Theme.DANGER : secs <= 5 ? Theme.CONFLICT : AIR, true);
			halfFree = Math.min(halfFree, A_RE - w - 8);
		}
		if (Config.itemName) {
			ItemStack it = p.getMainHandStack();
			int ticks = preview ? 40 : tooltipTicks;
			if (!it.isEmpty() && ticks > 0) {
				int a = Math.min(255, ticks * 256 / 10);
				if (a > 8) {
					String name = it.getName().getString();
					int nameCol = Theme.WHITE;
					try {
						Formatting f = it.getRarity().getFormatting();
						Integer cv = f == null ? null : f.getColorValue();
						if (cv != null) nameCol = 0xFF000000 | cv;
					} catch (Throwable ignored) {
					}
					String dur = "";
					int durCol = 0xFFC8CCD4;
					if (Config.heldDurability && it.isDamageable() && it.getMaxDamage() > 0) {
						int left2 = it.getMaxDamage() - it.getDamage();
						float f = left2 / (float) it.getMaxDamage();
						dur = left2 + "/" + it.getMaxDamage();
						if (f <= 0.1f) durCol = Theme.DANGER;
						else if (f <= 0.25f) durCol = Theme.CONFLICT;
					}
					int durW = dur.isEmpty() ? 0 : Gfx.width(dur) + 8;
					name = Gfx.trim(name, halfFree * 2 - 10 - durW);
					int tw = Gfx.width(name) + durW;
					int nx = cx - tw / 2, ny = infoY - 1;
					HudArt.capsule(g, HudArt.C_FILL, nx - 8, ny - 3, tw + 16, 13, 1f, Col.withAlpha(0xFF000000, Math.round(110 * a / 255f)));
					text(g, name, nx, ny, Col.withAlpha(nameCol, a), true);
					if (!dur.isEmpty()) text(g, dur, nx + Gfx.width(name) + 8, ny, Col.withAlpha(durCol, a), true);
				}
			}
		}
		g.getMatrices().pop();
	}

	/** Track-only bar (own plate without an own XP colour: the plate drew no track). */
	static final Design.Bar TRACK_ONLY = new Design.Bar();
	static {
		TRACK_ONLY.color = 0;
		TRACK_ONLY.track = 0x66000000;
	}

	/** Own bar on the place of a style's bar layer (arm, food, xp). */
	static void artBar(DrawContext g, ArtStyle st, String key, int cx, int b, float level, Design.Bar bar, String value) {
		ArtStyle.Layer l = st.layer(key);
		if (l == null) return;
		boolean fromRight = l.extra.length >= 3 && "R".equals(l.extra[0]);
		float e0 = l.extra.length >= 3 ? Float.parseFloat(l.extra[1]) : l.x;
		float e1 = l.extra.length >= 3 ? Float.parseFloat(l.extra[2]) : l.x + l.gw();
		float h = Math.max(2f, Math.min(4f, l.gh() * 0.5f));
		float y = b + l.y + l.gh() / 2f;
		CustomDraw.bar(g, Design.forStyle(st.id), bar, cx + e0, cx + e1, y, h, level, fromRight, value);
	}

	/** The number on an own heart: size, offset, shadow, outline. */
	static void heartNumber(DrawContext g, Design.Heart h, float hp, float max, float cx, float cy, float base, boolean low, float pulse) {
		String num = CustomDraw.number(h.number, hp, max);
		if (num.isEmpty()) return;
		float ts = base * Math.max(20, Math.min(300, h.numberSize)) / 100f;
		float x = cx + h.numberX, y = cy - h.numberY;
		int col = low ? Col.lerp(h.textColor, 0xFFFF5050, 0.4f + 0.6f * pulse) : h.textColor;
		if (h.numberOutline) {
			float o = Math.max(0.5f, ts * 0.5f);
			for (int k = 0; k < 8; k++) {
				double a = k * Math.PI / 4;
				textScaled(g, num, x + (float) Math.cos(a) * o, y + (float) Math.sin(a) * o, ts, h.numberOutlineColor, false);
			}
		}
		textScaled(g, num, x, y, ts, col, h.numberShadow && !h.numberOutline);
	}

	/** Heart state for an own heart: 2 poison, 3 wither, 4 frozen, 5 absorption, 1 low, 0 full. */
	static int heartState(ClientPlayerEntity p, Design.Heart h, boolean low, float absorb) {
		if (Config.effects) {
			if (effect(p, "wither")) return 3;
			if (effect(p, "poison")) return 2;
			if (p.isFrozen()) return 4;
			if (h.goldAbsorb && absorb > 0) return 5;
		}
		return low ? 1 : 0;
	}

	/** Round glass socket (Glass style). */
	private static void socket(DrawContext g, float x, float y, double op) {
		HudArt.socket(g, HudArt.S_BACK, x, y, alpha(GLASS_DARK, Math.max(0.45, op)));
		HudArt.socket(g, HudArt.S_SHINE, x, y, 0x99FFFFFF);
		HudArt.socket(g, HudArt.S_RIM, x, y, alpha(SILVER, Math.min(1, op + 0.3)));
	}

	private static void infoBox(DrawContext g, int x, int y, int w, double op) {
		Gfx.box(g, x, y, w, 11, alpha(Theme.PANEL, op), alpha(Theme.PANEL_BORDER, op + 0.15));
	}
}

package dev.pox.poxhotbar.party;

import dev.pox.poxhotbar.Config;
import dev.pox.poxhotbar.PoxHud;
import dev.pox.poxhotbar.skin.PartyArt;
import dev.pox.poxhotbar.skin.ScreenSkins;
import dev.pox.poxhotbar.skin.SkinProcessor;
import dev.pox.poxhotbar.ui.DynTex;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * Cobblemon party HUD in the hotbar style: compact tiles (portrait in the style's slot frame, name, level, gender,
 * held item, Poke Ball, HP bar, status, XP for the first Pokemon) in a staggered 2-column grid or with the first
 * Pokemon large on top. Replaces Cobblemon's own party list while it is on (Cobblemon's "hide party" key still
 * works). Movable in PoxKeyAtlas "Move HUD" as "Pokemon party".
 */
public final class PartyHud {
	private PartyHud() {}

	public static final String[] LAYOUT_IDS = {"off", "staggered", "leader"};
	public static final String[] LAYOUT_NAMES = {"Off (Cobblemon's own)", "Staggered 2 columns", "First one large"};

	private static final Map<String, DynTex> plates = new HashMap<>();
	private static String platesFor;
	/** Cobblemon's own "hide party" state, kept while its overlay is held back during the HUD frame */
	private static boolean userHide, swapped;

	public static boolean on() {
		return Cobble.usable() && !"off".equals(Config.partyLayout) && styleParams() != null;
	}

	static String styleId() {
		String s = Config.partyStyle;
		if (s == null || s.equals("hotbar")) {
			return Config.activeStyleId();
		}
		return s;
	}

	static SkinProcessor.Params styleParams() {
		SkinProcessor.Params p = ScreenSkins.params(styleId());
		if (p == null) p = ScreenSkins.params("poxui");
		if (p == null) return null;
		SkinProcessor.Params own = ownParams;
		if (own == null || ownBase != p) {
			own = dev.pox.poxhotbar.design.WindowDesign.party(p);
			ownParams = own;
			ownBase = p;
		}
		return own;
	}

	/** the style data with the HUD design's party colours (made again when the design is saved) */
	private static SkinProcessor.Params ownParams, ownBase;

	// ------------------------------------------------------------------ Cobblemon's own list is held back while ours is shown
	/** start of InGameHud.render */
	public static void frameStart() {
		if (!on()) return;
		// a HUD frame inside a HUD frame (another mod draws the HUD again, e.g. into a picture): keep the state read by
		// the outer one, else "hidden by us" would be taken for the player's own choice and stay on for good
		if (depth++ == 0) userHide = Cobble.hiddenByKey();
		Cobble.setHidden(true);
		swapped = true;
	}

	private static int depth;

	/** end of InGameHud.render */
	public static void frameEnd() {
		if (!swapped) return;
		if (depth > 1) {
			depth--;
			return;
		}
		depth = 0;
		swapped = false;
		Cobble.setHidden(userHide);
	}

	/**
	 * Start of every client tick (no HUD frame is running then): if a frame ended without {@link #frameEnd} (a render
	 * error in between), Cobblemon's "hide party" state is put back, so it can never stay switched on by PoxHotbar.
	 */
	public static void tickCheck() {
		if (swapped) {
			depth = 1;
			frameEnd();
		}
	}

	/** Cobblemon's own rule (menus, F3, its hide key), asked with the player's real hide state */
	static boolean visible() {
		if (!swapped) return Cobble.canRender();
		Cobble.setHidden(userHide);
		boolean r = Cobble.canRender();
		Cobble.setHidden(true);
		return r;
	}

	// ------------------------------------------------------------------ drawing
	public static void render(DrawContext g, RenderTickCounter tick) {
		if (!on() || !visible()) return;
		Cobble.Party party = Cobble.party();
		if (party == null) return;
		dev.pox.poxhotbar.core.PoxHud.draw(g, "poxhotbar:party", "Pokemon party", () -> draw(g, party, tick.getTickDelta(true)));
	}

	/** size of the whole HUD in GUI px for a layout */
	static float[] size(boolean leader) {
		return leader ? new float[] {100.4f, 103.4f} : new float[] {122f, 96f};
	}

	static void draw(DrawContext g, Cobble.Party party, float delta) {
		float[] sz = size();
		draw(g, party, delta, 2, (g.getScaledWindowHeight() - sz[1]) / 2f);
	}

	static dev.pox.poxhotbar.design.Design.Party own() {
		dev.pox.poxhotbar.design.Design d = dev.pox.poxhotbar.design.Design.chosen();
		return d == null ? null : d.party;
	}

	/** layout in use: the design's arrangement, else the setting (staggered / leader) */
	public static String layoutId() {
		var o = own();
		if (o != null && o.layout != null && !o.layout.isEmpty()) return o.layout;
		return "leader".equals(Config.partyLayout) ? "leader" : "staggered";
	}

	/**
	 * Place (x, y) and size of each of the 6 tiles from (0, 0), with the design's arrangement, gap, tile size and the
	 * tiles' own moves (2.13.0). Without a design: exactly the old staggered / leader places.
	 */
	public static float[][] layout() {
		var o = own();
		String id = layoutId();
		float s = o == null ? 1f : Math.max(50, Math.min(200, o.tileSize)) / 100f;
		float gap = o == null ? 2 : Math.max(-10, Math.min(30, o.gap));
		float W = PartyArt.W * s, H = PartyArt.H * s, colW = W + gap, rowH = H + gap;
		float[][] pos = new float[6][];
		for (int i = 0; i < 6; i++) {
			float x, y, sc = s;
			switch (id) {
				case "leader" -> {
					float s0 = 1.25f * s, s1 = 0.82f * s;
					float tw = PartyArt.W * s1, th = PartyArt.H * s1;
					float total = 2 * tw + gap;
					if (i == 0) { sc = s0; x = (total - PartyArt.W * s0) / 2f; y = 0; }
					else {
						sc = s1;
						int k = i - 1;
						float y0 = PartyArt.H * s0 + 3;
						if (k < 4) { x = (k % 2) * (tw + gap); y = y0 + (k / 2) * (th + gap); }
						else { x = (tw + gap) / 2f; y = y0 + 2 * (th + gap); }
					}
				}
				case "column" -> { x = 0; y = i * rowH; }
				case "row" -> { x = i * colW; y = 0; }
				case "grid2" -> { x = (i % 2) * colW; y = (i / 2) * rowH; }
				case "grid3" -> { x = (i % 3) * colW; y = (i / 3) * rowH; }
				default -> { x = (i % 2) * colW; y = (i / 2) * rowH + (i % 2) * rowH / 2f; }
			}
			if (o != null && o.tileOffsets != null && o.tileOffsets.length >= 12) {
				x += o.tileOffsets[2 * i];
				y += o.tileOffsets[2 * i + 1];
			}
			pos[i] = new float[] {x, y, sc};
		}
		// keep the whole arrangement at (0, 0)
		float mx = Float.MAX_VALUE, my = Float.MAX_VALUE;
		for (float[] p : pos) { mx = Math.min(mx, p[0]); my = Math.min(my, p[1]); }
		for (float[] p : pos) { p[0] -= mx; p[1] -= my; }
		return pos;
	}

	/** Sample party for the HUD Designer's preview (no Pokemon models, the tiles only). */
	public static void preview(DrawContext g, float x, float y) {
		if (styleParams() == null) return;
		java.util.List<Cobble.Mon> mons = new java.util.ArrayList<>();
		String[][] data = {{"Pikachu", "34", "electric"}, {"Eevee", "28", "normal"}, {"Gengar", "51", "ghost"},
			{"Lapras", "45", "water"}, {"Charizard", "62", "fire"}, {"Snorlax", "40", "normal"}};
		int[] hp = {100, 70, 35, 12, 0, 88};
		// a Poke Ball and a few held items, so these parts show in the preview (stand-ins without Cobblemon)
		var reg = net.minecraft.registry.Registries.ITEM;
		var ballItem = reg.get(net.minecraft.util.Identifier.of("cobblemon", "poke_ball"));
		if (ballItem == net.minecraft.item.Items.AIR) ballItem = net.minecraft.item.Items.SNOWBALL;
		var heldItem = reg.get(net.minecraft.util.Identifier.of("cobblemon", "leftovers"));
		if (heldItem == net.minecraft.item.Items.AIR) heldItem = net.minecraft.item.Items.APPLE;
		for (int i = 0; i < data.length; i++) {
			int max = 100;
			mons.add(new Cobble.Mon(null, java.util.UUID.nameUUIDFromBytes(data[i][0].getBytes()), net.minecraft.text.Text.literal(data[i][0]),
				Integer.parseInt(data[i][1]), hp[i], max, hp[i] == 0, i % 2 == 0 ? "MALE" : "FEMALE", i % 3 == 0 ? new net.minecraft.item.ItemStack(heldItem) : net.minecraft.item.ItemStack.EMPTY,
				new net.minecraft.item.ItemStack(ballItem), i == 3 ? "psn" : null, 0.6f, i == 1 ? "out" : null, new String[] {data[i][2]}));
		}
		draw(g, new Cobble.Party(mons, 0), 0, x, y);
	}

	/** the whole HUD size of the layout in use (preview, Move HUD, the HUD's place on the left) */
	public static float[] size() {
		if (own() == null) return size("leader".equals(Config.partyLayout));
		float w = 0, h = 0;
		for (float[] p : layout()) {
			w = Math.max(w, p[0] + PartyArt.W * p[2]);
			h = Math.max(h, p[1] + PartyArt.H * p[2]);
		}
		return new float[] {w, h};
	}

	static void draw(DrawContext g, Cobble.Party party, float delta, float ox, float oy) {
		int anim = Cobble.animationMode();
		float[][] lay = layout();
		float[][] pos = new float[6][];
		boolean[] sels = new boolean[6], anims = new boolean[6];
		for (int i = 0; i < 6 && i < party.slots().size(); i++) {
			Cobble.Mon mon = party.slots().get(i);
			if (mon == null) continue;
			float x = lay[i][0], y = lay[i][1], sc = lay[i][2];
			boolean sel = i == party.selected();
			boolean animate = anim == 2 || (anim == 1 && sel);
			pos[i] = new float[] {ox + x, oy + y, sc};
			sels[i] = sel;
			anims[i] = animate;
		}
		// glow behind the selected Pokemon first, so the other tiles stay on top of it
		for (int i = 0; i < 6; i++) {
			if (pos[i] == null || !sels[i]) continue;
			float sc = pos[i][2], m = PartyArt.GLOW;
			g.getMatrices().push();
			g.getMatrices().translate(pos[i][0], pos[i][1], 0);
			g.getMatrices().scale(sc, sc, 1);
			glow().draw(g, -m, -m, PartyArt.W + 2 * m, PartyArt.H + 2 * m);
			g.getMatrices().pop();
		}
		for (int i = 0; i < 6; i++) {
			if (pos[i] == null) continue;
			tile(g, party.slots().get(i), pos[i][0], pos[i][1], pos[i][2], sels[i], i == 0, anims[i] ? delta : 0f);
		}
	}

	static DynTex glow() {
		tex("n", false, false); // style check first (drops the pictures of another style)
		DynTex t = plates.get("glow");
		if (t == null) {
			t = new DynTex("partyglow");
			t.linear = true;
			t.upload(PartyArt.glow(styleParams()), (PartyArt.W + 2 * PartyArt.GLOW) * PartyArt.K, (PartyArt.H + 2 * PartyArt.GLOW) * PartyArt.K);
			plates.put("glow", t);
		}
		return t;
	}

	static DynTex plate(boolean selected) {
		return tex(selected ? "sel" : "n", selected, false);
	}

	/** frame + plate around the portrait with a hole in the frame's shape (drawn over the portrait) */
	static DynTex mask(boolean selected) {
		return tex(selected ? "selmask" : "mask", selected, true);
	}

	static DynTex tex(String key, boolean selected, boolean mask) {
		String id = styleId();
		if (!id.equals(platesFor)) {
			for (DynTex t : plates.values()) t.close();
			plates.clear();
			platesFor = id;
		}
		DynTex t = plates.get(key);
		if (t == null) {
			t = new DynTex("party");
			t.linear = true;
			SkinProcessor.Params p = styleParams();
			t.upload(mask ? PartyArt.frameMask(p, selected) : PartyArt.plate(p, selected), PartyArt.W * PartyArt.K, PartyArt.H * PartyArt.K);
			plates.put(key, t);
		}
		return t;
	}

	/** drops the tile pictures (resources reloaded) */
	public static void invalidate() {
		ownParams = null;
		ownBase = null;
		for (DynTex t : plates.values()) t.close();
		plates.clear();
		platesFor = null;
	}

	static void tile(DrawContext g, Cobble.Mon mon, float x, float y, float sc, boolean selected, boolean first, float delta) {
		MinecraftClient mc = MinecraftClient.getInstance();
		TextRenderer tr = mc.textRenderer;
		SkinProcessor.Params p = styleParams();
		MatrixStack ms = g.getMatrices();
		ms.push();
		ms.translate(x, y, 0);
		ms.scale(sc, sc, 1);
		// the other Pokemon: plate and frame a bit darker, so the selected one stands out (portrait and text stay)
		dev.pox.poxhotbar.design.Design dsg0 = dev.pox.poxhotbar.design.Design.chosen();
		dev.pox.poxhotbar.design.Design.Party own0 = dsg0 == null ? null : dsg0.party;
		float dim = selected || (own0 != null && !own0.dimOthers) ? 1f : 0.72f;
		int dimCol = 0xFF000000 | Math.round(dim * 255) * 0x010101;
		if (own0 != null && own0.background != null && "image".equals(own0.background.type)) {
			// 2.12.3: in the tile's own rounded shape (square corners stuck out behind the round tile)
			dev.pox.poxhotbar.design.Design.Bg bg = own0.background;
			String keepC = bg.corners;
			int keepR = bg.radius;
			String keepF = bg.frame;
			bg.corners = "round";
			bg.radius = Math.round(PartyArt.RADIUS);
			bg.frame = "none"; // the tile's own rim is the frame
			try {
				dev.pox.poxhotbar.design.Skin.fill(g, bg, 0, 0, PartyArt.W, PartyArt.H);
			} finally {
				bg.corners = keepC;
				bg.radius = keepR;
				bg.frame = keepF;
			}
		}
		dev.pox.poxhotbar.Tint.draw(g, plate(selected), dimCol, 0, 0, PartyArt.W, PartyArt.H);
		g.draw();

		// portrait: Cobblemon's own, filling the frame's opening; the scissor keeps it inside the opening's box and
		// the mask drawn over it cuts it to the frame's shape (circle, octagon, square ...)
		float[] ob = PartyArt.openingBox(p);
		float box = Math.max(ob[2], ob[3]);
		float bx = ob[0] + ob[2] / 2f - box / 2f, by = ob[1] + ob[3] / 2f - box / 2f;
		int sx0 = (int) Math.ceil(x + ob[0] * sc), sy0 = (int) Math.ceil(y + ob[1] * sc);
		int sx1 = (int) Math.floor(x + (ob[0] + ob[2]) * sc), sy1 = (int) Math.floor(y + (ob[1] + ob[3]) * sc);
		g.enableScissor(sx0, sy0, sx1, sy1);
		ms.push();
		ms.translate(bx, by, 0);
		float k = box / 21f;
		ms.scale(k, k, k);
		// the portrait stays in its frame (the frame is part of the tile): hide it or show an own picture there
		var pe = elem("portrait");
		if (pe == null || !pe.hidden) {
			var d0 = pe != null && pe.image != null && !pe.image.isEmpty() ? dev.pox.poxhotbar.design.Design.chosen() : null;
			var pic = d0 == null ? null : dev.pox.poxhotbar.design.Art.pic(d0.folder().resolve(pe.image), true);
			if (pic != null && pic.tex.ready()) dev.pox.poxhotbar.Tint.draw(g, pic.tex, 0xFFFFFFFF, 0, 0, 21, 21, pic.u(), pic.v(), pic.w, pic.h);
			else Cobble.portrait(ms, mon, delta);
		}
		ms.pop();
		g.disableScissor();
		// the 3D model writes depth well in front of the GUI layer: the mask goes further forward so it covers it
		ms.push();
		ms.translate(0, 0, 400);
		dev.pox.poxhotbar.Tint.draw(g, mask(selected), dimCol, 0, 0, PartyArt.W, PartyArt.H);
		g.draw();
		ms.pop();
		ms.push();
		ms.translate(0, 0, 500);   // text and icons above the portrait and the mask

		boolean fainted = mon.fainted();
		dev.pox.poxhotbar.design.Design dsg = dev.pox.poxhotbar.design.Design.chosen();
		dev.pox.poxhotbar.design.Design.Party own = dsg == null ? null : dsg.party;
		int label = fainted ? 0xFF969696 : own != null ? own.name : (p.label | 0xFF000000);
		// line 1: name
		// long names first get a bit smaller (down to 0.5), only then shortened with ".."
		String name = mon.name().getString();
		float avail = PartyArt.W - 27 - 3;
		float nameMul = own != null ? Math.max(50, Math.min(150, own.nameSize)) / 100f : 1f;
		float nameScale = Math.max(0.5f, Math.min(0.62f, avail / Math.max(1, tr.getWidth(name)))) * nameMul;
		int maxW = (int) (avail / nameScale);
		if (tr.getWidth(name) > maxW) name = tr.trimToWidth(name, maxW - tr.getWidth("..")) + "..";
		if (elemBegin(g, "name")) text(g, tr, name, 27, 3 + (0.62f - nameScale) * 4, nameScale, fainted ? label : elemColour("name", label));
		elemEnd(g);
		// line 2: level + gender, item + ball on the right
		float lx = 27;
		if (elemBegin(g, "level")) {
			lx = 27 + text(g, tr, "Lv", 27, 11.6f, 0.5f, 0xFFC8C8D2) + 0.8f;
			lx += text(g, tr, String.valueOf(mon.level()), lx, 11f, 0.62f, elemColour("level", own != null ? own.level : 0xFFFFFFFF)) + 1.5f;
		} else lx = 27 + tr.getWidth("Lv") * 0.5f + 0.8f + tr.getWidth(String.valueOf(mon.level())) * 0.62f + 1.5f;
		elemEnd(g);
		if (elemBegin(g, "gender")) {
			if ("MALE".equals(mon.gender())) text(g, tr, "♂", lx, 10.8f, 0.62f, elemColour("gender", 0xFF6EAAFF));
			else if ("FEMALE".equals(mon.gender())) text(g, tr, "♀", lx, 10.8f, 0.62f, elemColour("gender", 0xFFFF78B4));
		}
		elemEnd(g);
		if (elemBegin(g, "ball")) item(g, mon.ball(), 50.5f, 10f, 7f);
		elemEnd(g);
		// held item in the bottom right corner of the portrait frame (status badge sits bottom left)
		if (Config.partyHeld && !mon.held().isEmpty()) {
			if (elemBegin(g, "held")) {
				fill(g, 17.5f, 17f, 8f, 8f, 0xA0000000);
				item(g, mon.held(), 18f, 17.5f, 7f);
			}
			elemEnd(g);
		}
		// line 3: HP bar (+ XP for the first one)
		float hx = 27, hy = 19, hw = PartyArt.W - 27 - 4, hh = 3;
		float hp = mon.maxHp() > 0 ? Math.max(0, Math.min(1, mon.hp() / (float) mon.maxHp())) : 0;
		int hc = own != null ? (hp > 0.5f ? own.hpHigh : hp > 0.2f ? own.hpMid : own.hpLow) : hp > 0.5f ? 0xFF5AD76E : hp > 0.2f ? 0xFFF0C846 : 0xFFEB5046;
		boolean xpRow = first ? mon.xp() > 0 : Config.partyXp && mon.level() < 100;
		if (own != null && own.bars != null) {
			if (elemBegin(g, "hp")) dev.pox.poxhotbar.design.CustomDraw.bar(g, dsg, own.bars.with(hc, own.track), hx, hx + hw, hy + hh / 2f, hh, hp, false, mon.hp() + "/" + mon.maxHp());
			elemEnd(g);
			if (xpRow) {
				if (elemBegin(g, "xp")) dev.pox.poxhotbar.design.CustomDraw.bar(g, dsg, own.bars.with(own.xp, own.track), hx, hx + hw, hy + hh + 1.2f, 1.2f, mon.xp(), false);
				elemEnd(g);
			}
		} else {
			if (elemBegin(g, "hp")) {
				fill(g, hx, hy, hw, hh, own != null ? own.track : 0x96000000);
				if (hp > 0) fill(g, hx, hy, Math.max(1, hw * hp), hh, hc);
			}
			elemEnd(g);
			if (xpRow) {
				if (elemBegin(g, "xp")) {
					fill(g, hx, hy + hh + 0.6f, hw, 1.2f, own != null ? own.track : 0x96000000);
					fill(g, hx, hy + hh + 0.6f, hw * mon.xp(), 1.2f, own != null ? own.xp : 0xFF6EC8FF);
				}
				elemEnd(g);
			}
		}
		// types: small colour marks on the left edge of the portrait (below the OUT / SHOULDER pill, above the status)
		if (Config.partyTypes && mon.types() != null) {
			if (elemBegin(g, "types")) {
				float ty = 7.5f;
				for (String t : mon.types()) {
					if (t == null) continue;
					fill(g, 1.5f, ty - 0.5f, 4.5f, 4.5f, 0xE0000000);
					fill(g, 2f, ty, 3.5f, 3.5f, typeColour(t));
					ty += 4.5f;
				}
			}
			elemEnd(g);
		}
		if (fainted) {
			if (elemBegin(g, "fainted")) text(g, tr, "FAINTED", 31, 16.6f, 0.45f, elemColour("fainted", 0xFFEB5A50));
			elemEnd(g);
		}
		// status badge on the portrait
		if (mon.status() != null && !fainted && elemBegin(g, "status")) {
			String s = mon.status().toUpperCase(java.util.Locale.ROOT);
			int col = switch (mon.status()) {
				case "psn", "tox" -> 0xFF9A3CBE;
				case "brn" -> 0xFFE0662E;
				case "par" -> 0xFFD8B020;
				case "frz" -> 0xFF5AB4E6;
				default -> 0xFF8C8C9A;
			};
			fill(g, 2, 18.5f, 13, 5.5f, elemColour("status", col));
			text(g, tr, s, 3.2f, 19.4f, 0.45f, 0xFFFFFFFF);
		}
		if (mon.status() != null && !fainted) elemEnd(g);
		// where it is: "OUT" (sent out) or "SHOULDER" as a pill on top of the portrait frame
		if (mon.where() != null && elemBegin(g, "where")) {
			boolean out = mon.where().equals("out");
			String w = out ? "OUT" : "SHOULDER";
			int col = out ? 0xFF2EA84E : 0xFF3A7FD8;
			float tw = tr.getWidth(w) * 0.45f, pw = tw + 3f, px = 13f - pw / 2f;
			fill(g, px - 0.5f, 0f, pw + 1f, 6.5f, 0xE0000000);
			fill(g, px, 0.5f, pw, 5.5f, col);
			text(g, tr, w, px + 1.5f, 1.4f, 0.45f, 0xFFFFFFFF);
		}
		if (mon.where() != null) elemEnd(g);
		ms.pop();
		ms.pop();
	}

	// ------------------------------------------------------------------ parts of a tile (2.13.0)

	/** The parts of a tile and their box in tile coordinates (x, y, w, h): pivot for size, place of own pictures. */
	public static final String[] ELEMS = {"name", "level", "gender", "ball", "held", "hp", "xp", "types", "status", "where", "fainted", "portrait"};
	public static final String[] ELEM_NAMES = {"Name", "Level", "Gender", "Poke Ball", "Held item", "HP bar", "XP bar", "Types", "Status", "Out / shoulder", "Fainted", "Portrait"};
	public static final float[][] ELEM_BOX = {
		{27, 3, 30, 6}, {27, 10.5f, 16, 6}, {43, 10.5f, 5, 6}, {50.5f, 10, 7, 7}, {17.5f, 17, 8, 8}, {27, 19, 29, 3},
		{27, 22.6f, 29, 1.6f}, {1.5f, 7, 4.5f, 9}, {2, 18.5f, 13, 5.5f}, {6, 0, 14, 6.5f}, {31, 16.6f, 22, 4}, {3, 2, 21, 21}};

	static int elemIndex(String key) {
		for (int i = 0; i < ELEMS.length; i++) if (ELEMS[i].equals(key)) return i;
		return -1;
	}

	static dev.pox.poxhotbar.design.Design.Elem elem(String key) {
		var o = own();
		return o == null || o.elems == null ? null : o.elems.get(key);
	}

	/**
	 * Starts drawing a part: false when it is hidden. Moves and sizes it (around its box's middle); with an own
	 * picture the picture is drawn in the box, and false is returned so the drawn part is left out.
	 */
	static boolean elemBegin(DrawContext g, String key) {
		var e = elem(key);
		g.getMatrices().push();
		if (e == null) return true;
		if (e.hidden) return false;
		float[] b = ELEM_BOX[Math.max(0, elemIndex(key))];
		float cx = b[0] + b[2] / 2f, cy = b[1] + b[3] / 2f, k = Math.max(20, Math.min(400, e.size)) / 100f;
		g.getMatrices().translate(e.x + cx, e.y + cy, 0);
		g.getMatrices().scale(k, k, 1);
		g.getMatrices().translate(-cx, -cy, 0);
		if (e.image != null && !e.image.isEmpty()) {
			var d = dev.pox.poxhotbar.design.Design.chosen();
			var pic = d == null ? null : dev.pox.poxhotbar.design.Art.pic(d.folder().resolve(e.image), true);
			if (pic != null && pic.tex.ready()) {
				// the picture keeps its shape inside the part's box (height of the box)
				float ph = b[3], pw = ph * pic.w / (float) Math.max(1, pic.h);
				if (key.equals("hp") || key.equals("xp")) pw = b[2];
				dev.pox.poxhotbar.Tint.draw(g, pic.tex, 0xFFFFFFFF, b[0], b[1], pw, ph, pic.u(), pic.v(), pic.w, pic.h);
				return false;
			}
		}
		return true;
	}

	static void elemEnd(DrawContext g) {
		g.getMatrices().pop();
	}

	/** the part's own colour, or the given one */
	static int elemColour(String key, int def) {
		var e = elem(key);
		return e != null && e.color != 0 ? e.color : def;
	}

	/** usual colour of a Pokemon type */
	static int typeColour(String t) {
		return 0xFF000000 | switch (t.toLowerCase(java.util.Locale.ROOT)) {
			case "normal" -> 0xA8A77A;
			case "fire" -> 0xEE8130;
			case "water" -> 0x6390F0;
			case "electric" -> 0xF7D02C;
			case "grass" -> 0x7AC74C;
			case "ice" -> 0x96D9D6;
			case "fighting" -> 0xC22E28;
			case "poison" -> 0xA33EA1;
			case "ground" -> 0xE2BF65;
			case "flying" -> 0xA98FF3;
			case "psychic" -> 0xF95587;
			case "bug" -> 0xA6B91A;
			case "rock" -> 0xB6A136;
			case "ghost" -> 0x735797;
			case "dragon" -> 0x6F35FC;
			case "dark" -> 0x705746;
			case "steel" -> 0xB7B7CE;
			case "fairy" -> 0xD685AD;
			default -> 0x9A9AA6;
		};
	}

	/** text at a fractional position and size; returns the width in GUI px */
	static float text(DrawContext g, TextRenderer tr, String s, float x, float y, float scale, int color) {
		MatrixStack ms = g.getMatrices();
		ms.push();
		ms.translate(x, y, 0);
		ms.scale(scale, scale, 1);
		g.drawText(tr, s, 0, 0, color, true);
		ms.pop();
		return tr.getWidth(s) * scale;
	}

	static void fill(DrawContext g, float x, float y, float w, float h, int color) {
		MatrixStack ms = g.getMatrices();
		ms.push();
		ms.translate(x, y, 0);
		ms.scale(0.25f, 0.25f, 1);
		g.fill(0, 0, Math.max(1, Math.round(w * 4)), Math.max(1, Math.round(h * 4)), color);
		ms.pop();
	}

	static void item(DrawContext g, ItemStack stack, float x, float y, float size) {
		if (stack == null || stack.isEmpty()) return;
		MatrixStack ms = g.getMatrices();
		ms.push();
		ms.translate(x, y, 0);
		ms.scale(size / 16f, size / 16f, 1);
		g.drawItem(stack, 0, 0);
		ms.pop();
	}
}

package dev.pox.poxhotbar.party;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Reads the player's Cobblemon party on the client and draws Cobblemon's own portraits. Reflection only: Cobblemon
 * is not needed to build or run PoxHotbar. Every call fails soft (returns null / false) so a Cobblemon update can
 * only switch the party HUD off, never crash the game.
 */
public final class Cobble {
	private Cobble() {}

	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded("cobblemon");
	private static boolean broken;

	/** one party member, read once per frame */
	public record Mon(Object pokemon, UUID uuid, Text name, int level, int hp, int maxHp, boolean fainted,
					  String gender, ItemStack held, ItemStack ball, String status, float xp, String where, String[] types) {}

	public record Party(List<Mon> slots, int selected) {}

	private static final Map<String, Method> methods = new HashMap<>();
	private static final Map<UUID, Object> states = new HashMap<>();
	private static final Map<Object, ItemStack> balls = new HashMap<>();

	public static boolean usable() {
		return LOADED && !broken;
	}

	static Method m(Class<?> c, String name, int params) {
		String key = c.getName() + "#" + name + "/" + params;
		Method r = methods.get(key);
		if (r != null) return r;
		for (Class<?> k = c; k != null && r == null; k = k.getSuperclass())
			for (Method x : k.getDeclaredMethods()) if (x.getName().equals(name) && x.getParameterCount() == params) { r = x; break; }
		if (r == null) for (Class<?> i : c.getInterfaces()) for (Method x : i.getMethods()) if (x.getName().equals(name) && x.getParameterCount() == params) r = x;
		if (r == null) throw new IllegalStateException("no " + key);
		r.setAccessible(true);
		methods.put(key, r);
		return r;
	}

	static Object call(Object o, String name, Object... args) throws Exception {
		return m(o.getClass(), name, args.length).invoke(o, args);
	}

	static Object statik(String cls, String name, Object... args) throws Exception {
		return m(Class.forName(cls), name, args.length).invoke(null, args);
	}

	static Object client() throws Exception {
		return Class.forName("com.cobblemon.mod.common.client.CobblemonClient").getField("INSTANCE").get(null);
	}

	static Class<?> hideBinding() throws Exception {
		return Class.forName("com.cobblemon.mod.common.client.keybind.keybinds.HidePartyBinding");
	}

	/** a battle is running for this player (false when Cobblemon cannot be read) */
	public static boolean inBattle() {
		if (!usable()) return false;
		try {
			return call(client(), "getBattle") != null;
		} catch (Throwable t) {
			return false;
		}
	}

	/** Cobblemon's "hide party" toggle (its own key) */
	public static boolean hiddenByKey() {
		try {
			Class<?> c = hideBinding();
			return (boolean) call(c.getField("INSTANCE").get(null), "getShouldHide");
		} catch (Throwable t) {
			return false;
		}
	}

	public static void setHidden(boolean v) {
		try {
			Class<?> c = hideBinding();
			call(c.getField("INSTANCE").get(null), "setShouldHide", v);
		} catch (Throwable t) {
			fail(t);
		}
	}

	/** Cobblemon's own rule for when the party is shown (menus, F3, hide key) */
	public static boolean canRender() {
		try {
			Class<?> c = Class.forName("com.cobblemon.mod.common.client.gui.PartyOverlay");
			Object comp = c.getField("Companion").get(null);
			return (boolean) call(comp, "canRender");
		} catch (Throwable t) {
			fail(t);
			return false;
		}
	}

	/** the party, or null when there is none / Cobblemon cannot be read */
	public static Party party() {
		if (!usable()) return null;
		try {
			// the slots come from the shared shared party reader (PoxParty, API 29)
			List<Object> slots = dev.pox.poxhotbar.core.PoxParty.slots();
			if (slots == null) return null;
			int sel = dev.pox.poxhotbar.core.PoxParty.selected();
			List<Mon> out = new ArrayList<>(6);
			boolean any = false;
			for (Object p : slots) {
				Mon mon = p == null ? null : read(p);
				out.add(mon);
				any |= mon != null;
			}
			return any ? new Party(out, sel) : null;
		} catch (Throwable t) {
			fail(t);
			return null;
		}
	}

	static Mon read(Object p) throws Exception {
		Class<?> pc = p.getClass();
		Text name = (Text) m(pc, "getDisplayName$default", 4).invoke(null, p, false, 1, null);
		int level = (int) call(p, "getLevel");
		int hp = (int) call(p, "getCurrentHealth");
		int max = (int) call(p, "getMaxHealth");
		boolean fainted = (boolean) call(p, "isFainted");
		Object g = call(p, "getGender");
		String gender = g == null ? "GENDERLESS" : ((Enum<?>) g).name();
		ItemStack held = (ItemStack) call(p, "heldItem");
		Object ballObj = call(p, "getCaughtBall");
		ItemStack ball = ballObj == null ? ItemStack.EMPTY : balls.computeIfAbsent(ballObj, b -> {
			try {
				return new ItemStack((Item) call(b, "getItem$common"));
			} catch (Throwable t) {
				return ItemStack.EMPTY;
			}
		});
		String status = null;
		Object sc = call(p, "getStatus");
		if (sc != null) {
			Object st = call(sc, "getStatus");
			if (st != null) status = (String) call(st, "getShowdownName");
		}
		float xp = 0;
		try {
			Object grp = call(p, "getExperienceGroup");
			int exp = (int) call(p, "getExperience");
			int a = (int) m(grp.getClass(), "getExperience", 1).invoke(grp, level);
			int b = (int) m(grp.getClass(), "getExperience", 1).invoke(grp, level + 1);
			if (b > a) xp = Math.max(0, Math.min(1, (exp - a) / (float) (b - a)));
		} catch (Throwable ignored) {
		}
		UUID uuid = (UUID) call(p, "getUuid");
		String[] types = new String[2];
		try {
			Object t1 = call(p, "getPrimaryType");
			if (t1 != null) types[0] = String.valueOf(call(t1, "getName"));
			Object t2 = call(p, "getSecondaryType");
			if (t2 != null) types[1] = String.valueOf(call(t2, "getName"));
		} catch (Throwable ignored) {
		}
		return new Mon(p, uuid, name, level, hp, max, fainted, gender, held, ball, status, xp, where(p, uuid), types);
	}

	/**
	 * Where the Pokemon is: "out" (sent out), "shoulder" (on the player's shoulder) or null (in its ball). Cobblemon's
	 * own state of the Pokemon, and for the shoulder also the player's shoulder data (Pokemon UUID).
	 */
	static String where(Object p, UUID uuid) {
		String st = "";
		try {
			Object s = call(p, "getState");
			if (s != null) st = s.getClass().getSimpleName();
		} catch (Throwable ignored) {
		}
		if (st.equals("ShoulderedState") || onShoulder(uuid)) return "shoulder";
		if (st.equals("SentOutState")) return "out";
		return null;
	}

	static boolean onShoulder(UUID uuid) {
		var pl = net.minecraft.client.MinecraftClient.getInstance().player;
		if (pl == null || uuid == null) return false;
		for (net.minecraft.nbt.NbtCompound n : new net.minecraft.nbt.NbtCompound[] {pl.getShoulderEntityLeft(), pl.getShoulderEntityRight()}) {
			if (n == null || n.isEmpty()) continue;
			net.minecraft.nbt.NbtCompound pk = n.getCompound("Pokemon");
			if (pk.containsUuid("UUID") && uuid.equals(pk.getUuid("UUID"))) return true;
		}
		return false;
	}

	/** Cobblemon's setting for portrait animations: 0 never, 1 selected only, 2 always */
	public static int animationMode() {
		try {
			Object cob = Class.forName("com.cobblemon.mod.common.Cobblemon").getField("INSTANCE").get(null);
			Object cfg = call(cob, "getConfig");
			String n = ((Enum<?>) call(cfg, "getPartyPortraitAnimations")).name();
			return n.startsWith("NEVER") ? 0 : n.startsWith("ALWAYS") ? 2 : 1;
		} catch (Throwable t) {
			return 1;
		}
	}

	/**
	 * Cobblemon's party portrait, exactly as its party HUD draws it: the 21 x 21 box starts at the matrix origin.
	 * (Cobblemon clips it with a scissor box; the caller does that.)
	 */
	public static void portrait(MatrixStack ms, Mon mon, float partialTicks) {
		// 2.12.3: the HUD Designer's sample party has no Pokemon; asking it for one threw, and that error switched the
		// whole party HUD off until the game was restarted (Cobblemon's own list came back)
		if (mon == null || mon.pokemon() == null) return;
		try {
			Object p = mon.pokemon();
			Object species = call(p, "getSpecies");
			Identifier id = (Identifier) call(species, "getResourceIdentifier");
			float baseScale = (float) call(call(p, "getForm"), "getBaseScale");
			Object state = states.get(mon.uuid());
			if (state == null) {
				state = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.FloatingState").getConstructor().newInstance();
				states.put(mon.uuid(), state);
				if (states.size() > 32) states.clear();
			}
			call(state, "setCurrentAspects", (Set<?>) call(p, "getAspects"));
			ms.push();
			try {
				ms.translate(10.5 - 1, -12, 0);
				// same arguments and default mask as Cobblemon's PartyOverlay
				statik("com.cobblemon.mod.common.api.gui.GuiUtilsKt", "drawPosablePortrait$default",
					id, ms, 0f, baseScale, false, state, partialTicks, 0f, 0f, 0f, 0f, 0f, false, 0f, 0f, 0f, 0f, 126868, null);
			} finally {
				ms.pop();
			}
		} catch (Throwable t) {
			fail(t);
		}
	}

	/** Cobblemon's portrait of any Pokemon (battle tiles): species id, base scale and its posable state. */
	public static void portraitOf(MatrixStack ms, Identifier id, float baseScale, Object state, float partialTicks) {
		try {
			ms.push();
			try {
				ms.translate(10.5 - 1, -12, 0);
				statik("com.cobblemon.mod.common.api.gui.GuiUtilsKt", "drawPosablePortrait$default",
					id, ms, 0f, baseScale, false, state, partialTicks, 0f, 0f, 0f, 0f, 0f, false, 0f, 0f, 0f, 0f, 126868, null);
			} finally {
				ms.pop();
			}
		} catch (Throwable t) {
			fail(t);
		}
	}

	static void fail(Throwable t) {
		if (!broken) {
			broken = true;
			System.err.println("[PoxHotbar] Cobblemon party HUD switched off: " + t);
		}
	}
}

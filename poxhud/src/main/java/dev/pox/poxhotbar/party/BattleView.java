package dev.pox.poxhotbar.party;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reads Cobblemon's battle on the client (reflection, like {@link Cobble}): both sides' Pokemon on the field, the
 * battle messages and the details shown on mouse-over. Everything fails soft: null / empty lists.
 */
public final class BattleView {
	private BattleView() {}

	/** one Pokemon on the field */
	public record Card(Object active, Object bp, boolean own, UUID uuid, Text name, int level, String gender,
					   float hp, float max, boolean flat, String status, String[] types, Identifier species,
					   float baseScale, Object state) {
		public float fraction() {
			return flat ? (max <= 0 ? 0 : hp / max) : hp;
		}
	}

	/** one line of the mouse-over panel */
	public record Info(String title, Text name, int level, String[] types, String form, String ability,
					   float hp, float max, boolean flat, List<String[]> moves, String speed, ItemStack held,
					   List<String> changes, String status) {}

	public static Object battle() {
		if (!Cobble.usable()) return null;
		try {
			return Cobble.call(Cobble.client(), "getBattle");
		} catch (Throwable t) {
			return null;
		}
	}

	/** the side the player is on (else side 1) */
	static Object mySide(Object battle) throws Exception {
		UUID me = MinecraftClient.getInstance().player == null ? null : MinecraftClient.getInstance().player.getUuid();
		Object s1 = Cobble.call(battle, "getSide1"), s2 = Cobble.call(battle, "getSide2");
		for (Object a : (List<?>) Cobble.call(s2, "getActors")) if (me != null && me.equals(Cobble.call(a, "getUuid"))) return s2;
		return s1;
	}

	public static List<Card> cards(Object battle, boolean own) {
		List<Card> out = new ArrayList<>();
		if (battle == null) return out;
		try {
			Object mine = mySide(battle);
			Object side = own ? mine : (mine == Cobble.call(battle, "getSide1") ? Cobble.call(battle, "getSide2") : Cobble.call(battle, "getSide1"));
			for (Object active : (Iterable<?>) Cobble.call(side, "getActiveClientBattlePokemon")) {
				Object bp = Cobble.call(active, "getBattlePokemon");
				if (bp == null) continue;
				out.add(card(active, bp, own));
			}
		} catch (Throwable t) {
			Cobble.fail(t);
		}
		return out;
	}

	static Card card(Object active, Object bp, boolean own) throws Exception {
		Text name = (Text) Cobble.call(bp, "getDisplayName");
		int level = (int) Cobble.call(bp, "getLevel");
		Object g = Cobble.call(bp, "getGender");
		float hp = (float) Cobble.call(bp, "getHpValue"), max = (float) Cobble.call(bp, "getMaxHp");
		boolean flat = (boolean) Cobble.call(bp, "isHpFlat");
		Object st = Cobble.call(bp, "getStatus");
		String status = st == null ? null : String.valueOf(Cobble.call(st, "getShowdownName"));
		Object species = Cobble.call(bp, "getSpecies");
		String[] types = types(species);
		Identifier id = (Identifier) Cobble.call(species, "getResourceIdentifier");
		float scale = (float) Cobble.call(species, "getBaseScale");
		return new Card(active, bp, own, (UUID) Cobble.call(bp, "getUuid"), name, level, g == null ? null : ((Enum<?>) g).name(),
			hp, max, flat, status, types, id, scale, Cobble.call(bp, "getState"));
	}

	static String[] types(Object speciesOrForm) {
		String[] t = new String[2];
		try {
			Object a = Cobble.call(speciesOrForm, "getPrimaryType");
			if (a != null) t[0] = String.valueOf(Cobble.call(a, "getName"));
			Object b = Cobble.call(speciesOrForm, "getSecondaryType");
			if (b != null) t[1] = String.valueOf(Cobble.call(b, "getName"));
		} catch (Throwable ignored) {
		}
		return t;
	}

	/** "Wild" or the name of the trainer / player on the other side */
	public static String foeName(Object battle) {
		try {
			Object mine = mySide(battle);
			Object side = mine == Cobble.call(battle, "getSide1") ? Cobble.call(battle, "getSide2") : Cobble.call(battle, "getSide1");
			for (Object a : (List<?>) Cobble.call(side, "getActors")) {
				String type = String.valueOf(Cobble.call(a, "getType"));
				if (type.equals("WILD")) return "Wild";
				return ((Text) Cobble.call(a, "getDisplayName")).getString();
			}
		} catch (Throwable ignored) {
		}
		return "";
	}

	private static Field messagesField;

	/** every battle message so far (Cobblemon keeps them wrapped as lines) */
	@SuppressWarnings("unchecked")
	public static List<OrderedText> messages(Object battle) {
		if (battle == null) return Collections.emptyList();
		try {
			Object q = Cobble.call(battle, "getMessages");
			if (messagesField == null) {
				messagesField = q.getClass().getDeclaredField("messages");
				messagesField.setAccessible(true);
			}
			return (List<OrderedText>) messagesField.get(q);
		} catch (Throwable t) {
			return Collections.emptyList();
		}
	}

	static Object stat(String name) {
		try {
			return Class.forName("com.cobblemon.mod.common.api.pokemon.stats.Stats").getField(name).get(null);
		} catch (Throwable t) {
			return null;
		}
	}

	static String tr(Object keyOrText) {
		if (keyOrText == null) return "?";
		if (keyOrText instanceof Text t) return t.getString();
		return Text.translatable(String.valueOf(keyOrText)).getString();
	}

	static String cap(String s) {
		return s == null || s.isEmpty() ? "" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	/** the player's own Pokemon object (party) with this id, or null */
	static Object ownPokemon(UUID uuid) {
		try {
			List<Object> slots = dev.pox.poxhotbar.core.PoxParty.slots();
			if (slots == null) return null;
			for (Object p : slots) if (p != null && uuid.equals(Cobble.call(p, "getUuid"))) return p;
		} catch (Throwable ignored) {
		}
		return null;
	}

	/** details of an own Pokemon (party object) */
	public static Info info(Object p, String status) {
		try {
			Cobble.Mon mon = Cobble.read(p);
			Object form = Cobble.call(p, "getForm");
			String formName = String.valueOf(Cobble.call(form, "getName"));
			Object ab = Cobble.call(p, "getAbility");
			String ability = ab == null ? "?" : tr(Cobble.call(ab, "getDisplayName"));
			List<String[]> moves = new ArrayList<>();
			Object set = Cobble.call(p, "getMoveSet");
			for (Object mv : (Iterable<?>) Cobble.call(set, "getMoves")) {
				if (mv == null) continue;
				String n = tr(Cobble.call(mv, "getDisplayName"));
				String pp = Cobble.call(mv, "getCurrentPp") + "/" + Cobble.call(mv, "getMaxPp");
				String type = String.valueOf(Cobble.call(Cobble.call(mv, "getType"), "getName"));
				moves.add(new String[] {n, pp, type});
			}
			String speed = "?";
			Object sp = stat("SPEED");
			if (sp != null) speed = String.valueOf(Cobble.call(p, "getStat", sp));
			return new Info(null, mon.name(), mon.level(), types(form), cap(formName), ability, mon.hp(), mon.maxHp(), true,
				moves, speed, mon.held(), List.of(), status != null ? status : mon.status());
		} catch (Throwable t) {
			return null;
		}
	}

	/** details of a Pokemon on the field: own ones from the party, others from what the battle shows */
	public static Info info(Card c) {
		if (c.own()) {
			Object p = ownPokemon(c.uuid());
			if (p != null) return info(p, c.status());
		}
		try {
			Object species = Cobble.call(c.bp(), "getSpecies");
			String speed = "?";
			Object sp = stat("SPEED");
			Object base = Cobble.call(species, "getBaseStats");
			if (sp != null && base instanceof Map<?, ?> m && m.get(sp) != null) speed = "base " + m.get(sp);
			List<String> changes = new ArrayList<>();
			Object ch = Cobble.call(c.bp(), "getStatChanges");
			if (ch instanceof Map<?, ?> m) for (var e : m.entrySet()) {
				int v = ((Number) e.getValue()).intValue();
				if (v == 0) continue;
				String sn = String.valueOf(Cobble.call(e.getKey(), "getShowdownId"));
				changes.add(sn.toUpperCase() + " " + (v > 0 ? "+" + v : String.valueOf(v)));
			}
			return new Info(null, c.name(), c.level(), c.types(), tr(Cobble.call(species, "getTranslatedName")), "?",
				c.hp(), c.max(), c.flat(), List.of(), speed, ItemStack.EMPTY, changes, c.status());
		} catch (Throwable t) {
			return null;
		}
	}
}

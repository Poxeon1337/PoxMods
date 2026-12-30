package dev.pox.poxmon.cobble;

import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * A read-only snapshot of one of the player's Pokemon (party or PC), read from Cobblemon's client object by
 * reflection. Everything here is what Cobblemon itself sent to this client.
 */
public final class Mon {
	public UUID uuid;
	public String speciesId = "";   // "cobblemon:eevee"
	public String speciesName = ""; // "Eevee"
	public String name = "";        // nickname or species name
	public int level;
	/** 'M', 'F' or 'N' (genderless). */
	public char gender = 'N';
	public boolean shiny;
	public String nature = "";      // "Quiet"
	public String mintedNature = ""; // "" when not minted
	public String ability = "";     // shown name
	public String abilityId = "";   // "anticipation"
	public boolean hiddenAbility;
	public final int[] ivs = new int[6];
	public final int[] evs = new int[6];
	public float scale = 1f;
	public Set<String> aspects = new TreeSet<>();
	public String tera = "";
	/**
	 * 1.32.0 (owner 2026-12-30: "in the PC the abilities and Bonds are not shown; what else is missing?"): what the
	 * ability does, friendship (-1 unknown), Cobblemon's marks (names; the shown one apart) and the original trainer.
	 */
	public String abilityDesc = "";
	public int friendship = -1;
	public final List<String> gameMarks = new ArrayList<>();
	public String shownMark = "", trainer = "";
	public String heldItem = "";
	public String ball = "";
	public final List<String> types = new ArrayList<>();
	/** Box (0-based) and slot (0-based) in the PC; -1 for party members. */
	public int box = -1, slot = -1;
	public Object raw;
	/** false when the IVs were not shown (server daycare items without an IV line). */
	public boolean ivsKnown = true;
	/** Current moves (up to four). */
	public final List<MoveInfo> moves = new ArrayList<>();

	public record MoveInfo(String name, String type, String category, int power, int accuracy, int pp, int maxPp) {}

	public SpeciesData.Info info() {
		return SpeciesData.get(speciesId);
	}

	public int ivTotal() {
		int s = 0;
		for (int v : ivs) s += v;
		return s;
	}

	public int ivPercent() {
		return Math.round(ivTotal() * 100f / 186f);
	}

	public int evTotal() {
		int s = 0;
		for (int v : evs) s += v;
		return s;
	}

	public int perfectCount() {
		int n = 0;
		for (int v : ivs) if (v == 31) n++;
		return n;
	}

	/** The nature that counts for stats (minted one if any). */
	public String effectiveNature() {
		return mintedNature.isEmpty() ? nature : mintedNature;
	}

	/** Skins / variants: the aspects that are not gender / shiny markers and not part of the form (1.25.1). */
	public List<String> skins() {
		List<String> l = new ArrayList<>();
		Set<String> formAspects = form().aspects();
		for (String a : aspects) {
			String s = a.toLowerCase(Locale.ROOT);
			if (s.equals("male") || s.equals("female") || s.equals("shiny") || s.equals("genderless")) continue;
			if (formAspects.contains(s)) continue;
			l.add(a);
		}
		return l;
	}

	private Forms.Form form;

	/** The form (Delta, Alola ...; {@link Forms.Form#plain()} for the plain one), see {@link Forms}. */
	public Forms.Form form() {
		if (form == null) form = Forms.of(speciesId, aspects);
		return form;
	}

	/** Neutered on servers that mark it as an aspect (no such state in plain Cobblemon). */
	public boolean neutered() {
		for (String a : aspects) if (a.toLowerCase(Locale.ROOT).contains("neuter")) return true;
		return false;
	}

	public String where() {
		return box < 0 ? "Party" : "Box " + (box + 1) + " / " + (slot + 1);
	}

	public String genderMark() {
		return gender == 'M' ? "♂" : gender == 'F' ? "♀" : "";
	}

	// ------------------------------------------------------------------ reading

	private static Object[] statKeys;

	public static Object[] statKeys() {
		if (statKeys == null) {
			String c = "com.cobblemon.mod.common.api.pokemon.stats.Stats";
			statKeys = new Object[] {R.staticField(c, "HP"), R.staticField(c, "ATTACK"), R.staticField(c, "DEFENCE"),
				R.staticField(c, "SPECIAL_ATTACK"), R.staticField(c, "SPECIAL_DEFENCE"), R.staticField(c, "SPEED")};
		}
		return statKeys;
	}

	/** Reads a Cobblemon Pokemon object; null if it is not one or reading fails. */
	public static Mon of(Object p) {
		if (p == null) return null;
		try {
			Mon m = new Mon();
			m.raw = p;
			m.uuid = (UUID) R.call(p, "getUuid");
			Object species = R.call(p, "getSpecies");
			m.speciesId = R.str(R.call(species, "getResourceIdentifier"));
			m.speciesName = R.str(R.call(species, "getTranslatedName"));
			if (m.speciesName.isEmpty()) m.speciesName = R.str(R.call(species, "getName"));
			Object nick = R.call(p, "getNickname");
			m.name = nick == null ? m.speciesName : R.str(nick);
			m.level = R.i(R.call(p, "getLevel"), 0);
			String g = R.str(R.call(p, "getGender"));
			m.gender = g.startsWith("MALE") ? 'M' : g.startsWith("FEMALE") ? 'F' : 'N';
			m.shiny = R.b(R.call(p, "getShiny"));
			m.nature = natureName(R.call(p, "getNature"));
			Object minted = R.call(p, "getMintedNature");
			m.mintedNature = minted == null ? "" : natureName(minted);
			Object ab = R.call(p, "getAbility");
			m.abilityId = R.str(R.call(ab, "getName"));
			String key = R.str(R.call(ab, "getDisplayName"));
			m.ability = key.isEmpty() ? m.abilityId : Text.translatable(key).getString();
			m.hiddenAbility = SpeciesData.isHidden(m.info(), m.abilityId);
			String dk = R.str(R.call(ab, "getDescription"));
			if (!dk.isEmpty() && net.minecraft.client.resource.language.I18n.hasTranslation(dk)) m.abilityDesc = Text.translatable(dk).getString();
			m.friendship = R.i(R.call(p, "getFriendship"), -1);
			if (R.call(p, "getMarks") instanceof Iterable<?> mk) m.gameMarks.addAll(Gts.markNames(mk));
			Object am = R.call(p, "getActiveMark");
			if (am != null) m.shownMark = Gts.markName(am);
			m.trainer = R.str(R.call(p, "getOriginalTrainerName"));
			Object[] keys = statKeys();
			Object ivs = R.call(p, "getIvs"), evs = R.call(p, "getEvs");
			for (int i = 0; i < 6; i++) {
				m.ivs[i] = R.i(R.call(ivs, "get", keys[i]), 0);
				m.evs[i] = R.i(R.call(evs, "get", keys[i]), 0);
			}
			m.scale = R.f(R.call(p, "getScaleModifier"), 1f);
			Object asp = R.call(p, "getAspects");
			if (asp instanceof Iterable<?> it) for (Object a : it) m.aspects.add(String.valueOf(a));
			Object tera = R.call(p, "getTeraType");
			m.tera = Dex.typeLabel(R.str(R.call(tera, "getName")));
			Object held = R.call(p, "heldItemNoCopy$common");
			if (held == null) held = R.call(p, "heldItem");
			if (held instanceof ItemStack st && !st.isEmpty()) m.heldItem = st.getName().getString();
			Object ball = R.call(p, "getCaughtBall");
			String bn = R.str(R.call(ball, "getName"));
			m.ball = bn.isEmpty() ? "" : Text.translatable("item." + bn.replace(':', '.')).getString();
			Object ms = R.call(R.call(p, "getMoveSet"), "getMoves");
			if (ms instanceof Iterable<?> it) for (Object mv : it) {
				Object t = R.call(mv, "getTemplate");
				if (t == null) continue;
				m.moves.add(new MoveInfo(R.str(R.call(t, "getDisplayName")), R.str(R.call(R.call(t, "getElementalType"), "getName")),
					R.str(R.call(R.call(t, "getDamageCategory"), "getName")), Math.round(R.f(R.call(t, "getPower"), 0)),
					Math.round(R.f(R.call(t, "getAccuracy"), 0)), R.i(R.call(mv, "getCurrentPp"), -1), R.i(R.call(mv, "getMaxPp"), -1)));
			}
			Object types = R.call(p, "getTypes");
			if (types instanceof Iterable<?> it) for (Object t : it) m.types.add(R.str(R.call(t, "getName")));
			return m;
		} catch (Throwable t) {
			R.warn("Pokemon " + t);
			return null;
		}
	}

	private static String natureName(Object nature) {
		if (nature == null) return "";
		return Dex.natureLabel(R.str(R.call(nature, "getName")));
	}
}

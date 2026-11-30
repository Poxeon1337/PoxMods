package dev.pox.poxbattle.data;

import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.render.Models;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;

import java.lang.reflect.Method;
import java.util.*;

/**
 * Reads the player's own Cobblemon party (the one the game shows in its party list) into a team: Pokemon and form,
 * level, nature, ability, held item, moves, IVs, EVs, shiny, gender, Tera type and skin. Only what Cobblemon keeps on
 * the client about the player's own Pokemon is read, through reflection (no hard dependency on its classes).
 */
public final class PartyImport {
	private PartyImport() {}

	public record Result(List<TeamSet> team, List<String> notes) {}

	private static Object call(Object o, String m) throws Exception {
		Method x = o.getClass().getMethod(m);
		return x.invoke(o);
	}

	/** The party as a team; notes say what could not be matched. Empty team when there is no party (not in a world). */
	public static Result read() {
		List<TeamSet> team = new ArrayList<>();
		List<String> notes = new ArrayList<>();
		Data d = Data.get();
		try {
			ClassLoader cl = PartyImport.class.getClassLoader();
			Object client = Class.forName("com.cobblemon.mod.common.client.CobblemonClient", false, cl).getField("INSTANCE").get(null);
			Object party = call(call(client, "getStorage"), "getParty");
			Class<?> stats = Class.forName("com.cobblemon.mod.common.api.pokemon.stats.Stats", false, cl);
			Class<?> stat = Class.forName("com.cobblemon.mod.common.api.pokemon.stats.Stat", false, cl);
			String[] order = {"HP", "ATTACK", "DEFENCE", "SPECIAL_ATTACK", "SPECIAL_DEFENCE", "SPEED"};
			for (Object p : (List<?>) call(party, "getSlots")) {
				if (p == null) continue;
				TeamSet s = new TeamSet();
				Object form = call(p, "getForm"), species = call(p, "getSpecies");
				String speciesName = String.valueOf(call(species, "getName"));
				Data.Species sp = d.speciesById.get(Data.toId(String.valueOf(call(form, "showdownId"))));
				if (sp == null) sp = d.speciesById.get(Data.toId(speciesName + String.valueOf(call(form, "getName"))));
				if (sp == null) sp = d.speciesById.get(Data.toId(String.valueOf(call(species, "showdownId"))));
				if (sp == null) { notes.add(speciesName + ": not in the battle data, left out"); continue; }
				s.species = sp.name();
				s.level = (Integer) call(p, "getLevel");
				s.shiny = (Boolean) call(p, "getShiny");
				String nat = String.valueOf(call(call(p, "getNature"), "getName")).replaceFirst("^.*:", "");
				if (!nat.isEmpty()) s.nature = Character.toUpperCase(nat.charAt(0)) + nat.substring(1);
				Data.Named ab = d.abilityById.get(Data.toId(String.valueOf(call(call(p, "getAbility"), "getName"))));
				if (ab != null) s.ability = ab.name();
				else notes.add(s.species + ": ability not in the battle data");
				for (Object mv : (List<?>) call(call(p, "getMoveSet"), "getMoves")) {
					if (mv == null) continue;
					Data.Move m = d.moveById.get(Data.toId(String.valueOf(call(mv, "getName"))));
					if (m != null) s.moves.add(m.name());
					else notes.add(s.species + ": move " + call(mv, "getName") + " not in the battle data");
				}
				Object ivs = call(p, "getIvs"), evs = call(p, "getEvs");
				Method get = ivs.getClass().getMethod("getOrDefault", stat);
				Method getE = evs.getClass().getMethod("getOrDefault", stat);
				for (int i = 0; i < 6; i++) {
					Object st = stats.getField(order[i]).get(null);
					s.ivs[i] = (Integer) get.invoke(ivs, st);
					s.evs[i] = (Integer) getE.invoke(evs, st);
				}
				ItemStack held = (ItemStack) call(p, "heldItem");
				if (held != null && !held.isEmpty()) {
					String path = Registries.ITEM.getId(held.getItem()).getPath();
					Data.Named it = d.itemById.get(Data.toId(path));
					if (it != null) s.item = it.name();
					else notes.add(s.species + ": item " + path + " not in the battle data");
				}
				String gender = String.valueOf(call(p, "getGender"));
				s.gender = gender.equals("MALE") ? "M" : gender.equals("FEMALE") ? "F" : "";
				try {
					String tera = String.valueOf(call(call(p, "getTeraType"), "getName"));
					if (!tera.isEmpty()) s.teraType = Character.toUpperCase(tera.charAt(0)) + tera.substring(1).toLowerCase(Locale.ROOT);
				} catch (Throwable ignored) {}
				// the skin: an aspect of the Pokemon that is one of the looks its model has
				try {
					Set<?> aspects = (Set<?>) call(p, "getAspects");
					for (String skin : Models.skins(s.species)) if (aspects.contains(skin)) s.skin = skin;
				} catch (Throwable ignored) {}
				team.add(s);
			}
		} catch (Throwable t) {
			PoxBattle.LOG.warn("PoxBattle: party not readable ({})", t.toString());
			notes.add("The party could not be read (" + t.getClass().getSimpleName() + ")");
		}
		return new Result(team, notes);
	}
}

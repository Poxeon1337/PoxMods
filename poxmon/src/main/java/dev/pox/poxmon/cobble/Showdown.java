package dev.pox.poxmon.cobble;

import java.util.ArrayList;
import java.util.List;

/**
 * A Pokemon as Showdown text (owner 2026-12-03), to paste into PoxBattle's team builder or Pokemon Showdown:
 * <pre>
 * Benny (Eevee) (M) @ Leftovers
 * Ability: Adaptability
 * Level: 50
 * Shiny: Yes
 * Tera Type: Normal
 * EVs: 252 Atk / 4 SpD / 252 Spe
 * Jolly Nature
 * IVs: 0 SpA
 * - Quick Attack
 * </pre>
 */
public final class Showdown {
	private Showdown() {}

	static final String[] STATS = {"HP", "Atk", "Def", "SpA", "SpD", "Spe"};

	public static String of(Mon m) {
		StringBuilder b = new StringBuilder();
		String species = m.speciesName.isEmpty() ? m.name : m.speciesName;
		if (!m.name.isEmpty() && !m.name.equalsIgnoreCase(species)) b.append(m.name).append(" (").append(species).append(")");
		else b.append(species);
		if (m.gender == 'M' || m.gender == 'F') b.append(" (").append(m.gender).append(")");
		if (!m.heldItem.isEmpty()) b.append(" @ ").append(m.heldItem);
		b.append('\n');
		if (!m.ability.isEmpty()) b.append("Ability: ").append(m.ability).append('\n');
		if (m.level != 100) b.append("Level: ").append(m.level).append('\n');
		if (m.shiny) b.append("Shiny: Yes\n");
		if (!m.tera.isEmpty()) b.append("Tera Type: ").append(m.tera).append('\n');
		List<String> evs = new ArrayList<>(), ivs = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			if (m.evs[i] > 0) evs.add(m.evs[i] + " " + STATS[i]);
			if (m.ivsKnown && m.ivs[i] < 31) ivs.add(m.ivs[i] + " " + STATS[i]);
		}
		if (!evs.isEmpty()) b.append("EVs: ").append(String.join(" / ", evs)).append('\n');
		String nat = m.effectiveNature();
		if (!nat.isEmpty()) b.append(nat).append(" Nature\n");
		if (!ivs.isEmpty()) b.append("IVs: ").append(String.join(" / ", ivs)).append('\n');
		for (Mon.MoveInfo mv : m.moves) b.append("- ").append(mv.name()).append('\n');
		return b.toString();
	}

	public static String team(List<Mon> mons) {
		List<String> parts = new ArrayList<>();
		for (Mon m : mons) if (m != null) parts.add(of(m));
		return String.join("\n", parts);
	}
}

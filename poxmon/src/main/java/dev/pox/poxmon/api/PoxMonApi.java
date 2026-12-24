package dev.pox.poxmon.api;

import dev.pox.poxmon.pc.Marks;
import dev.pox.poxmon.pc.Teams;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What the player noted about his own Pokemon in PoxMon, for any other mod (since 1.29.0). Read only; call it on the
 * client thread and only when the mod "poxmon" is loaded (all types are plain Java, so it can also be called by name
 * without a dependency). Pokemon are named by their id ({@code Pokemon.getUuid()}).
 *
 * API rule: methods are only ever added, never removed or changed.
 */
public final class PoxMonApi {
	private PoxMonApi() {}

	/** 1 = PoxMon 1.29.0. */
	public static final int API_VERSION = 1;

	/** The names of the marks on this Pokemon in the order of the player's list, empty without one. */
	public static List<String> marks(UUID pokemon) {
		List<String> out = new ArrayList<>();
		for (Marks.Tag t : Marks.of(pokemon)) out.add(t.name);
		return out;
	}

	/** The names of the saved teams this Pokemon is in, empty when it is in none. */
	public static List<String> teams(UUID pokemon) {
		List<String> out = new ArrayList<>();
		for (Teams.Team t : Teams.containing(pokemon)) out.add(t.name);
		return out;
	}
}

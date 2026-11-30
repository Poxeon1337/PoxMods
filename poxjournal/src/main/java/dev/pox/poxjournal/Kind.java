package dev.pox.poxjournal;

/** Kinds of journal entries: name in filters, colour of the dot on the timeline (PoxUI category colours). */
public enum Kind {
	DEATH("Deaths", "Death", 0xFFF97316),
	FIND("Finds", "Find", 0xFF06B6D4),
	PLACE("Places", "Place", 0xFF22C55E),
	POKEMON("Pokémon", "Pokémon", 0xFFEAB308),
	BUILD("Builds", "Build", 0xFFA855F7),
	PICTURE("Pictures", "Picture", 0xFF6366F1),
	ADVANCEMENT("Advancements", "Advancement", 0xFF84CC16),
	NOTE("Notes", "Note", 0xFF9CA3AF);

	public final String plural, single;
	public final int color;

	Kind(String plural, String single, int color) {
		this.plural = plural;
		this.single = single;
		this.color = color;
	}

	public static Kind of(String name) {
		try {
			return valueOf(name);
		} catch (Exception e) {
			return NOTE;
		}
	}
}

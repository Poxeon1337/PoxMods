package dev.pox.poxjournal;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** One line in the journal. Saved as JSON in the world's journal file; kept until the player deletes it. */
public final class Entry {
	public long id;
	/** When it happened (ms). */
	public long time = System.currentTimeMillis();
	public String kind = Kind.NOTE.name();
	public String title = "";
	/** Second line: cause, biome, mod, ... (may be empty). */
	public String detail = "";
	/** Where (dimension id), null = no place. */
	public String dim;
	public int x, y, z;
	/** The player's own note. */
	public String note = "";
	public List<String> tags = new ArrayList<>();
	public boolean pinned;
	/** Written by the player (note, own project) - not made by the journal. */
	public boolean manual;
	/** Pictures: file name in the screenshots folder. */
	public String file;
	/** Builds: blocks placed so far. */
	public int blocks;
	/** Builds started by the player: still open (blocks placed nearby count into it). */
	public boolean open;
	/** Stickers stuck next to it (names from the sticker strip). */
	public List<String> stickers = new ArrayList<>();
	/** Ink of an own note ("" = blue, "black", "red", "green", "pencil"). */
	public String ink = "";
	/** Deaths: what was lost ("3 Diamond", ...), only when the world does not keep the inventory. */
	public List<String> lost = new ArrayList<>();

	/** Mod that reported it ("poxcore", "poxmap", ...), "" = the journal itself. */
	public String source = "";

	public Kind kind() {
		return Kind.of(kind);
	}

	public boolean hasPos() {
		return dim != null;
	}

	public LocalDateTime local() {
		return LocalDateTime.ofInstant(Instant.ofEpochMilli(time), ZoneId.systemDefault());
	}

	public LocalDate day() {
		return local().toLocalDate();
	}

	public String coords() {
		return x + " " + y + " " + z;
	}

	/** True when the search text is found in title, detail, note, tags, kind or place. */
	public boolean matches(String q) {
		if (q == null || q.isBlank()) return true;
		String s = q.toLowerCase(java.util.Locale.ROOT).trim();
		if (title.toLowerCase(java.util.Locale.ROOT).contains(s) || detail.toLowerCase(java.util.Locale.ROOT).contains(s)
			|| note.toLowerCase(java.util.Locale.ROOT).contains(s) || kind().plural.toLowerCase(java.util.Locale.ROOT).contains(s))
			return true;
		for (String t : tags) if (t.toLowerCase(java.util.Locale.ROOT).contains(s)) return true;
		return hasPos() && (Names.dimension(dim).toLowerCase(java.util.Locale.ROOT).contains(s) || coords().contains(s));
	}
}

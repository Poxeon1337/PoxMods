package dev.pox.poxmon.pc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.PcStore.Pos;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Teams in the PC (1.21.0, owner 2026-12-21): as many as you like, six places each. A team keeps its Pokemon by their
 * id, so a new held item, nature mint or level changes nothing (no need to add them again). A Pokemon that is gone
 * (released, traded, in another PC) stays in its place, drawn grey with a red bar; its last-seen details say what it
 * was. Kept in config/poxmon/teams.json.
 */
public final class Teams {
	private Teams() {}

	public static final int SIZE = 6;

	/** What a member looked like the last time the PC showed it. */
	public static final class Seen {
		public String name = "", species = "", item = "", ability = "", where = "", date = "";
		public int level;

		boolean same(Seen o) {
			return o != null && level == o.level && name.equals(o.name) && species.equals(o.species) && item.equals(o.item)
				&& ability.equals(o.ability) && where.equals(o.where);
		}
	}

	public static final class Team {
		public String id = "";
		public String name = "";
		public int color = 0xFF3B82F6;
		/** Six places, "" when empty. */
		public List<String> members = new ArrayList<>();
		public Map<String, Seen> seen = new LinkedHashMap<>();

		public UUID member(int i) {
			String s = i >= 0 && i < members.size() ? members.get(i) : "";
			try {
				return s == null || s.isEmpty() ? null : UUID.fromString(s);
			} catch (IllegalArgumentException e) {
				return null;
			}
		}

		public int filled() {
			int n = 0;
			for (int i = 0; i < SIZE; i++) if (member(i) != null) n++;
			return n;
		}

		void normalize() {
			if (members == null) members = new ArrayList<>();
			while (members.size() < SIZE) members.add("");
			while (members.size() > SIZE) members.remove(members.size() - 1);
			for (int i = 0; i < SIZE; i++) if (members.get(i) == null) members.set(i, "");
			if (seen == null) seen = new LinkedHashMap<>();
			if (name == null) name = "Team";
		}
	}

	static final class Data {
		int version = 1;
		List<Team> teams = new ArrayList<>();
		String current = "";
	}

	private static Data data;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("poxmon").resolve("teams.json");
	}

	private static Data data() {
		if (data == null) {
			data = new Data();
			try {
				if (Files.exists(file())) {
					Data d = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8), Data.class);
					if (d != null) data = d;
				}
			} catch (Exception e) {
				dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: teams not read: {}", e.toString());
			}
			if (data.teams == null) data.teams = new ArrayList<>();
			data.teams.removeIf(Objects::isNull);
			for (Team t : data.teams) t.normalize();
		}
		return data;
	}

	public static void save() {
		try {
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(data()), StandardCharsets.UTF_8);
		} catch (Exception e) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon: teams not saved: {}", e.toString());
		}
	}

	/** For the bench: forget what is loaded. */
	public static void reload() {
		data = null;
	}

	public static List<Team> all() {
		return data().teams;
	}

	public static Team get(String id) {
		for (Team t : data().teams) if (t.id.equals(id)) return t;
		return null;
	}

	/** The team the Team button shows (the last one picked), or null. */
	public static Team current() {
		Team t = get(data().current);
		if (t == null && !data().teams.isEmpty()) t = data().teams.get(0);
		return t;
	}

	public static void select(Team t) {
		data().current = t == null ? "" : t.id;
		save();
	}

	public static Team add(String name, int color, List<UUID> members) {
		Team t = new Team();
		t.id = UUID.randomUUID().toString().substring(0, 8);
		t.name = name == null || name.isBlank() ? "Team " + (data().teams.size() + 1) : name.strip();
		t.color = color;
		for (int i = 0; i < SIZE; i++) t.members.add(members != null && i < members.size() && members.get(i) != null ? members.get(i).toString() : "");
		t.normalize();
		data().teams.add(t);
		data().current = t.id;
		save();
		return t;
	}

	public static void delete(Team t) {
		delete(List.of(t));
	}

	/** Deletes several teams, saved once. */
	public static void delete(java.util.Collection<Team> ts) {
		for (Team t : ts) {
			data().teams.remove(t);
			if (data().current.equals(t.id)) data().current = "";
		}
		save();
	}

	public static boolean nameTaken(String name, Team except) {
		for (Team t : data().teams) if (t != except && t.name.equalsIgnoreCase(name.strip())) return true;
		return false;
	}

	/** Puts a Pokemon into a place (it leaves any other place of this team). */
	public static void put(Team t, int slot, UUID u) {
		if (t == null || slot < 0 || slot >= SIZE) return;
		String s = u == null ? "" : u.toString();
		if (!s.isEmpty()) for (int i = 0; i < SIZE; i++) if (t.members.get(i).equals(s)) t.members.set(i, "");
		String old = t.members.get(slot);
		t.members.set(slot, s);
		if (!old.isEmpty() && !t.members.contains(old)) t.seen.remove(old);
		save();
	}

	/** First empty place of a team, or -1. */
	public static int freeSlot(Team t) {
		for (int i = 0; i < SIZE; i++) if (t.member(i) == null) return i;
		return -1;
	}

	public static List<Team> containing(UUID u) {
		List<Team> l = new ArrayList<>();
		if (u == null) return l;
		String s = u.toString();
		for (Team t : data().teams) if (t.members.contains(s)) l.add(t);
		return l;
	}

	/** Keeps the last-seen details of every member that is in the PC right now (saved only when something changed). */
	public static void remember(Map<UUID, Pos> where, java.util.function.Function<Pos, Mon> monAt) {
		boolean changed = false;
		String today = LocalDate.now().toString();
		for (Team t : data().teams) for (int i = 0; i < SIZE; i++) {
			UUID u = t.member(i);
			Pos p = u == null ? null : where.get(u);
			if (p == null) continue;
			Mon m = monAt.apply(p);
			if (m == null) continue;
			Seen s = new Seen();
			s.name = m.name;
			s.species = m.speciesName;
			s.level = m.level;
			s.item = m.heldItem;
			s.ability = m.ability;
			s.where = p.party() ? "Party" : "Box " + (p.box() + 1);
			Seen old = t.seen.get(u.toString());
			if (s.same(old)) continue;
			s.date = today;
			t.seen.put(u.toString(), s);
			changed = true;
		}
		if (changed) save();
	}

	// ------------------------------------------------------------------ Showdown text

	/**
	 * Finds Pokemon for a Showdown team text: per block the species (and nickname, item, ability, nature, level when
	 * given) is matched against the PC; the closest one that is not taken yet wins. Places stay empty when nothing fits.
	 */
	public static List<UUID> fromShowdown(String text, List<Mon> all) {
		List<UUID> out = new ArrayList<>();
		List<UUID> used = new ArrayList<>();
		for (String block : text.replace("\r", "").split("\n\\s*\n")) {
			String[] lines = block.strip().split("\n");
			if (lines.length == 0 || lines[0].isBlank()) continue;
			String head = lines[0].strip(), item = "", ability = "", nature = "", nick = "", species;
			int at = head.lastIndexOf(" @ ");
			if (at >= 0) {
				item = head.substring(at + 3).strip();
				head = head.substring(0, at).strip();
			}
			head = head.replaceAll("\\((M|F)\\)\\s*$", "").strip();
			int open = head.lastIndexOf('('), close = head.lastIndexOf(')');
			if (open > 0 && close > open) {
				nick = head.substring(0, open).strip();
				species = head.substring(open + 1, close).strip();
			} else species = head;
			int level = -1;
			for (String l : lines) {
				String s = l.strip();
				if (s.startsWith("Ability:")) ability = s.substring(8).strip();
				else if (s.endsWith(" Nature")) nature = s.substring(0, s.length() - 7).strip();
				else if (s.startsWith("Level:")) try {
					level = Integer.parseInt(s.substring(6).strip());
				} catch (NumberFormatException ignored) {}
			}
			Mon best = null;
			int bestScore = -1;
			for (Mon m : all) {
				if (m.uuid == null || used.contains(m.uuid)) continue;
				if (!key(m.speciesName).equals(key(species)) && !key(m.speciesName).startsWith(key(species.split("-")[0]))) continue;
				int sc = key(m.speciesName).equals(key(species)) ? 4 : 1;
				if (!nick.isEmpty() && m.name.equalsIgnoreCase(nick)) sc += 8;
				if (!item.isEmpty() && key(m.heldItem).equals(key(item))) sc += 3;
				if (!ability.isEmpty() && key(m.ability).equals(key(ability))) sc += 2;
				if (!nature.isEmpty() && key(m.effectiveNature()).equals(key(nature))) sc += 2;
				if (level > 0 && m.level == level) sc += 1;
				if (sc > bestScore) {
					bestScore = sc;
					best = m;
				}
			}
			out.add(best == null ? null : best.uuid);
			if (best != null) used.add(best.uuid);
			if (out.size() == SIZE) break;
		}
		return out;
	}

	private static String key(String s) {
		return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
	}
}

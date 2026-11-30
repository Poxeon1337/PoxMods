package dev.pox.poxbattle.data;

import dev.pox.poxbattle.PoxBattle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/** The player's saved teams: config/poxbattle/teams/&lt;name&gt;.txt in Showdown's team text (paste-compatible). */
public final class Teams {
	private Teams() {}

	public static Path dir() { return PoxBattle.dir().resolve("teams"); }

	public static List<String> names() {
		try {
			Files.createDirectories(dir());
			try (Stream<Path> s = Files.list(dir())) {
				return s.filter(p -> p.toString().endsWith(".txt"))
					.map(p -> p.getFileName().toString().replaceAll("\\.txt$", ""))
					.sorted(String.CASE_INSENSITIVE_ORDER).toList();
			}
		} catch (IOException e) {
			return List.of();
		}
	}

	public static List<TeamSet> load(String name) {
		try {
			Path f = dir().resolve(safe(name) + ".txt");
			return Files.exists(f) ? TeamSet.parse(Files.readString(f)) : new ArrayList<>();
		} catch (IOException e) {
			return new ArrayList<>();
		}
	}

	// --- history: every saved change keeps the version before it ---------------------------------------------------
	public static final int KEEP_VERSIONS = 20;
	public record Version(Path file, long time) {}

	private static Path historyDir(String name) { return dir().resolve("history").resolve(safe(name)); }

	/** Earlier versions of a team, newest first. */
	public static List<Version> history(String name) {
		List<Version> out = new ArrayList<>();
		try {
			if (!Files.isDirectory(historyDir(name))) return out;
			try (var files = Files.list(historyDir(name))) {
				for (Path f : files.filter(p -> p.toString().endsWith(".txt")).toList()) {
					try { out.add(new Version(f, Long.parseLong(f.getFileName().toString().replace(".txt", "")))); } catch (NumberFormatException ignored) {}
				}
			}
		} catch (IOException ignored) {}
		out.sort(Comparator.comparingLong((Version v) -> -v.time()));
		return out;
	}

	public static List<TeamSet> loadVersion(Version v) {
		try { return TeamSet.parse(Files.readString(v.file())); } catch (IOException e) { return new ArrayList<>(); }
	}

	private static void keepOld(String name, String newText) throws IOException {
		Path f = dir().resolve(safe(name) + ".txt");
		if (!Files.exists(f)) return;
		String old = Files.readString(f);
		if (old.equals(newText) || old.isBlank()) return;
		Files.createDirectories(historyDir(name));
		Files.writeString(historyDir(name).resolve(System.currentTimeMillis() + ".txt"), old);
		List<Version> all = history(name);
		for (int i = KEEP_VERSIONS; i < all.size(); i++) Files.deleteIfExists(all.get(i).file());
	}

	/** What changed from team a to team b, short ("+Garchomp, -Scizor, 2 sets changed"). */
	public static String diff(List<TeamSet> a, List<TeamSet> b) {
		Map<String, String> x = new LinkedHashMap<>(), y = new LinkedHashMap<>();
		for (TeamSet t : a) if (!t.species.isEmpty()) x.put(t.species, t.format());
		for (TeamSet t : b) if (!t.species.isEmpty()) y.put(t.species, t.format());
		List<String> parts = new ArrayList<>();
		for (String s : y.keySet()) if (!x.containsKey(s)) parts.add("+" + s);
		for (String s : x.keySet()) if (!y.containsKey(s)) parts.add("-" + s);
		int changed = 0;
		for (String s : x.keySet()) if (y.containsKey(s) && !y.get(s).equals(x.get(s))) changed++;
		if (changed > 0) parts.add(changed + (changed == 1 ? " set changed" : " sets changed"));
		return parts.isEmpty() ? "same team" : String.join(", ", parts);
	}

	public static void save(String name, List<TeamSet> team) {
		try {
			Files.createDirectories(dir());
			keepOld(name, TeamSet.format(team));
			Files.writeString(dir().resolve(safe(name) + ".txt"), TeamSet.format(team));
		} catch (IOException e) {
			PoxBattle.LOG.warn("PoxBattle: could not save team {} ({})", name, e.toString());
		}
	}

	public static void delete(String name) {
		try { Files.deleteIfExists(dir().resolve(safe(name) + ".txt")); } catch (IOException ignored) {}
		if (folderMap().remove(name) != null) saveFolders();
	}

	public static void rename(String from, String to) {
		try { Files.move(dir().resolve(safe(from) + ".txt"), dir().resolve(safe(to) + ".txt")); } catch (IOException ignored) {}
		String f = folderMap().remove(from);
		if (f != null) { folderMap().put(to, f); saveFolders(); }
		try { if (Files.isDirectory(historyDir(from))) Files.move(historyDir(from), historyDir(to)); } catch (IOException ignored) {}
		Notes.renamed(from, to);
	}

	// ---- folders: team name -> folder (config/poxbattle/teamfolders.json); teams without one are listed first

	private static Map<String, String> folders;
	private static final com.google.gson.Gson GSON = new com.google.gson.GsonBuilder().setPrettyPrinting().create();

	private static Path folderFile() { return PoxBattle.dir().resolve("teamfolders.json"); }

	private static synchronized Map<String, String> folderMap() {
		if (folders != null) return folders;
		folders = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		try {
			if (Files.exists(folderFile())) {
				Map<?, ?> m = GSON.fromJson(Files.readString(folderFile()), Map.class);
				if (m != null) for (Map.Entry<?, ?> e : m.entrySet()) folders.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
			}
		} catch (Exception e) {
			PoxBattle.LOG.warn("PoxBattle: teamfolders.json unreadable ({})", e.toString());
		}
		return folders;
	}

	private static synchronized void saveFolders() {
		try {
			Files.createDirectories(PoxBattle.dir());
			Files.writeString(folderFile(), GSON.toJson(folderMap()));
		} catch (IOException e) {
			PoxBattle.LOG.warn("PoxBattle: could not save the team folders ({})", e.toString());
		}
	}

	/** The folder of a team, "" = none. */
	public static String folder(String team) { return folderMap().getOrDefault(team, ""); }

	public static void setFolder(String team, String folder) {
		if (folder == null || folder.isBlank()) folderMap().remove(team);
		else folderMap().put(team, folder.trim());
		saveFolders();
	}

	/** The folders in use, A-Z. */
	public static List<String> folders() {
		Set<String> have = new HashSet<>(names());
		TreeSet<String> out = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		for (Map.Entry<String, String> e : folderMap().entrySet()) if (have.contains(e.getKey())) out.add(e.getValue());
		return new ArrayList<>(out);
	}

	/** The teams by folder: "" (no folder) first, then the folders A-Z; teams A-Z inside. */
	public static LinkedHashMap<String, List<String>> byFolder() {
		LinkedHashMap<String, List<String>> out = new LinkedHashMap<>();
		out.put("", new ArrayList<>());
		for (String f : folders()) out.put(f, new ArrayList<>());
		for (String n : names()) out.computeIfAbsent(folder(n), k -> new ArrayList<>()).add(n);
		if (out.get("").isEmpty()) out.remove("");
		return out;
	}

	public static String safe(String name) {
		String s = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
		return s.isEmpty() ? "Team" : s;
	}

	public static String freeName(String base) {
		Set<String> have = new HashSet<>(names());
		if (!have.contains(base)) return base;
		for (int i = 2; ; i++) if (!have.contains(base + " " + i)) return base + " " + i;
	}
}

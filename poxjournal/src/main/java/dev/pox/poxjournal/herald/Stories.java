package dev.pox.poxjournal.herald;

import dev.pox.poxjournal.PoxJournal;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The Herald's pool of stories (assets/poxjournal/herald/*.txt, format at the top of pokemon.txt): who must have been
 * met, the section, headline, the line under it and the text with placeholders.
 */
public final class Stories {
	private Stories() {}

	/** One story. needs: every group must be met; a group is met when one of its keys was met. */
	public record Story(String id, String section, List<List<String>> needs, String head, String deck, List<String> body) {
		public boolean isLead() {
			return section.startsWith("lead:");
		}
	}

	private static final String[] FILES = {"pokemon", "mobs", "columns", "lead"};
	private static List<Story> all;

	public static synchronized List<Story> all() {
		if (all != null) return all;
		List<Story> out = new ArrayList<>();
		for (String f : FILES) {
			try (InputStream in = Stories.class.getResourceAsStream("/assets/poxjournal/herald/" + f + ".txt")) {
				if (in == null) continue;
				read(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)), out);
			} catch (Exception e) {
				PoxJournal.LOG.warn("PoxJournal: could not read the Herald's stories " + f, e);
			}
		}
		all = out;
		return out;
	}

	static void read(BufferedReader r, List<Story> out) throws java.io.IOException {
		String line;
		String section = null;
		List<List<String>> needs = null;
		List<String> lines = new ArrayList<>();
		while ((line = r.readLine()) != null) {
			if (line.startsWith("#") && section == null) continue;
			if (line.startsWith("== ")) {
				if (section != null) out.add(make(section, needs, lines));
				String rest = line.substring(3);
				int bar = rest.indexOf('|');
				section = (bar < 0 ? rest : rest.substring(0, bar)).trim();
				needs = new ArrayList<>();
				if (bar >= 0) for (String tok : rest.substring(bar + 1).trim().split("\\s+")) {
					if (tok.isBlank()) continue;
					needs.add(List.of(tok.split("/")));
				}
				lines = new ArrayList<>();
				continue;
			}
			if (section != null) lines.add(line);
		}
		if (section != null) out.add(make(section, needs, lines));
	}

	private static Story make(String section, List<List<String>> needs, List<String> lines) {
		// head, deck, then paragraphs (empty lines between)
		int i = 0;
		while (i < lines.size() && lines.get(i).isBlank()) i++;
		String head = i < lines.size() ? lines.get(i++).trim() : "";
		String deck = i < lines.size() ? lines.get(i++).trim() : "";
		if (deck.equals("-")) deck = "";
		List<String> body = new ArrayList<>();
		StringBuilder par = new StringBuilder();
		for (; i < lines.size(); i++) {
			String l = lines.get(i).trim();
			if (l.isEmpty()) {
				if (par.length() > 0) body.add(par.toString());
				par.setLength(0);
			} else {
				if (par.length() > 0) par.append(' ');
				par.append(l);
			}
		}
		if (par.length() > 0) body.add(par.toString());
		String id = section + ":" + Integer.toHexString(head.hashCode());
		return new Story(id, section, needs, head, deck, body);
	}
}

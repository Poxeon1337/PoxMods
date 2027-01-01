package dev.pox.poxchat;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What PoxChat reads from one chat line. Works on the plain text, so any server format and colours are fine:
 * "[badge] [rank] Name: text", "Name -> You: text" (private), "Name whispers to you: text" (vanilla) ...
 */
public final class Line {
	private static final String ARROW = "(?:\u2192|->|\u00BB|\u27A1|\u21D2|\u279C|\u27F6|=>)";
	private static final String ME = "(?:You|you|YOU|me|Me|ME)";
	private static final Pattern[] PM_IN = {
		Pattern.compile("^\\s*\\[?\\s*([^\\s:\\[\\]]+)\\s*" + ARROW + "\\s*" + ME + "\\s*\\]?\\s*:\\s*(.*)$"),
		Pattern.compile("^\\s*([^\\s:]+) whispers to you: (.*)$"),
		Pattern.compile("^\\s*(?:\\[?(?:PM|MSG|DM)\\]?\\s*)?[Ff]rom ([^\\s:]+)\\s*:\\s*(.*)$"),
	};
	private static final Pattern[] PM_OUT = {
		Pattern.compile("^\\s*\\[?\\s*" + ME + "\\s*" + ARROW + "\\s*([^\\s:\\[\\]]+)\\s*\\]?\\s*:\\s*(.*)$"),
		Pattern.compile("^\\s*You whisper to ([^\\s:]+): (.*)$"),
		Pattern.compile("^\\s*(?:\\[?(?:PM|MSG|DM)\\]?\\s*)?[Tt]o ([^\\s:]+)\\s*:\\s*(.*)$"),
	};

	public final String plain;
	public final String lower;
	/** Text before the first ": " (badges, rank, name), or null for lines without a speaker. */
	public final String senderPart;
	/** Best guess of the speaker's Minecraft name (letters, digits, _), or null. */
	public final String sender;
	/** The text after "Name: " (or the whole line). */
	public final String message;
	public final boolean privateMessage;
	public final boolean privateIncoming;
	/** The other player of a private message. */
	public final String partner;
	/** No speaker ("Name: ...") and no private message: a server announcement, raid, join line ... */
	public final boolean server;

	/** Set by {@link ChatLogic}: own line, name / keyword found. */
	public boolean own;
	public boolean mention;
	public boolean mentionName;
	public boolean mentionKeyword;

	public Line(String plain) {
		this.plain = plain == null ? "" : plain;
		this.lower = this.plain.toLowerCase(Locale.ROOT);
		String partner = null, msg = null;
		boolean in = false, pm = false;
		for (Pattern p : PM_IN) {
			Matcher m = p.matcher(this.plain);
			if (m.matches() && cleanName(m.group(1)) != null && !m.group(1).matches(ME)) {
				partner = cleanName(m.group(1));
				msg = m.group(2);
				in = pm = true;
				break;
			}
		}
		if (!pm) {
			for (Pattern p : PM_OUT) {
				Matcher m = p.matcher(this.plain);
				if (m.matches() && cleanName(m.group(1)) != null) {
					partner = cleanName(m.group(1));
					msg = m.group(2);
					pm = true;
					break;
				}
			}
		}
		this.privateMessage = pm;
		this.privateIncoming = in;
		this.partner = partner;
		int colon = this.plain.indexOf(": ");
		if (pm) {
			this.senderPart = in ? partner : null;
			this.sender = in ? partner : null;
			this.message = msg == null ? this.plain : msg;
		} else if (colon > 0 && colon <= 64 && speaker(this.plain.substring(0, colon))) {
			this.senderPart = this.plain.substring(0, colon);
			String[] words = senderPart.trim().split("\\s+");
			this.sender = cleanName(words[words.length - 1]);
			this.message = this.plain.substring(colon + 2);
		} else {
			this.senderPart = null;
			this.sender = null;
			this.message = this.plain;
		}
		this.server = !pm && senderPart == null && !this.plain.isBlank();
	}

	/**
	 * Whether a name is a player that is online (set by PoxChat from the player list on a server; null: any name).
	 * Lets "- Vote: 4" (a /keys list) count as a server line while "Benny: hi" stays a player line.
	 */
	public static volatile java.util.function.Predicate<String> playerCheck;

	/** "Badges Name" in front of ": " is a speaker if it carries a badge / symbol or the name is an online player. */
	private static final java.util.regex.Pattern CHANNEL_SPEAKER =
		java.util.regex.Pattern.compile("^\\[[^\\]\\s][^\\]]{0,15}\\]\\s*[A-Za-z0-9_.*~-]{2,20}$");

	static boolean speaker(String part) {
		java.util.function.Predicate<String> check = playerCheck;
		if (check == null) return true;
		if (part.codePoints().anyMatch(cp -> cp >= 0x2000)) return true;
		// an extra chat channel in brackets in front of one name ("[Delta] Benny: hi", a rank chat across the whole
		// network, so the name is often not on this server's player list): a player line, not a server line
		if (CHANNEL_SPEAKER.matcher(part.trim()).matches()) return true;
		String[] words = part.trim().split("\\s+");
		String name = cleanName(words[words.length - 1]);
		return name != null && check.test(name);
	}

	/** Keeps the characters a Minecraft name can have; null if nothing name-like is left. */
	static String cleanName(String s) {
		if (s == null) return null;
		String n = s.replaceAll("[^A-Za-z0-9_]", "");
		return n.length() >= 2 && n.length() <= 16 ? n : null;
	}

	/**
	 * The line without what Windows notifications cannot show: private-use characters and the single-character
	 * badges servers put in front of a line (they are pictures of the server font, not letters).
	 */
	public static String readable(String s) {
		StringBuilder b = new StringBuilder();
		s.codePoints().forEach(cp -> {
			int t = Character.getType(cp);
			if (t != Character.PRIVATE_USE && t != Character.UNASSIGNED && t != Character.SURROGATE) b.appendCodePoint(cp);
		});
		String out = b.toString().strip();
		while (true) {
			int sp = out.indexOf(' ');
			if (sp <= 0 || out.codePointCount(0, sp) != 1 || (out.charAt(0) < 128 && Character.isLetterOrDigit(out.charAt(0)))) break;
			out = out.substring(sp + 1).stripLeading();
		}
		return out.replaceAll("\\s{2,}", " ");
	}
}

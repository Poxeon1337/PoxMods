package dev.pox.poxchat;

import java.util.Locale;
import java.util.regex.Pattern;

/** One condition that decides if a chat line belongs to a tab (or is hidden). */
public final class Rule {
	public enum Type {
		/** The line contains the text (any case). */
		TEXT("Contains"),
		/** Regular expression somewhere in the line. */
		REGEX("Regex"),
		/** The part before the first ": " contains this name. */
		SENDER("Sender"),
		/** The line starts with this text (server channel badges are characters too). */
		STARTS("Starts with"),
		/** Private messages to or from you ("Name -> You: ..."). No value. */
		PRIVATE("Private messages"),
		/** Your name or one of your keywords is in the line. No value. */
		MENTION("Mentions of you"),
		/** Lines without a speaker ("Name: ...") that are no private message: announcements, raids, joins. No value. */
		SERVER("Server messages"),
		/** The line belongs to another tab (value = its name). */
		TAB("Lines of tab"),
		/** Private messages to or from this player (value = name). */
		PARTNER("Private with");

		public final String label;

		Type(String label) {
			this.label = label;
		}

		public boolean needsValue() {
			return this != PRIVATE && this != MENTION && this != SERVER;
		}
	}

	public Type type = Type.TEXT;
	public String value = "";
	/** "Not": a line matching this rule is kept OUT of the tab. */
	public boolean not;

	private transient Pattern compiled;
	private transient String compiledFrom;
	private transient boolean broken;

	public Rule() {}

	public Rule(Type type, String value) {
		this.type = type;
		this.value = value == null ? "" : value;
	}

	public static Rule not(Type type, String value) {
		Rule r = new Rule(type, value);
		r.not = true;
		return r;
	}

	void clamp() {
		if (type == null) type = Type.TEXT;
		if (value == null) value = "";
	}

	/** Whether the regex of this rule could not be read (shown in the editor). */
	public boolean broken() {
		pattern();
		return broken;
	}

	private Pattern pattern() {
		if (type != Type.REGEX) return null;
		if (!value.equals(compiledFrom)) {
			compiledFrom = value;
			try {
				compiled = Pattern.compile(value, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
				broken = false;
			} catch (Exception e) {
				compiled = null;
				broken = true;
			}
		}
		return compiled;
	}

	public boolean matches(Line line) {
		return matches(line, 0);
	}

	boolean matches(Line line, int depth) {
		if (type.needsValue() && value.isEmpty()) return false;
		return switch (type) {
			case TEXT -> line.lower.contains(value.toLowerCase(Locale.ROOT));
			case REGEX -> {
				Pattern p = pattern();
				yield p != null && p.matcher(line.plain).find();
			}
			case SENDER -> line.senderPart != null && line.senderPart.toLowerCase(Locale.ROOT).contains(value.toLowerCase(Locale.ROOT));
			case STARTS -> line.plain.stripLeading().startsWith(value.strip());
			case PRIVATE -> line.privateMessage;
			case MENTION -> line.mention;
			case SERVER -> line.server;
			case PARTNER -> line.privateMessage && value.strip().equalsIgnoreCase(line.partner);
			case TAB -> {
				ChatTab t = depth > 4 ? null : ChatLogic.tab(value.strip());
				yield t != null && t.matches(line, depth + 1);
			}
		};
	}

	/** Short text for lists: "Contains: hello". */
	public String describe() {
		String d = !type.needsValue() ? type.label : type.label + ": " + value;
		return not ? "Not " + d : d;
	}

	public Rule copy() {
		Rule r = new Rule(type, value);
		r.not = not;
		return r;
	}
}

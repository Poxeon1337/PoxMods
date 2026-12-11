package dev.pox.poxchat.screen;

import dev.pox.poxchat.ChatLogic;
import dev.pox.poxchat.ChatTab;
import dev.pox.poxchat.Rule;
import dev.pox.poxchat.ui.Button;
import dev.pox.poxchat.ui.Dialogs;
import dev.pox.poxchat.ui.Icon;
import dev.pox.poxchat.ui.KScreen;
import dev.pox.poxchat.ui.ListView;
import dev.pox.poxchat.ui.Menu;
import dev.pox.poxchat.ui.Panel;
import dev.pox.poxchat.ui.Popup;
import dev.pox.poxchat.ui.Switch;
import dev.pox.poxchat.ui.TextBox;
import dev.pox.poxchat.ui.Theme;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Edits a tab (name, prefix, rules) or, without a tab, the list of hidden-line rules. Works on a copy; "Save"
 * hands it back.
 */
public class TabEditor extends Popup {
	private final KScreen owner;
	private final ChatTab tab;
	private final List<Rule> rules;
	private final Consumer<TabEditor> onSave;
	private Rule.Type newType = Rule.Type.TEXT;
	private String newValue = "";
	private boolean newNot;
	private ListView list;
	/** The rule being changed (picked in the list), null: a new rule. */
	private Rule editing;
	private Button typeBtn, addBtn;
	private TextBox nameBox, prefixBox, valueBox;

	/** Edit a tab (a copy of it). */
	public TabEditor(KScreen owner, ChatTab tab, Consumer<TabEditor> onSave) {
		super(tab.name.isEmpty() ? "New tab" : "Edit tab: " + tab.name);
		this.owner = owner;
		this.tab = tab;
		this.rules = tab.rules;
		this.onSave = onSave;
		this.titleIcon = Icon.CHAT;
	}

	/** Edit the rules of hidden lines (a copy of the list). */
	public TabEditor(KScreen owner, List<Rule> hideRules, Consumer<TabEditor> onSave) {
		super("Hidden lines");
		this.owner = owner;
		this.tab = null;
		this.rules = hideRules;
		this.onSave = onSave;
		this.titleIcon = Icon.EYE_OFF;
	}

	public ChatTab tab() {
		return tab;
	}

	public List<Rule> rules() {
		return rules;
	}

	@Override
	protected void build(int sw, int sh) {
		int w = Math.min(320, sw - 16);
		int h = Math.min(tab != null ? 310 : 232, sh - 16);
		center(sw, sh, w, h);
		int cx = x + 8, cw = w - 16;
		int cy = contentY() + 2;
		if (tab != null) {
			add(new Panel.Text("Name", Theme.TEXT_DIM)).bounds(cx, cy, 60, 16);
			String keepName = nameBox != null ? nameBox.text() : tab.name;
			nameBox = add(new TextBox(owner, keepName, 24).placeholder("e.g. Party"));
			nameBox.bounds(cx + 64, cy, cw - 64, 16);
			cy += 20;
			add(new Panel.Text("Write with", Theme.TEXT_DIM).tip("Put in front of what you type in this tab.\n"
				+ "\"/p\": \"Hello\" is sent as \"/p Hello\".\n\"/msg {partner}\": answers the last private message.\n"
				+ "Text starting with / is sent as it is, empty text never.\nEmpty: normal chat.")).bounds(cx, cy, 60, 16);
			String keepPrefix = prefixBox != null ? prefixBox.text() : tab.sendPrefix;
			prefixBox = add(new TextBox(owner, keepPrefix, 64).placeholder("nothing (normal chat)"));
			prefixBox.bounds(cx + 64, cy, cw - 64, 16);
			cy += 20;
			add(new Switch("Also show these lines in \"All\"", () -> tab.alsoInAll, v -> tab.alsoInAll = v)
				.desc("Off: the lines of this tab only show here")).bounds(cx - 4, cy, cw + 8, 18);
			cy += 20;
			add(new Switch("Show on the HUD", () -> tab.onHud, v -> tab.onHud = v)
				.desc("Among the tabs shown under the closed chat (\"Tabs on the HUD\").\nOff: left out there, the tab works as before.")).bounds(cx - 4, cy, cw + 8, 18);
			cy += 20;
		} else {
			Dialogs.Label info = new Dialogs.Label("Lines matching one of these rules are not shown in the chat"
				+ " (they still go into the history if that is switched on). Your own lines are never hidden.", cw);
			info.color = Theme.TEXT_DIM;
			add(info).bounds(cx, cy, cw, info.h);
			cy += info.h + 4;
		}
		add(new Panel.Text(tab != null ? "LINES IN THIS TAB (ANY RULE, NONE OF THE \"NOT\" RULES)" : "RULES", Theme.TEXT_MUTED)).bounds(cx, cy, cw, 10);
		cy += 12;
		int listH = Math.max(36, y + h - 28 - 44 - cy);
		list = add(new ListView());
		list.emptyText = "No rules yet";
		list.bounds(cx, cy, cw, listH);
		fillList();
		// owner: rules can be changed - a click on a rule puts it into the fields below, "Save rule" writes it back
		list.onSelect = row -> {
			Rule r = (Rule) row.data;
			editing = r;
			newType = r.type;
			newNot = r.not;
			newValue = r.value == null ? "" : r.value;
			if (valueBox != null) {
				valueBox.setText(newValue);
				valueBox.visible = newType.needsValue();
			}
			if (typeBtn != null) typeBtn.label = newType.label;
			if (addBtn != null) addBtn.label = "Save rule";
		};
		if (editing != null && rules.contains(editing)) list.selected = rules.indexOf(editing);
		else editing = null;
		cy += listH + 4;

		typeBtn = add(new Button(newType.label, null));
		typeBtn.action = () -> {
			Rule.Type[] all = Rule.Type.values();
			newType = all[(newType.ordinal() + 1) % all.length];
			typeBtn.label = newType.label;
			valueBox.visible = newType.needsValue();
		};
		typeBtn.tip("Kind of rule (click to change)\nContains: text anywhere\nRegex: regular expression\n"
			+ "Sender: name before the \":\"\nStarts with: text or server badge at the start\n"
			+ "Private messages / Mentions of you / Server messages: no text needed\n"
			+ "Lines of tab: the lines of another tab (its name)");
		typeBtn.bounds(cx, cy, 92, 16);
		add(new Button("Not", () -> newNot = !newNot).activeWhen(() -> newNot)
			.tip("Not: lines matching this rule are kept OUT\n(a tab with only \"Not\" rules shows everything else)")).bounds(cx + 94, cy, 28, 16);
		String keepValue = valueBox != null ? valueBox.text() : newValue;
		valueBox = add(new TextBox(owner, keepValue, 200).placeholder("text"));
		valueBox.onChange(v -> newValue = v);
		valueBox.onEnter = this::addRule;
		valueBox.visible = newType.needsValue();
		valueBox.bounds(cx + 126, cy, cw - 126 - 68, 16);
		addBtn = add(new Button(editing != null ? "Save rule" : "Add", this::addRule).withIcon(Icon.PLUS)
			.tip("Adds the rule, or saves the changed rule\n(click a rule in the list to change it)"));
		addBtn.bounds(cx + cw - 64, cy, 64, 16);
		cy += 20;
		add(new Button("Badge...", this::pickBadge).withIcon(Icon.TAG)
			.tip("Server badges in front of lines (party, ads, ranks ...)\nare pictures of the server font and cannot be typed:\npick one seen in the chat.")).bounds(cx, cy, 70, 16);
		add(new Button("Remove", this::removeRule).withIcon(Icon.TRASH).enabledWhen(() -> list.selectedRow() != null))
			.bounds(cx + 74, cy, 70, 16);
		if (tab == null) {
			add(new Button("Presets...", this::presets).withIcon(Icon.LIST)).bounds(cx + 148, cy, 76, 16);
		}

		int by = y + h - 24;
		add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60 - 4 - 60, by, 60, 18);
		add(new Button("Save", this::save).style(Button.Style.ACCENT)).bounds(x + w - 8 - 60, by, 60, 18);
	}

	private void fillList() {
		List<ListView.Row> rows = new ArrayList<>();
		for (Rule r : rules) {
			ListView.Row row = new ListView.Row(r.describe()).data(r);
			if (r.broken()) row.color(Theme.DANGER).right("bad regex");
			rows.add(row);
		}
		list.setRows(rows);
	}

	private void addRule() {
		String v = valueBox.text().strip();
		if (newType.needsValue() && v.isEmpty()) return;
		Rule r = new Rule(newType, newType.needsValue() ? v : "");
		r.not = newNot;
		int at = editing == null ? -1 : rules.indexOf(editing);
		if (at >= 0) rules.set(at, r);
		else rules.add(r);
		editing = null;
		addBtn.label = "Add";
		valueBox.setText("");
		newValue = "";
		fillList();
		list.selected = -1;
	}

	private void removeRule() {
		ListView.Row r = list.selectedRow();
		if (r == null) return;
		rules.remove((Rule) r.data);
		editing = null;
		addBtn.label = "Add";
		fillList();
		list.selected = -1;
	}

	private void pickBadge() {
		List<Map.Entry<String, String>> seen = ChatLogic.badges();
		if (seen.isEmpty()) {
			owner.openPopup(Dialogs.message("No badges seen yet", "Join the server and let the chat run a little: badges in front of lines"
				+ " (like the party or AD badge) show up here."));
			return;
		}
		Popup p = new Popup("Pick a badge") {
			@Override
			protected void build(int sw, int sh) {
				int w = Math.min(320, sw - 16), hh = Math.min(220, sh - 16);
				center(sw, sh, w, hh);
				ListView lv = add(new ListView());
				List<ListView.Row> rows = new ArrayList<>();
				for (Map.Entry<String, String> e : seen) rows.add(new ListView.Row(e.getValue()).data(e.getKey()));
				lv.setRows(rows);
				lv.onActivate = row -> pick((String) row.data);
				lv.onSelect = row -> pick((String) row.data);
				lv.bounds(x + 8, contentY() + 2, w - 16, hh - 22 - 32);
				add(new Panel.Text("Click a line: its badge becomes a \"Starts with\" rule", Theme.TEXT_MUTED)).bounds(x + 8, y + hh - 22, w - 80, 16);
				add(new Button("Cancel", this::close)).bounds(x + w - 8 - 60, y + hh - 24, 60, 18);
			}

			void pick(String badge) {
				close();
				rules.add(new Rule(Rule.Type.STARTS, badge));
				fillList();
			}
		};
		owner.openPopup(p);
	}

	private void presets() {
		Menu m = new Menu(x + 8 + 148, y + h - 24 - 40);
		m.item("Server ads (CobblemonDelta AD badge)", null, () -> addPreset(new Rule(Rule.Type.STARTS, ChatTab.AD_BADGE)));
		m.item("Clear-lag countdown", null, () -> addPreset(new Rule(Rule.Type.REGEX, "will be cleared in \\d+ seconds")));
		m.item("Join / leave lines (vanilla)", null, () -> addPreset(new Rule(Rule.Type.REGEX, "^\\S+ (joined|left) the game$")));
		owner.openPopup(m);
	}

	private void addPreset(Rule r) {
		rules.add(r);
		fillList();
	}

	private void save() {
		if (tab != null) {
			String n = nameBox.text().strip();
			if (n.isEmpty() || n.equalsIgnoreCase(ChatTab.ALL)) {
				owner.openPopup(Dialogs.message("Name needed", "Give the tab a name (not \"All\").", true));
				return;
			}
			tab.name = n;
			tab.sendPrefix = prefixBox.text().strip();
		}
		close();
		onSave.accept(this);
	}
}

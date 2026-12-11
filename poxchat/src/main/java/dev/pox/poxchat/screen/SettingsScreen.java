package dev.pox.poxchat.screen;

import dev.pox.poxchat.ChatLogic;
import dev.pox.poxchat.ChatTab;
import dev.pox.poxchat.Config;
import dev.pox.poxchat.History;
import dev.pox.poxchat.Notifier;
import dev.pox.poxchat.PoxChat;
import dev.pox.poxchat.QuickCommand;
import dev.pox.poxchat.Rule;
import dev.pox.poxchat.ui.Button;
import dev.pox.poxchat.ui.Comp;
import dev.pox.poxchat.ui.Dialogs;
import dev.pox.poxchat.ui.Gfx;
import dev.pox.poxchat.ui.Icon;
import dev.pox.poxchat.ui.KScreen;
import dev.pox.poxchat.ui.ListView;
import dev.pox.poxchat.ui.Panel;
import dev.pox.poxchat.ui.Slider;
import dev.pox.poxchat.ui.Switch;
import dev.pox.poxchat.ui.TextBox;
import dev.pox.poxchat.ui.Theme;
import dev.pox.poxchat.ui.TitleBar;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** PoxChat settings (mod list gear, or the gear / right click on the chat's tab bar). Saved immediately. */
public class SettingsScreen extends KScreen {
	private static final int TITLE_H = 24, STATUS_H = 16, ROW = 18, SL = 16, GAP = 4;
	private static final int[] COLORS = {0xFFD54F, 0xFF8A65, 0xF06292, 0xBA68C8, 0x64B5F6, 0x4DD0E1, 0x81C784, 0xFFFFFF};

	private final Screen parent;
	private final boolean fromChat;
	private int scrollY, contentH;
	private TitleBar titleBar;
	private ListView tabList;

	public SettingsScreen(Screen parent) {
		this(parent, false);
	}

	private SettingsScreen(Screen parent, boolean fromChat) {
		super("PoxChat - Settings");
		this.parent = parent;
		this.fromChat = fromChat;
	}

	/** From the chat's tab bar: Esc goes back to the chat. */
	/** "+ Command" in the chat: the settings with the new-button editor open at once. */
	public static void openAddCommand() {
		SettingsScreen s = new SettingsScreen(null, true);
		MinecraftClient.getInstance().setScreen(s);
		s.editCommand(null);
	}

	public static void openFromChat() {
		MinecraftClient mc = MinecraftClient.getInstance();
		mc.setScreen(new SettingsScreen(null, true));
	}

	@Override
	protected void build() {
		titleBar = new TitleBar(Icon.CHAT, "PoxChat", "Settings");
		titleBar.bounds(0, 0, width, TITLE_H);
		boolean two = width >= 500;
		int colW = two ? Math.min(280, (width - 24) / 2) : Math.min(300, width - 16);
		int left = two ? (width - 2 * colW - 8) / 2 : (width - colW) / 2;
		int x1 = left, x2 = two ? left + colW + 8 : left;
		int top = TITLE_H + 8;
		int maxScroll = Math.max(0, contentH - (height - TITLE_H - STATUS_H - 16));
		scrollY = Math.max(0, Math.min(scrollY, maxScroll));
		int y = top - scrollY;

		int y1 = y;
		y1 = tabsPanel(x1, y1, colW) + 8;
		y1 = spamPanel(x1, y1, colW) + 8;
		y1 = lookPanel(x1, y1, colW) + 8;
		y1 = commandsPanel(x1, y1, colW) + 8;
		int y2 = two ? y : y1;
		y2 = highlightPanel(x2, y2, colW) + 8;
		y2 = notifyPanel(x2, y2, colW) + 8;
		y2 = historyPanel(x2, y2, colW) + 8;
		y2 = interfacePanel(x2, y2, colW) + 8;
		contentH = Math.max(y1, y2) - (top - scrollY);
	}

	// ------------------------------------------------------------- panels

	private int tabsPanel(int x, int y, int w) {
		Config c = Config.get();
		Panel p = root.add(new Panel("Chat tabs"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Tabs above the chat", () -> c.tabs, v -> c.tabs = v,
			"A row of tabs above the open chat. Click a tab to see only its lines.\nRight click or the gear: these settings.", true);
		cy = sw(x, cy, w, "Tabs side by side", () -> c.tabsTop, v -> c.tabsTop = v,
			"In the PoxUI panel: the tabs in rows under the chat lines, above the input field,\ninstead of a list on the left (search and settings move to the header).", true);
		tabList = root.add(new ListView());
		tabList.rowH = 22;
		tabList.emptyText = "Only \"All\" - add a tab";
		List<ListView.Row> rows = new ArrayList<>();
		for (ChatTab t : c.tabList) {
			String rules = t.rules.isEmpty() ? "no rules" : String.join(", ", t.rules.stream().map(Rule::describe).toList());
			String sub = (t.hasPrefix() ? "writes with \"" + t.sendPrefix + "\" - " : "") + rules;
			rows.add(new ListView.Row(t.name).sub(sub).data(t).dot(t.enabled ? Theme.GOOD : Theme.TEXT_MUTED)
				.right(t.alsoInAll ? null : "not in All").color(t.enabled ? Theme.TEXT : Theme.TEXT_MUTED));
		}
		tabList.setRows(rows);
		tabList.onActivate = r -> edit((ChatTab) r.data);
		tabList.bounds(x + 8, cy + 2, w - 16, Math.min(5, Math.max(3, rows.size())) * 22 + 2);
		cy += tabList.h + 6;
		int bw = (w - 16 - 4 * 4) / 5;
		int bx = x + 8;
		root.add(new Button("Add", () -> edit(null)).withIcon(Icon.PLUS).tip("New tab")).bounds(bx, cy, bw, 16);
		root.add(new Button("Edit", () -> edit(selected())).withIcon(Icon.EDIT).enabledWhen(() -> selected() != null)
			.tip("Edit the selected tab (or double click it)")).bounds(bx + (bw + 4), cy, bw, 16);
		root.add(new Button(Icon.UP, () -> move(-1)).enabledWhen(() -> selected() != null).tip("Move left"))
			.bounds(bx + 2 * (bw + 4), cy, bw, 16);
		root.add(new Button(Icon.DOWN, () -> move(1)).enabledWhen(() -> selected() != null).tip("Move right"))
			.bounds(bx + 3 * (bw + 4), cy, bw, 16);
		root.add(new Button(Icon.TRASH, () -> {
			ChatTab t = selected();
			if (t == null) return;
			openPopup(Dialogs.confirm("Delete tab?", "\"" + t.name + "\" and its rules are removed.", null, "Delete", () -> {
				c.tabList.remove(t);
				PoxChat.changed();
				rebuild();
			}));
		}).style(Button.Style.DANGER).enabledWhen(() -> selected() != null).tip("Delete the selected tab"))
			.bounds(bx + 4 * (bw + 4), cy, bw, 16);
		cy += 20;
		cy = sw(x, cy, w, "On / off: selected tab", () -> selected() != null && selected().enabled, v -> {
			ChatTab t = selected();
			if (t != null) t.enabled = v;
		}, "Switch the selected tab off without deleting it", true);
		cy = sw(x, cy, w, "Left / Right switch tabs", () -> c.arrowTabs, v -> c.arrowTabs = v,
			"While the input field is empty, arrow left goes to the tab above, arrow right to the tab below", false);
		cy = sw(x, cy, w, "Ctrl + Up / Down switch tabs", () -> c.ctrlArrowTabs, v -> c.ctrlArrowTabs = v,
			"Ctrl with arrow up / down goes to the previous / next tab (arrow up alone stays the sent-message history)", false);
		cy = sw(x, cy, w, "Closed chat shows the open tab", () -> c.closedChatShowsTab, v -> c.closedChatShowsTab = v,
			"On: the chat on the screen while playing shows the open tab too.\nOff: it always shows everything.", true);
		cy = sw(x, cy, w, "Count new lines on tabs", () -> c.unreadCounts, v -> c.unreadCounts = v,
			"Small number next to tabs that got new lines", false);
		cy = sw(x, cy, w, "A tab for each private chat partner", () -> c.partnerTabs, v -> {
			c.partnerTabs = v;
			if (!v) ChatLogic.closeAllPartnerTabs();
		}, "Someone writes you privately (or you them): a tab with their name\nappears after \"Private\"; what you type there goes \"/msg name\".\n"
			+ "Close it with the x on the tab or a middle click.", true);
		cy = slider(x, cy, w, "At most", 1, 10, 1, () -> c.maxPartnerTabs, v -> c.maxPartnerTabs = (int) Math.round(v),
			v -> (int) Math.round(v) + " partner tabs", "The oldest partner tab closes when a new one opens");
		cy = sw(x, cy, w, "Time in front of new lines", () -> c.timestamps, v -> c.timestamps = v,
			"[HH:mm] of your PC clock in front of every new line,\nto see what you missed", false);
		cy += 4;
		return finish(p, x, y, w, cy);
	}

	private ChatTab selected() {
		ListView.Row r = tabList == null ? null : tabList.selectedRow();
		return r == null ? null : (ChatTab) r.data;
	}

	private void edit(ChatTab original) {
		Config c = Config.get();
		ChatTab work = original == null ? new ChatTab("") : original.copy();
		openPopup(new TabEditor(this, work, ed -> {
			ChatTab t = ed.tab();
			for (ChatTab other : c.tabList) {
				if (other != original && other.name.equalsIgnoreCase(t.name)) {
					openPopup(Dialogs.message("Name taken", "There is already a tab called \"" + other.name + "\".", true));
					return;
				}
			}
			if (original == null) {
				c.tabList.add(t);
			} else {
				if (original.name.equals(c.activeTab)) c.activeTab = t.name;
				c.tabList.set(c.tabList.indexOf(original), t);
			}
			PoxChat.changed();
			rebuild();
		}));
	}

	private void move(int dir) {
		ChatTab t = selected();
		List<ChatTab> list = Config.get().tabList;
		int i = list.indexOf(t), j = i + dir;
		if (t == null || j < 0 || j >= list.size()) return;
		list.set(i, list.get(j));
		list.set(j, t);
		PoxChat.changed();
		rebuild();
		tabList.selected = j;
	}

	private int spamPanel(int x, int y, int w) {
		Config c = Config.get();
		Panel p = root.add(new Panel("Spam"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Merge repeated lines", () -> c.collapse, v -> c.collapse = v,
			"The same line again (e.g. shop ads) replaces the earlier one\nand gets a counter: \"... x3\"", true);
		cy = slider(x, cy, w, "Merge within", 1, 60, 1, () -> c.collapseMinutes, v -> c.collapseMinutes = (int) Math.round(v),
			v -> (int) Math.round(v) + " min", "How long a line counts as repeated");
		cy = sw(x, cy, w, "Hide lines", () -> c.hide, v -> c.hide = v,
			"Lines matching your rules are not shown", true);
		root.add(new Panel.Text(c.hideRules.isEmpty() ? "No rules yet" : c.hideRules.size() == 1 ? "1 rule" : c.hideRules.size() + " rules",
			Theme.TEXT_DIM)).bounds(x + 8, cy + 3, 80, 10);
		root.add(new Button("Edit rules...", () -> {
			List<Rule> work = new ArrayList<>();
			for (Rule r : c.hideRules) work.add(r.copy());
			openPopup(new TabEditor(this, work, ed -> {
				c.hideRules = new ArrayList<>(ed.rules());
				PoxChat.changed();
				rebuild();
			}));
		}).withIcon(Icon.FILTER).tip("Text, regex, sender or server badge (e.g. ads)")).bounds(x + w - 8 - 96, cy, 96, 16);
		cy += 22;
		return finish(p, x, y, w, cy);
	}

	private ListView cmdList;

	private int commandsPanel(int x, int y, int w) {
		Config c = Config.get();
		Panel p = root.add(new Panel("Command buttons"));
		int cy = y + 22;
		root.add(new Switch("Command row in the chat", () -> c.quickBar, v -> {
			c.quickBar = v;
			c.save();
		}).desc("A row of buttons under the input field of the open chat.")).bounds(x + 4, cy, w - 8, 18);
		cy += 20;
		cmdList = root.add(new ListView());
		cmdList.emptyText = "No buttons yet - add one";
		List<ListView.Row> rows = new ArrayList<>();
		for (QuickCommand q : c.commands) {
			rows.add(new ListView.Row(q.label()).sub(q.command).data(q).right(q.send ? "sends" : "into the field")
				.color(q.send ? Theme.TEXT : Theme.ACCENT_LIGHT));
		}
		cmdList.setRows(rows);
		cmdList.rowH = 20;
		cmdList.onActivate = r -> editCommand((QuickCommand) r.data);
		cmdList.bounds(x + 8, cy + 2, w - 16, Math.min(5, Math.max(2, rows.size())) * 20 + 2);
		cy += cmdList.h + 6;
		int bw = (w - 16 - 4 * 4) / 5, bx = x + 8;
		root.add(new Button("Add", () -> editCommand(null)).withIcon(Icon.PLUS).tip("New button")).bounds(bx, cy, bw, 16);
		root.add(new Button("Edit", () -> editCommand(selectedCmd())).withIcon(Icon.EDIT).enabledWhen(() -> selectedCmd() != null))
			.bounds(bx + (bw + 4), cy, bw, 16);
		root.add(new Button(Icon.UP, () -> moveCmd(-1)).enabledWhen(() -> selectedCmd() != null).tip("Move up")).bounds(bx + 2 * (bw + 4), cy, bw, 16);
		root.add(new Button(Icon.DOWN, () -> moveCmd(1)).enabledWhen(() -> selectedCmd() != null).tip("Move down")).bounds(bx + 3 * (bw + 4), cy, bw, 16);
		root.add(new Button(Icon.TRASH, () -> {
			QuickCommand q = selectedCmd();
			if (q == null) return;
			openPopup(Dialogs.confirm("Delete button?", "\"" + q.label() + "\" is removed.", null, "Delete", () -> {
				c.commands.remove(q);
				c.save();
				rebuild();
			}));
		}).style(Button.Style.DANGER).enabledWhen(() -> selectedCmd() != null).tip("Delete the selected button")).bounds(bx + 4 * (bw + 4), cy, bw, 16);
		cy += 22;
		return finish(p, x, y, w, cy);
	}

	private QuickCommand selectedCmd() {
		ListView.Row r = cmdList == null ? null : cmdList.selectedRow();
		return r == null ? null : (QuickCommand) r.data;
	}

	private void moveCmd(int dir) {
		QuickCommand q = selectedCmd();
		List<QuickCommand> list = Config.get().commands;
		int i = list.indexOf(q), j = i + dir;
		if (q == null || j < 0 || j >= list.size()) return;
		list.set(i, list.get(j));
		list.set(j, q);
		Config.get().save();
		rebuild();
		cmdList.selected = j;
	}

	private void editCommand(QuickCommand original) {
		QuickCommand work = original == null ? new QuickCommand("", "/", true) : original.copy();
		openPopup(new dev.pox.poxchat.ui.Popup(original == null ? "New command button" : "Edit command button") {
			TextBox label, command;

			@Override
			protected void build(int sw, int sh) {
				int pw = Math.min(300, sw - 16), ph = 128;
				center(sw, sh, pw, ph);
				int cx = x + 8, cw = pw - 16, cy = contentY() + 2;
				add(new Panel.Text("Label", Theme.TEXT_DIM)).bounds(cx, cy + 3, 60, 10);
				String keepL = label != null ? label.text() : work.label;
				label = add(new TextBox(SettingsScreen.this, keepL, 24).placeholder("e.g. Spawn (empty: the command)"));
				label.bounds(cx + 64, cy, cw - 64, 16);
				cy += 20;
				add(new Panel.Text("Command", Theme.TEXT_DIM)).bounds(cx, cy + 3, 60, 10);
				String keepC = command != null ? command.text() : work.command;
				command = add(new TextBox(SettingsScreen.this, keepC, 200).placeholder("/spawn"));
				command.bounds(cx + 64, cy, cw - 64, 16);
				cy += 20;
				add(new Switch("Send at once", () -> work.send, v -> work.send = v)
					.desc("On: a click sends the command.\nOff: a click only writes it into the input field\n(e.g. \"/warp \" to type the rest).")).bounds(cx - 4, cy, cw + 8, 18);
				add(new Button("Cancel", this::close)).bounds(x + pw - 8 - 124, y + ph - 24, 60, 18);
				add(new Button("Save", () -> {
					String cmd = command.text();
					if (cmd.isBlank()) return;
					work.label = label.text().strip();
					work.command = work.send ? cmd.strip() : cmd;
					List<QuickCommand> list = Config.get().commands;
					if (original == null) list.add(work);
					else list.set(list.indexOf(original), work);
					Config.get().save();
					close();
					rebuild();
				}).style(Button.Style.ACCENT)).bounds(x + pw - 8 - 60, y + ph - 24, 60, 18);
			}
		});
	}

	private int lookPanel(int x, int y, int w) {
		Config c = Config.get();
		Panel p = root.add(new Panel("Look"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Chat as a PoxUI panel", () -> c.panelStyle, v -> c.panelStyle = v,
			"The open chat in a panel, tabs in a side bar on the left.\nOff: the game's chat with the tab row above the input.", true);
		cy = sw(x, cy, w, "New messages as cards", () -> c.cards, v -> c.cards = v,
			"While the chat is closed new messages show as small cards:\nnewest at the bottom, older ones move up.\nOff: the game's chat lines.", false);
		cy = slider(x, cy, w, "At most", 1, 10, 1, () -> c.maxCards, v -> c.maxCards = (int) Math.round(v),
			v -> (int) Math.round(v) + " cards", "More messages push the oldest card out");
		cy = slider(x, cy, w, "Cards stay", 3, 60, 1, () -> c.cardSeconds, v -> c.cardSeconds = (int) Math.round(v),
			v -> (int) Math.round(v) + " s", "How long a card stays");
		cy = slider(x, cy, w, "Card size", 50, 200, 10, () -> c.cardScale, v -> c.cardScale = (int) Math.round(v),
			v -> (int) Math.round(v) + " %", "Bigger or smaller cards (100 % = chat text size)");
		cy = slider(x, cy, w, "Card background", 0, 100, 5, () -> c.cardOpacity, v -> c.cardOpacity = (int) Math.round(v),
			v -> (int) Math.round(v) + " %", "How solid the card background is (0 % = only the text)");
		cy = sw(x, cy, w, "Cards as wide as the chat", () -> c.cardFullWidth, v -> c.cardFullWidth = v,
			"On: every card is as wide as the chat. Off: as wide as its text.", false);
		cy = sw(x, cy, w, "Tabs on the HUD", () -> c.hudTabs, v -> c.hudTabs = v,
			"While the chat is closed, tabs show under it with their new lines,\nso you see at once where something came in.", false);
		cy = sw(x, cy, w, "  Only tabs with new lines", () -> c.hudTabsOnlyNew, v -> c.hudTabsOnlyNew = v,
			"On: only tabs with new lines (and the open tab). Off: all tabs.", false);
		cy = sw(x, cy, w, "  \"All\" among them", () -> c.hudShowAll, v -> c.hudShowAll = v,
			"Which other tabs show: \"Show on the HUD\" in each tab's editor.", false);
		cy = slider(x, cy, w, "  At most", 1, 30, 1, () -> c.hudTabsMax, v -> c.hudTabsMax = (int) Math.round(v),
			v -> (int) Math.round(v) + " tabs", "More tabs show as \"+N\"; tabs that do not fit go into a new row");
		cy = sw(x, cy, w, "Animations", () -> c.animations, v -> c.animations = v,
			"Cards move up calmly and fade (off: they jump to their place)", false);
		cy = sw(x, cy, w, "Ignore other chat mods", () -> c.ignoreOtherChatMods, v -> c.ignoreOtherChatMods = v,
			"Other mods can't move or animate PoxChat's panel and cards\n(e.g. new lines sliding in). Off: their effects apply.", false);
		cy = sw(x, cy, w, "Brighten dark colours", () -> c.brighten, v -> c.brighten = v,
			"Names and texts in very dark colours are lifted so they read well on the dark chat (new lines)", false);
		cy += 2;
		return finish(p, x, y, w, cy);
	}

	private int highlightPanel(int x, int y, int w) {
		Config c = Config.get();
		Panel p = root.add(new Panel("Highlight"));
		int cy = y + 22;
		String me = ChatLogic.myName();
		cy = sw(x, cy, w, "Highlight mentions", () -> c.highlight, v -> c.highlight = v,
			"Colours your name and keywords in other players' lines", true);
		cy = sw(x, cy, w, "Your name" + (me == null ? "" : " (" + me + ")"), () -> c.highlightName, v -> c.highlightName = v,
			"Your Minecraft name counts as a keyword", true);
		cy = label(x, cy, w, "Keywords (comma between them)");
		TextBox kw = root.add(new TextBox(this, String.join(", ", c.keywords), 400).placeholder("e.g. shiny, Rayquaza, trade"));
		kw.onChange(v -> {
			c.keywords = new ArrayList<>(Arrays.stream(v.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList());
			c.save();
			ChatLogic.settingsChanged();
		});
		kw.bounds(x + 8, cy, w - 16, 16);
		cy += 20;
		root.add(new Panel.Text("Colour", Theme.TEXT)).bounds(x + 8, cy + 5, 60, 10);
		int sx = x + w - 8 - COLORS.length * 14;
		for (int i = 0; i < COLORS.length; i++) {
			int col = COLORS[i];
			root.add(new Swatch(col, () -> c.highlightColor == col, () -> {
				c.highlightColor = col;
				c.save();
			})).bounds(sx + i * 14, cy + 3, 12, 12);
		}
		cy += ROW;
		cy = sw(x, cy, w, "Colour bar left of the line", () -> c.highlightBar, v -> c.highlightBar = v,
			"The game's own line marker in the highlight colour", false);
		cy = sw(x, cy, w, "Sound", () -> c.highlightSound, v -> c.highlightSound = v, "A soft ping when you are mentioned", false);
		cy = slider(x, cy, w, "Volume", 0, 100, 5, () -> c.soundVolume, v -> c.soundVolume = (int) Math.round(v),
			v -> (int) Math.round(v) + "%", "Volume of the ping");
		cy += 2;
		return finish(p, x, y, w, cy);
	}

	private int notifyPanel(int x, int y, int w) {
		Config c = Config.get();
		Panel p = root.add(new Panel("Windows notifications"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Notify while the game is in the background", () -> c.notify, v -> c.notify = v,
			"Only when Minecraft is not the active window", false);
		cy = sw(x, cy, w, "Someone writes your name", () -> c.notifyName, v -> c.notifyName = v, null, false);
		cy = sw(x, cy, w, "Private message", () -> c.notifyPrivate, v -> c.notifyPrivate = v, null, false);
		cy = sw(x, cy, w, "Your keywords", () -> c.notifyKeywords, v -> c.notifyKeywords = v, null, false);
		cy = sw(x, cy, w, "Show the message text", () -> c.notifyShowText, v -> c.notifyShowText = v,
			"Off: only who wrote, not what", false);
		cy = sw(x, cy, w, "Flash the taskbar button", () -> c.notifyFlash, v -> c.notifyFlash = v, null, false);
		root.add(new Button("Test", Notifier::test).withIcon(Icon.BELL).tip("Shows a notification now"))
			.bounds(x + w - 8 - 60, cy + 2, 60, 16);
		cy += 24;
		return finish(p, x, y, w, cy);
	}

	private int historyPanel(int x, int y, int w) {
		Config c = Config.get();
		Panel p = root.add(new Panel("History"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Keep a chat history", () -> c.history, v -> c.history = v,
			"Every line is saved per server and can be searched (also after a restart)", false);
		cy = slider(x, cy, w, "Keep for", 1, 30, 1, () -> c.historyDays, v -> c.historyDays = (int) Math.round(v),
			v -> (int) Math.round(v) + (Math.round(v) == 1 ? " day" : " days"), "Older days are deleted");
		cy = sw(x, cy, w, "Also keep hidden lines", () -> c.historyKeepHidden, v -> c.historyKeepHidden = v,
			"Lines your spam rules hide still go into the history", false);
		int bw = (w - 16 - 4) / 2;
		root.add(new Button("Open history", () -> client.setScreen(new HistoryScreen(this))).withIcon(Icon.SEARCH)
			.style(Button.Style.ACCENT)).bounds(x + 8, cy + 2, bw, 18);
		root.add(new Button("Delete all...", () -> openPopup(Dialogs.confirm("Delete the chat history?",
			"Every saved line of every server is deleted.", null, "Delete", () -> History.delete(null))))
			.style(Button.Style.DANGER).withIcon(Icon.TRASH)).bounds(x + 8 + bw + 4, cy + 2, bw, 18);
		cy += 26;
		return finish(p, x, y, w, cy);
	}

	private int interfacePanel(int x, int y, int w) {
		Config c = Config.get();
		Panel p = root.add(new Panel("Interface"));
		int cy = y + 22;
		cy = sw(x, cy, w, "Tooltips", () -> c.tooltips, v -> { c.tooltips = v; PoxChat.applyUiSettings(); }, null, false);
		cy = sw(x, cy, w, "Click sounds", () -> c.sounds, v -> { c.sounds = v; PoxChat.applyUiSettings(); }, null, false);
		cy = sw(x, cy, w, "Hover sounds", () -> c.hoverSounds, v -> { c.hoverSounds = v; PoxChat.applyUiSettings(); }, null, false);
		cy += 4;
		return finish(p, x, y, w, cy);
	}

	// ------------------------------------------------------------- helpers

	private int finish(Panel p, int x, int y, int w, int cy) {
		p.bounds(x, y, w, cy - y);
		root.children.remove(p);
		root.children.add(0, p);
		return cy;
	}

	private int label(int x, int cy, int w, String text) {
		root.add(new Panel.Text(text, Theme.TEXT_DIM)).bounds(x + 8, cy + 2, w - 16, 10);
		return cy + 12;
	}

	/** @param chat true: what the chat shows changes, so it is rebuilt */
	private int sw(int x, int cy, int w, String label, BooleanSupplier get, Consumer<Boolean> set, String tip, boolean chat) {
		Switch s = root.add(new Switch(label, get, v -> {
			set.accept(v);
			if (chat) PoxChat.changed();
			else Config.get().save();
			ChatLogic.settingsChanged();
		}));
		if (tip != null) s.desc(tip);
		s.bounds(x + 4, cy, w - 8, ROW);
		return cy + ROW;
	}

	private int slider(int x, int cy, int w, String label, double min, double max, double step,
					   java.util.function.DoubleSupplier get, java.util.function.DoubleConsumer set,
					   java.util.function.DoubleFunction<String> fmt, String tip) {
		Slider s = root.add(new Slider(label, min, max, step, get, set));
		s.fmt(fmt);
		s.onRelease = () -> Config.get().save();
		s.tip(label + "\n" + tip);
		s.bounds(x + 8, cy, w - 16, SL);
		return cy + SL + GAP;
	}

	// ------------------------------------------------------------- frame

	@Override
	protected void renderOverlay(DrawContext g, int mx, int my, float delta) {
		Gfx.fill(g, 0, 0, width, TITLE_H, Theme.BG);
		titleBar.render(g, mx, my, delta);
		int sy = height - STATUS_H;
		Gfx.fill(g, 0, sy, width, STATUS_H, Theme.PANEL);
		Gfx.fill(g, 0, sy, width, 1, Theme.PANEL_BORDER);
		Gfx.text(g, Gfx.trim("Changes are saved immediately", width / 2), 8, sy + 4, Theme.TEXT_MUTED);
		Gfx.textRight(g, fromChat ? "Esc: back to the chat" : "Esc: back", width - 8, sy + 4, Theme.TEXT_MUTED);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
		if (!hasPopup() && contentH > height - TITLE_H - STATUS_H - 16) {
			Comp hit = root.hovered(mx, my);
			if (!(hit instanceof Slider) && !(hit instanceof ListView)) {
				scrollY -= (int) Math.signum(vertical) * 20;
				int sel = tabList == null ? -1 : tabList.selected;
				rebuild();
				if (tabList != null) tabList.selected = sel;
				return true;
			}
		}
		return super.mouseScrolled(mx, my, horizontal, vertical);
	}

	@Override
	public boolean mouseClicked(double mx, double my, int button) {
		if (!hasPopup() && (my < TITLE_H || my >= height - STATUS_H)) return true;
		return super.mouseClicked(mx, my, button);
	}

	@Override
	public void close() {
		Config.get().save();
		client.setScreen(fromChat ? new ChatScreen("") : parent);
	}

	/** Colour choice. */
	private static class Swatch extends Comp {
		final int color;
		final BooleanSupplier on;
		final Runnable pick;

		Swatch(int color, BooleanSupplier on, Runnable pick) {
			this.color = color;
			this.on = on;
			this.pick = pick;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			boolean sel = on.getAsBoolean();
			Gfx.box(g, x, y, w, h, 0xFF000000 | color, sel ? Theme.WHITE : over(mx, my) ? Theme.TEXT_DIM : Theme.PANEL_BORDER);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return false;
			pick.run();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}
	}
}

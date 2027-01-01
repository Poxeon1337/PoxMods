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
import dev.pox.poxchat.ui.ListView;
import dev.pox.poxchat.ui.Opts;
import dev.pox.poxchat.ui.Panel;
import dev.pox.poxchat.ui.SettingsView;
import dev.pox.poxchat.ui.Switch;
import dev.pox.poxchat.ui.TextBox;
import dev.pox.poxchat.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

/** PoxChat settings (PoxUI settings window, Stage or Pause menu look). Every change is saved immediately. */
public class SettingsScreen extends SettingsView {
	private static final int[] COLORS = {0xFFD54F, 0xFF8A65, 0xF06292, 0xBA68C8, 0x64B5F6, 0x4DD0E1, 0x81C784, 0xFFFFFF};
	private static final String[] COLOR_NAMES = {"Yellow", "Orange", "Pink", "Purple", "Blue", "Cyan", "Green", "White"};

	private final boolean fromChat;
	private ListView tabList, cmdList;

	public SettingsScreen(Screen parent) {
		this(parent, false);
	}

	private SettingsScreen(Screen parent, boolean fromChat) {
		super("PoxChat", "poxchat", Icon.CHAT, parent);
		this.fromChat = fromChat;
	}

	/** "+ Command" in the chat: the settings with the new-button editor open at once. */
	public static void openAddCommand() {
		SettingsScreen s = new SettingsScreen(null, true);
		MinecraftClient.getInstance().setScreen(s);
		s.editCommand(null);
	}

	/** From the chat's tab bar: Esc goes back to the chat. */
	public static void openFromChat() {
		MinecraftClient.getInstance().setScreen(new SettingsScreen(null, true));
	}

	@Override
	protected void save() {
		PoxChat.changed();
	}

	@Override
	protected String subtitle() {
		return fromChat ? "Esc: back to the chat" : null;
	}

	@Override
	protected void onEscape() {
		close();
	}

	@Override
	public void close() {
		Config.get().save();
		MinecraftClient.getInstance().setScreen(fromChat ? new ChatScreen("") : parent);
	}

	private static int colorIndex(int c) {
		for (int i = 0; i < COLORS.length; i++) if (COLORS[i] == c) return i;
		return 0;
	}

	@Override
	protected void define(Opts o) {
		Config c = Config.get();
		// ---------------------------------------------------------------- tabs
		o.cat("Chat tabs", Icon.LIST, "Tabs above the chat that show only some lines.");
		o.toggle("Tabs above the chat", () -> c.tabs, v -> c.tabs = v, true)
			.tip("A row of tabs above the open chat. Click a tab to see only its lines. Right click or the gear: these settings.");
		o.toggle("Tabs side by side", () -> c.tabsTop, v -> c.tabsTop = v, false).enabledIf(() -> c.tabs)
			.tip("In the PoxUI panel: the tabs in rows under the chat lines instead of a list on the left.");
		o.custom("Your tabs", (v, cc, x, y, w) -> {
			int keep = tabList == null ? -1 : tabList.selected;
			tabList = cc.add(new ListView());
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
			tabList.selected = keep;
			tabList.onActivate = r -> edit((ChatTab) r.data);
			int lh = Math.min(5, Math.max(3, rows.size())) * 22 + 2;
			tabList.bounds(x, y, w, lh);
			int cy = y + lh + 4, bw = (w - 4 * 4) / 5;
			cc.add(new Button("Add", () -> edit(null)).withIcon(Icon.PLUS).tip("New tab")).bounds(x, cy, bw, 16);
			cc.add(new Button("Edit", () -> edit(selected())).withIcon(Icon.EDIT).enabledWhen(() -> selected() != null)
				.tip("Edit the selected tab (or double click it)")).bounds(x + (bw + 4), cy, bw, 16);
			cc.add(new Button(Icon.UP, () -> move(-1)).enabledWhen(() -> selected() != null).tip("Move left")).bounds(x + 2 * (bw + 4), cy, bw, 16);
			cc.add(new Button(Icon.DOWN, () -> move(1)).enabledWhen(() -> selected() != null).tip("Move right")).bounds(x + 3 * (bw + 4), cy, bw, 16);
			cc.add(new Button(Icon.TRASH, () -> {
				ChatTab t = selected();
				if (t == null) return;
				openPopup(Dialogs.confirm("Delete tab?", "\"" + t.name + "\" and its rules are removed.", null, "Delete", () -> {
					c.tabList.remove(t);
					PoxChat.changed();
					rebuild();
				}));
			}).style(Button.Style.DANGER).enabledWhen(() -> selected() != null).tip("Delete the selected tab")).bounds(x + 4 * (bw + 4), cy, w - 4 * (bw + 4), 16);
			cy += 20;
			cc.add(new Switch("On / off: selected tab", () -> selected() != null && selected().enabled, s -> {
				ChatTab t = selected();
				if (t != null) t.enabled = s;
				PoxChat.changed();
			}).desc("Switch the selected tab off without deleting it")).bounds(x - 4, cy, w + 8, 18);
			return cy + 18 - y;
		}).tip("Your tabs with their rules. Double click a tab to edit it.");
		o.toggle("Left / Right switch tabs", () -> c.arrowTabs, v -> c.arrowTabs = v, true)
			.tip("While the input field is empty, arrow left goes to the tab above, arrow right to the tab below.");
		o.toggle("Ctrl + Up / Down switch tabs", () -> c.ctrlArrowTabs, v -> c.ctrlArrowTabs = v, false)
			.tip("Ctrl with arrow up / down goes to the previous / next tab (arrow up alone stays the sent-message history).").adv();
		o.toggle("Closed chat shows the open tab", () -> c.closedChatShowsTab, v -> c.closedChatShowsTab = v, true)
			.tip("On: the chat on the screen while playing shows the open tab too. Off: it always shows everything.");
		o.toggle("Count new lines on tabs", () -> c.unreadCounts, v -> c.unreadCounts = v, true).tip("Small number next to tabs that got new lines.");
		o.toggle("A tab for each private chat partner", () -> c.partnerTabs, v -> {
				c.partnerTabs = v;
				if (!v) ChatLogic.closeAllPartnerTabs();
			}, true)
			.tip("Someone writes you privately (or you them): a tab with their name appears; what you type there goes \"/msg name\".")
			.details("It appears after \"Private\". Close it with the x on the tab or a middle click.", "Turn it off if you rarely write privately.");
		o.slider("At most", 1, 10, 1, () -> c.maxPartnerTabs, v -> c.maxPartnerTabs = (int) Math.round(v), 5)
			.fmt(v -> (int) Math.round(v) + " partner tabs").enabledIf(() -> c.partnerTabs).tip("The oldest partner tab closes when a new one opens.");
		o.toggle("Time in front of new lines", () -> c.timestamps, v -> c.timestamps = v, true)
			.tip("[HH:mm] of your PC clock in front of every new line, to see what you missed.");
		// ---------------------------------------------------------------- spam
		o.toggle("Right click copies lines", () -> c.copyMenu, v -> c.copyMenu = v, true)
			.tip("Right click on a chat line opens a small menu:\ncopy the message, only its text or the name.");
		o.cat("Spam", Icon.FILTER, "Repeated lines and lines you never want to see.");
		o.toggle("Merge repeated lines", () -> c.collapse, v -> c.collapse = v, true)
			.tip("The same line again (e.g. shop ads) replaces the earlier one and gets a counter: \"... x3\".");
		o.slider("Merge within", 1, 60, 1, () -> c.collapseMinutes, v -> c.collapseMinutes = (int) Math.round(v), 5)
			.fmt(v -> (int) Math.round(v) + " min").enabledIf(() -> c.collapse).tip("How long a line counts as repeated.");
		o.toggle("Hide lines", () -> c.hide, v -> c.hide = v, true).tip("Lines matching your rules are not shown.");
		o.button(c.hideRules.isEmpty() ? "Rules (none yet)" : c.hideRules.size() == 1 ? "Rules (1)" : "Rules (" + c.hideRules.size() + ")", "Edit rules", () -> {
				List<Rule> work = new ArrayList<>();
				for (Rule r : c.hideRules) work.add(r.copy());
				openPopup(new TabEditor(this, work, ed -> {
					c.hideRules = new ArrayList<>(ed.rules());
					PoxChat.changed();
					rebuild();
				}));
			}).enabledIf(() -> c.hide).tip("Text, regex, sender or server badge (e.g. ads).");
		// ---------------------------------------------------------------- look
		o.cat("Look", Icon.BRUSH, "The chat panel, message cards and tabs on the HUD.");
		o.toggle("Chat as a PoxUI panel", () -> c.panelStyle, v -> c.panelStyle = v, true)
			.tip("The open chat in a panel, tabs in a side bar on the left. Off: the game's chat with the tab row above the input.");
		o.toggle("New messages as cards", () -> c.cards, v -> c.cards = v, true)
			.tip("While the chat is closed new messages show as small cards: newest at the bottom, older ones move up.");
		o.slider("Cards at most", 1, 10, 1, () -> c.maxCards, v -> c.maxCards = (int) Math.round(v), 5).fmt(v -> (int) Math.round(v) + " cards")
			.enabledIf(() -> c.cards).tip("More messages push the oldest card out.");
		o.slider("Cards stay", 3, 60, 1, () -> c.cardSeconds, v -> c.cardSeconds = (int) Math.round(v), 10).fmt(v -> (int) Math.round(v) + " s")
			.enabledIf(() -> c.cards).tip("How long a card stays.");
		o.slider("Card size", 50, 200, 10, () -> c.cardScale, v -> c.cardScale = (int) Math.round(v), 100).fmt(v -> (int) Math.round(v) + " %")
			.enabledIf(() -> c.cards).tip("Bigger or smaller cards (100 % = chat text size).").adv();
		o.slider("Card background", 0, 100, 5, () -> c.cardOpacity, v -> c.cardOpacity = (int) Math.round(v), 92).fmt(v -> (int) Math.round(v) + " %")
			.enabledIf(() -> c.cards).tip("How solid the card background is (0 % = only the text).").adv();
		o.toggle("Cards as wide as the chat", () -> c.cardFullWidth, v -> c.cardFullWidth = v, false).enabledIf(() -> c.cards)
			.tip("On: every card is as wide as the chat. Off: as wide as its text.").adv();
		o.toggle("Tabs on the HUD", () -> c.hudTabs, v -> c.hudTabs = v, false)
			.tip("While the chat is closed, tabs show under it with their new lines, so you see at once where something came in.");
		o.toggle("Only tabs with new lines", () -> c.hudTabsOnlyNew, v -> c.hudTabsOnlyNew = v, true).enabledIf(() -> c.hudTabs)
			.tip("On: only tabs with new lines (and the open tab). Off: all tabs.");
		o.toggle("\"All\" among them", () -> c.hudShowAll, v -> c.hudShowAll = v, true).enabledIf(() -> c.hudTabs)
			.tip("Which other tabs show: \"Show on the HUD\" in each tab's editor.").adv();
		o.slider("HUD tabs at most", 1, 30, 1, () -> c.hudTabsMax, v -> c.hudTabsMax = (int) Math.round(v), 10).fmt(v -> (int) Math.round(v) + " tabs")
			.enabledIf(() -> c.hudTabs).tip("More tabs show as \"+N\"; tabs that do not fit go into a new row.").adv();
		o.toggle("Animations", () -> c.animations, v -> c.animations = v, true).tip("Cards move up calmly and fade (off: they jump to their place).");
		o.toggle("Ignore other chat mods", () -> c.ignoreOtherChatMods, v -> c.ignoreOtherChatMods = v, true)
			.tip("Other mods can't move or animate PoxChat's panel and cards. Off: their effects apply.").adv();
		o.toggle("Brighten dark colours", () -> c.brighten, v -> c.brighten = v, true)
			.tip("Names and texts in very dark colours are lifted so they read well on the dark chat (new lines).");
		// ---------------------------------------------------------------- commands
		o.cat("Command buttons", Icon.KEYBOARD, "A row of buttons under the input field of the open chat.");
		o.toggle("Command row in the chat", () -> c.quickBar, v -> c.quickBar = v, true).tip("A row of buttons under the input field of the open chat.");
		o.custom("Your buttons", (v, cc, x, y, w) -> {
			int keep = cmdList == null ? -1 : cmdList.selected;
			cmdList = cc.add(new ListView());
			cmdList.emptyText = "No buttons yet - add one";
			List<ListView.Row> rows = new ArrayList<>();
			for (QuickCommand q : c.commands)
				rows.add(new ListView.Row(q.label()).sub(q.command).data(q).right(q.send ? "sends" : "into the field").color(q.send ? Theme.TEXT : Theme.ACCENT_LIGHT));
			cmdList.setRows(rows);
			cmdList.selected = keep;
			cmdList.rowH = 20;
			cmdList.onActivate = r -> editCommand((QuickCommand) r.data);
			int lh = Math.min(5, Math.max(2, rows.size())) * 20 + 2;
			cmdList.bounds(x, y, w, lh);
			int cy = y + lh + 4, bw = (w - 4 * 4) / 5;
			cc.add(new Button("Add", () -> editCommand(null)).withIcon(Icon.PLUS).tip("New button")).bounds(x, cy, bw, 16);
			cc.add(new Button("Edit", () -> editCommand(selectedCmd())).withIcon(Icon.EDIT).enabledWhen(() -> selectedCmd() != null)).bounds(x + (bw + 4), cy, bw, 16);
			cc.add(new Button(Icon.UP, () -> moveCmd(-1)).enabledWhen(() -> selectedCmd() != null).tip("Move up")).bounds(x + 2 * (bw + 4), cy, bw, 16);
			cc.add(new Button(Icon.DOWN, () -> moveCmd(1)).enabledWhen(() -> selectedCmd() != null).tip("Move down")).bounds(x + 3 * (bw + 4), cy, bw, 16);
			cc.add(new Button(Icon.TRASH, () -> {
				QuickCommand q = selectedCmd();
				if (q == null) return;
				openPopup(Dialogs.confirm("Delete button?", "\"" + q.label() + "\" is removed.", null, "Delete", () -> {
					c.commands.remove(q);
					c.save();
					rebuild();
				}));
			}).style(Button.Style.DANGER).enabledWhen(() -> selectedCmd() != null).tip("Delete the selected button")).bounds(x + 4 * (bw + 4), cy, w - 4 * (bw + 4), 16);
			return cy + 16 - y;
		}).enabledIf(() -> c.quickBar).tip("Your command buttons. Double click one to edit it.");
		// ---------------------------------------------------------------- highlight
		o.cat("Highlight", Icon.STAR, "Your name and keywords in other players' lines.");
		String me = ChatLogic.myName();
		o.toggle("Highlight mentions", () -> c.highlight, v -> c.highlight = v, true).tip("Colours your name and keywords in other players' lines.");
		o.toggle("Your name" + (me == null ? "" : " (" + me + ")"), () -> c.highlightName, v -> c.highlightName = v, true).enabledIf(() -> c.highlight)
			.tip("Your Minecraft name counts as a keyword.");
		o.custom("Keywords (comma between them)", (v, cc, x, y, w) -> {
			TextBox kw = cc.add(new TextBox(this, String.join(", ", c.keywords), 400).placeholder("e.g. shiny, Rayquaza, trade"));
			kw.onChange(s -> {
				c.keywords = new ArrayList<>(Arrays.stream(s.split(",")).map(String::strip).filter(t -> !t.isEmpty()).toList());
				c.save();
				ChatLogic.settingsChanged();
			});
			kw.bounds(x, y, w, 16);
			return 16;
		}).tip("Words that are highlighted like your name.");
		o.color("Colour", COLORS, COLOR_NAMES, () -> colorIndex(c.highlightColor), i -> c.highlightColor = COLORS[i], 0)
			.enabledIf(() -> c.highlight).tip("The colour of highlighted words.");
		o.toggle("Colour bar left of the line", () -> c.highlightBar, v -> c.highlightBar = v, true).enabledIf(() -> c.highlight)
			.tip("The game's own line marker in the highlight colour.");
		o.toggle("Sound", () -> c.highlightSound, v -> c.highlightSound = v, true).tip("A soft ping when you are mentioned.");
		o.slider("Volume", 0, 100, 5, () -> c.soundVolume, v -> c.soundVolume = (int) Math.round(v), 70).fmt(v -> (int) Math.round(v) + " %")
			.enabledIf(() -> c.highlightSound).tip("Volume of the ping.");
		// ---------------------------------------------------------------- notifications
		o.cat("Notifications", Icon.BELL, "Windows notifications while the game is in the background.");
		o.toggle("Notify while the game is in the background", () -> c.notify, v -> c.notify = v, true).tip("Only when Minecraft is not the active window.");
		o.toggle("Someone writes your name", () -> c.notifyName, v -> c.notifyName = v, true).enabledIf(() -> c.notify).tip("A notification when someone writes your name.");
		o.toggle("Private message", () -> c.notifyPrivate, v -> c.notifyPrivate = v, true).enabledIf(() -> c.notify).tip("A notification for private messages.");
		o.toggle("Your keywords", () -> c.notifyKeywords, v -> c.notifyKeywords = v, true).enabledIf(() -> c.notify).tip("A notification when one of your keywords comes.");
		o.toggle("Show the message text", () -> c.notifyShowText, v -> c.notifyShowText = v, true).enabledIf(() -> c.notify).tip("Off: only who wrote, not what.");
		o.toggle("Windows pop-up (PowerShell)", () -> c.notifyToast, v -> c.notifyToast = v, true).enabledIf(() -> c.notify)
			.tip("The message pop-up in the corner of Windows. It is shown through PowerShell.\nOff: no pop-up and no PowerShell, only the taskbar flash.");
		o.toggle("Flash the taskbar button", () -> c.notifyFlash, v -> c.notifyFlash = v, true).enabledIf(() -> c.notify).tip("The taskbar button blinks.");
		o.button("Test", "Test", Notifier::test).tip("Shows a notification now.");
		// ---------------------------------------------------------------- history
		o.cat("History", Icon.CLOCK, "Every line saved per server, searchable after a restart.");
		o.toggle("Keep a chat history", () -> c.history, v -> c.history = v, true).tip("Every line is saved per server and can be searched (also after a restart).");
		o.slider("Keep for", 1, 30, 1, () -> c.historyDays, v -> c.historyDays = (int) Math.round(v), 30)
			.fmt(v -> (int) Math.round(v) + (Math.round(v) == 1 ? " day" : " days")).enabledIf(() -> c.history).tip("Older days are deleted.");
		o.toggle("Also keep hidden lines", () -> c.historyKeepHidden, v -> c.historyKeepHidden = v, true).enabledIf(() -> c.history)
			.tip("Lines your spam rules hide still go into the history.").adv();
		o.button("Open history", "Open", () -> client.setScreen(new HistoryScreen(this))).tip("Search the saved lines.");
		o.button("Delete all history", "Delete all", () -> openPopup(Dialogs.confirm("Delete the chat history?",
			"Every saved line of every server is deleted.", null, "Delete", () -> History.delete(null)))).danger().adv()
			.tip("Deletes every saved line of every server (asks first).");
		o.interfaceCat(() -> c.tooltips, v -> { c.tooltips = v; PoxChat.applyUiSettings(); }, () -> c.sounds, v -> { c.sounds = v; PoxChat.applyUiSettings(); },
			() -> c.hoverSounds, v -> { c.hoverSounds = v; PoxChat.applyUiSettings(); });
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

}

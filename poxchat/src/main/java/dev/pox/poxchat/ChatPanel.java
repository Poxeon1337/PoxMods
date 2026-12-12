package dev.pox.poxchat;

import dev.pox.poxchat.mixin.ChatHudAccess;
import dev.pox.poxchat.mixin.ChatScreenAccess;
import dev.pox.poxchat.screen.SettingsScreen;
import dev.pox.poxchat.ui.Gfx;
import dev.pox.poxchat.ui.Icon;
import dev.pox.poxchat.ui.KScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.gui.hud.MessageIndicator;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * PoxChat's own look (owner's choice of the design drafts): the open chat as a PoxUI panel with the tabs in a side
 * bar (draft C), the closed chat as small cards, newest at the bottom, older ones moving up and leaving after a time
 * or when there are too many (draft 2). Drawn inside the chat's own render method in the chat's coordinates, so mods
 * that move or scale the chat (PoxHud's "Move HUD") take it along; mouse positions go through the chat's own
 * conversion, so links and hover texts in lines keep working. In a HUD editor ("Move HUD") the panel is shown as a
 * preview (no own clicks), so the chat is placed as it will look.
 */
public final class ChatPanel {
	private ChatPanel() {}

	/** Width of the side bar in chat units; the lines move right by this much. */
	private static final int SIDE = 92, HEADER = 13, ROW = 12;
	private static final int PANEL = 0xEB17191D, BORDER = 0xFF30343B, HOVER = 0xFF272B32, ACCENT = 0xFF3B82F6,
		SELECTED = 0xFF1B3A6F, INPUT = 0xF2101114, TEXT = 0xFFE6E8EB, DIM = 0xFFA3A9B2, MUTED = 0xFF6B717B, WHITE = 0xFFFFFFFF;

	private record Hit(String tab, float x0, float y0, float x1, float y1, boolean closable) {
		boolean in(double x, double y) {
			return x >= x0 && x < x1 && y >= y0 && y < y1;
		}
	}

	private static final List<Hit> hits = new ArrayList<>();
	private static boolean shown;

	// ------------------------------------------------------------------ when

	private static boolean editor() {
		return dev.pox.poxchat.core.PoxHud.isEditorOpen();
	}

	/** The open chat is PoxChat's panel. */
	public static boolean openActive() {
		Config c = Config.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		return c.panelStyle && mc.currentScreen instanceof ChatScreen && !editor();
	}

	/** How far the lines of the open chat move right (chat units): room for the side bar. */
	/** Chat units the panel is moved up by (tabs under the lines need more room than there is), 0 = none. */
	private static float liftChat;

	/**
	 * The lift in chat rows, taken off toChatLineY's result: in rows it does not matter whether a mod that moves or
	 * scales the chat (PoxHud) converts the mouse before or after (a screen-pixel offset was wrong for a scaled chat:
	 * clicks hit the row above).
	 */
	public static double liftRows(int lineHeight) {
		return openActive() && lineHeight > 0 ? liftChat / lineHeight : 0;
	}

	public static double shift() {
		return openActive() && Config.get().tabs && !Config.get().tabsTop ? SIDE : 0;
	}

	/**
	 * Draws the chat (called at the start of ChatHud.render).
	 * @return true if PoxChat drew it (the vanilla drawing is skipped)
	 */
	// ------------------------------------------------------------------ guard against other chat mods' shifts

	/** The chat's place as PoxHud ("Move HUD") leaves it, before other mods' wraps (see ChatGuardMixin). */
	private static Matrix4f hudBase, screenBase;

	public static void guard(DrawContext ctx, Runnable body) {
		Matrix4f before = hudBase;
		hudBase = new Matrix4f(ctx.getMatrices().peek().getPositionMatrix());
		try {
			body.run();
		} finally {
			hudBase = before;
		}
	}

	public static void guardScreen(DrawContext ctx, Runnable body) {
		Matrix4f before = screenBase;
		screenBase = new Matrix4f(ctx.getMatrices().peek().getPositionMatrix());
		try {
			body.run();
		} finally {
			screenBase = before;
		}
	}

	/** Undoes what other mods moved between the guard and PoxChat's drawing (their own push / pop stays theirs). */
	private static void unshift(DrawContext ctx, Matrix4f base) {
		if (base == null || !Config.get().ignoreOtherChatMods) return;
		ctx.getMatrices().peek().getPositionMatrix().set(base);
	}

	public static void unshiftScreen(DrawContext ctx) {
		if (openActive()) unshift(ctx, screenBase);
	}

	public static boolean renderHud(ChatHud hud, DrawContext ctx, int tick, int mouseX, int mouseY, boolean focused) {
		ChatHudAccess a = (ChatHudAccess) hud;
		boolean ours = editor() ? focused && Config.get().panelStyle : focused ? openActive() : Config.get().cards;
		if (ours) unshift(ctx, hudBase);
		if (editor()) {
			// HUD editor ("Move HUD"): the panel as a preview, so it is placed as it will look; no own clicks,
			// the input field stays as the editor has it
			if (!focused || !Config.get().panelStyle) return false;
			drawPanel(hud, ctx, mouseX, mouseY, true);
			return true;
		}
		if (focused) {
			if (!openActive()) return false;
			if (a.poxchat$chatHidden()) return true;
			drawPanel(hud, ctx, mouseX, mouseY, false);
			return true;
		}
		if (Config.get().hudTabs && !a.poxchat$chatHidden()) drawHudTabs(hud, ctx);
		if (!Config.get().cards) return false;
		lastCards = 0;
		if (!a.poxchat$chatHidden()) drawCards(hud, ctx, tick);
		return true;
	}

	/** Tabs on the HUD while the chat is closed (user idea): the open tab and tabs with new lines, above the chat. */
	private static void drawHudTabs(ChatHud hud, DrawContext ctx) {
		Config c = Config.get();
		if (!c.tabs) return;
		float f = (float) hud.getChatScale();
		int k = MathHelper.ceil(hud.getWidth() / f);
		int m = MathHelper.floor((ctx.getScaledWindowHeight() - 40) / f);
		String active = ChatLogic.activeTabName();
		List<String[]> chips = new ArrayList<>();
		int allNew = ChatLogic.unread(ChatTab.ALL);
		if (c.hudShowAll && (!c.hudTabsOnlyNew || active.equals(ChatTab.ALL)))
			chips.add(new String[] {ChatTab.ALL, active.equals(ChatTab.ALL) ? "" : "" + allNew});
		for (ChatTab t : ChatLogic.allTabs()) {
			boolean on = t.name.equals(active);
			// per tab (tab editor): left out of the HUD tabs, the tab itself keeps working
			if (!t.onHud && !on) continue;
			if (c.hudTabsOnlyNew && !on && t.unread == 0) continue;
			chips.add(new String[] {t.name, on || t.unread == 0 ? "" : t.unread > 99 ? "99+" : "" + t.unread});
		}
		if (chips.isEmpty() || c.hudTabsOnlyNew && chips.size() == 1 && chips.get(0)[0].equals(active)) return;
		// at most hudTabsMax chips, the rest as "+N"
		int more = 0;
		if (chips.size() > c.hudTabsMax) {
			more = chips.size() - c.hudTabsMax;
			chips = new ArrayList<>(chips.subList(0, c.hudTabsMax));
		}
		// player feedback: chips that do not fit go into a new row under the others (no cut-off)
		int left = -4, right = k + 8, rowH = 12;
		List<int[]> place = new ArrayList<>(); // x, row, w
		int x = left, row = 0;
		for (String[] ch : chips) {
			String count = ch[1].equals("0") ? "" : ch[1];
			int w = Math.min(right - left, 4 + 11 + Gfx.width(ch[0]) + (count.isEmpty() ? 0 : 3 + Gfx.width(count)) + 4);
			if (x > left && x + w > right) {
				x = left;
				row++;
			}
			place.add(new int[] {x, row, w});
			x += w + 2;
		}
		String plus = more > 0 ? "+" + more : null;
		int plusW = plus == null ? 0 : Gfx.width(plus) + 8;
		if (plus != null && x > left && x + plusW > right) {
			x = left;
			row++;
		}
		int rows = row + 1;
		int y0 = m + 3, maxY = MathHelper.floor(ctx.getScaledWindowHeight() / f) - 2;
		if (y0 + rows * rowH > maxY) y0 = maxY - rows * rowH;
		ctx.getMatrices().push();
		ctx.getMatrices().scale(f, f, 1);
		ctx.getMatrices().translate(4, 0, 50);
		for (int i = 0; i < chips.size(); i++) {
			String[] ch = chips.get(i);
			int[] pl = place.get(i);
			int cx = pl[0], y = y0 + pl[1] * rowH, w = pl[2];
			boolean on = ch[0].equals(active);
			String count = ch[1].equals("0") ? "" : ch[1];
			ctx.fill(cx, y, cx + w, y + 11, on ? SELECTED : fade(PANEL, c.cardOpacity / 100f));
			ChatTab t = ChatLogic.tab(ch[0]);
			Icon icon = ch[0].equals(ChatTab.ALL) ? Icon.LIST : t != null && !t.partnerTab ? iconFor(t) : Icon.USER;
			Gfx.icon(ctx, icon, cx + 3, y + 1, 9, on ? WHITE : DIM, ACCENT);
			String label = Gfx.trim(ch[0], w - 19 - (count.isEmpty() ? 0 : 3 + Gfx.width(count)));
			ctx.drawText(Gfx.font(), label, cx + 15, y + 2, on ? WHITE : TEXT, false);
			if (!count.isEmpty()) ctx.drawText(Gfx.font(), count, cx + 15 + Gfx.width(label) + 3, y + 2, 0xFF34D399, false);
		}
		if (plus != null) {
			int y = y0 + row * rowH;
			ctx.fill(x, y, x + plusW, y + 11, fade(PANEL, c.cardOpacity / 100f));
			ctx.drawText(Gfx.font(), plus, x + 4, y + 2, DIM, false);
		}
		ctx.getMatrices().pop();
	}

	// ------------------------------------------------------------------ open chat: panel with side bar

	private static void drawPanel(ChatHud hud, DrawContext ctx, int mouseX, int mouseY, boolean preview) {
		Config c = Config.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		ChatHudAccess a = (ChatHudAccess) hud;
		float f = (float) hud.getChatScale();
		int k = MathHelper.ceil(hud.getWidth() / f);
		int m = MathHelper.floor((ctx.getScaledWindowHeight() - 40) / f);
		int lh = a.poxchat$lineHeight();
		int n = hud.getVisibleLineCount();
		boolean topTabs = c.tabs && c.tabsTop;
		int side = c.tabs && !topTabs ? SIDE : 0;
		int left = -4, msgX = side, right = side + k + 4;
		int msgBottom = m + 1, msgTop = m - n * lh - 1, headTop = msgTop - HEADER;
		double[] mouse = raw(hud, mouseX, mouseY);

		ctx.getMatrices().push();
		ctx.getMatrices().scale(f, f, 1);
		ctx.getMatrices().translate(4, 0, 0);
		Matrix4f pm = new Matrix4f(ctx.getMatrices().peek().getPositionMatrix());
		float sx = pm.m00(), sy = pm.m11();
		// the side bar (search, command buttons, tabs, settings) can be taller than the lines: the panel grows up
		int searchH = Math.max(12, MathHelper.ceil(13 / sy));
		List<int[]> cmdRects = c.quickBar ? commandLayout(left, right) : List.of();
		int cmdH = cmdRects.isEmpty() ? 0 : cmdRects.get(cmdRects.size() - 1)[3] + 4;
		int partnerCount = (int) ChatLogic.allTabs().stream().filter(t -> t.partnerTab).count();
		int tabCount = 1 + ChatLogic.allTabs().size() - partnerCount;
		int sideH = side == 0 ? 0 : 3 + searchH + 4 + ROW + tabCount * ROW
			+ (partnerCount > 0 ? 3 + ROW + partnerCount * ROW : 0) + 3 + ROW + 2;
		// tabs side by side (owner 2026-12-11: under the lines, above the input field): rows of tab chips, as wide as
		// the panel
		List<Chip> chips = topTabs ? chipLayout(left + 2, right - 2) : List.of();
		int chipH = chips.isEmpty() ? 0 : chips.get(chips.size() - 1).row * (ROW + 2) + ROW + 4;
		int top = topTabs ? headTop - 1 : Math.min(headTop - 1, msgBottom - sideH);
		int inputH = Math.max(8, MathHelper.ceil(14 / sy));
		int chipTop = msgBottom + 1;
		int inputTop = msgBottom + 1 + chipH, inputBottom = inputTop + inputH + 1, bottom = inputBottom + cmdH;
		// tabs under the lines make the panel taller than the room under the chat: the whole panel moves up so the
		// input field and the command row stay on screen (mouse rows follow through liftRows / toChatLineY)
		liftChat = 0;
		if (chipH > 0 && !preview) {
			// measured in the chat's own (unmoved) units, so the lift is the same wherever "Move HUD" puts the chat
			// (a mod that moves the chat sees one fixed size and keeps it on screen itself)
			float over = bottom - (ctx.getScaledWindowHeight() / f - 1);
			if (over > 0) {
				float lift = over;
				ctx.getMatrices().translate(0, -lift, 0);
				pm = new Matrix4f(ctx.getMatrices().peek().getPositionMatrix());
				liftChat = lift;
			}
		}

		// frame, side bar, header, input in crisp screen pixels
		int X0 = sxr(pm, left), X1 = sxr(pm, right), Y0 = syr(pm, top), Y1 = syr(pm, bottom);
		int SX = sxr(pm, left + side), HY = syr(pm, msgTop), IY = syr(pm, inputTop), MB = syr(pm, msgBottom), IB = syr(pm, inputBottom);
		inScreen(ctx, () -> {
			Gfx.box(ctx, X0, Y0, X1 - X0, Y1 - Y0, PANEL, BORDER);
			if (side > 0) ctx.fill(SX, Y0 + 1, SX + 1, IY, BORDER);
			if (chipH > 0) ctx.fill(X0 + 1, MB, X1 - 1, MB + 1, BORDER);
			ctx.fill(side > 0 ? SX + 1 : X0 + 1, HY, X1 - 1, HY + 1, BORDER);
			ctx.fill(X0 + 1, IY - 1, X1 - 1, IY, BORDER);
			ctx.fill(X0 + 1, IY, X1 - 1, cmdH > 0 ? IB : Y1 - 1, INPUT);
			if (cmdH > 0) ctx.fill(X0 + 1, IB, X1 - 1, IB + 1, BORDER);
		});
		// quick commands: a row (or rows) of buttons under the input field, "+" at the end
		List<QuickCommand> cmds = c.commands;
		for (int i = 0; i < cmdRects.size(); i++) {
			int[] r = cmdRects.get(i);
			int ry0 = inputBottom + 2 + r[1], ry1 = inputBottom + 2 + r[3];
			boolean plus = i == cmds.size();
			Hit h = new Hit(plus ? "addcmd" : "cmd:" + i, r[0], ry0, r[2], ry1, false);
			boolean hv = h.in(mouse[0], mouse[1]);
			ctx.fill(r[0], ry0, r[2], ry1, hv ? HOVER : 0xFF1F2227);
			String label = plus ? (cmds.isEmpty() ? "+ Command" : "+") : Gfx.trim(cmds.get(i).label(), r[2] - r[0] - 6);
			int fg = hv ? WHITE : plus ? MUTED : !cmds.get(i).send ? 0xFF7EB0FF : TEXT;
			ctx.drawText(Gfx.font(), label, r[0] + 3, ry0 + 2, fg, false);
			cmdHits.add(h);
		}

		// header: open tab and what it shows
		String active = ChatLogic.activeTabName();
		ChatTab at = ChatLogic.tab(active);
		ctx.drawText(Gfx.font(), active, msgX, headTop + 3, WHITE, false);
		String what = at == null ? "everything" : describe(at);
		int searchW = topTabs ? Math.min(100, Math.max(50, k / 3)) : 0;
		ctx.drawText(Gfx.font(), Gfx.trim(what, k - Gfx.width(active) - 10 - (searchW > 0 ? searchW + 28 : 0)), msgX + Gfx.width(active) + 8, headTop + 3, MUTED, false);

		// lines (same rows as vanilla, so the game's own click / hover detection still matches; the game already
		// wraps them to the chat's width, and only as many rows as fit are drawn)
		List<ChatHudLine.Visible> vis = a.poxchat$visibleMessages();
		int scrolled = a.poxchat$scrolledLines();
		double sp = mc.options.getChatLineSpacing().getValue();
		int textDy = (int) Math.round(-8.0 * (sp + 1.0) + 4.0 * sp);
		// a message wrapped over several rows hovers as a whole: rows of one message share a group number
		// (the newest row of each message carries endOfEntry)
		int rows = Math.max(0, Math.min(n, vis.size() - scrolled));
		int[] group = new int[rows];
		int grp = 0, hoverGroup = -1;
		for (int r = 0; r < rows; r++) {
			if (r > 0 && vis.get(r + scrolled).endOfEntry()) grp++;
			group[r] = grp;
			int y = m - r * lh;
			if (mouse[0] >= msgX - 2 && mouse[0] < right && mouse[1] >= y - lh && mouse[1] < y) hoverGroup = grp;
		}
		for (int r = 0; r < rows; r++) {
			ChatHudLine.Visible v = vis.get(r + scrolled);
			int y = m - r * lh;
			boolean hover = group[r] == hoverGroup;
			if (ChatLogic.isMentionMark(v.indicator())) {
				// mention: a neutral, slightly lighter row and a bar in the highlight colour, so every name colour stays readable
				ctx.fill(msgX - 2, y - lh, right - 1, y, hover ? 0xFF343944 : 0xFF2A2E36);
				ctx.fill(msgX - 2, y - lh, msgX - 1, y, 0xFF000000 | Config.get().highlightColor);
			} else if (hover) ctx.fill(msgX - 2, y - lh, right - 1, y, HOVER);
			ctx.drawText(Gfx.font(), v.content(), msgX, y + textDy, WHITE, false);
		}
		if (vis.size() > n) {
			int track = n * lh, thumb = Math.max(6, track * n / vis.size());
			int pos = (int) ((track - thumb) * (1.0 - (double) scrolled / Math.max(1, vis.size() - n)));
			ctx.fill(right - 2, msgTop + 1 + pos, right - 1, msgTop + 1 + pos + thumb, 0xFF7C8594);
		}

		// side bar: search, command buttons, channels, private partners, settings
		hits.clear();
		hits.addAll(cmdHits);
		cmdHits.clear();
		searchBox = null;
		if (topTabs) {
			chipCenters.clear();
			for (Chip ch : chips) {
				int cy = chipTop + 2 + ch.row * (ROW + 2);
				chip(ctx, ch, cy, active, mouse);
				chipCenters.put(ch.name, new int[] {sxr(pm, (ch.x0 + ch.x1) / 2f), syr(pm, cy + ROW / 2f)});
			}
			// header right: search field, history, settings
			int hy = headTop + 1, hh = Math.max(10, HEADER - 2);
			int gx1 = right - 2, gx0 = gx1 - 12;
			Hit g = new Hit("gear", gx0, hy, gx1, hy + hh, false);
			boolean gh = g.in(mouse[0], mouse[1]);
			if (gh) ctx.fill(gx0, hy, gx1, hy + hh, HOVER);
			Gfx.icon(ctx, Icon.GEAR, gx0 + 2, hy + (hh - 9) / 2, 9, gh ? WHITE : DIM, ACCENT);
			hits.add(g);
			int hx1 = gx0 - 1, hx0 = hx1 - 12;
			Hit hist = new Hit("history", hx0, hy, hx1, hy + hh, false);
			boolean hv = hist.in(mouse[0], mouse[1]);
			if (hv) ctx.fill(hx0, hy, hx1, hy + hh, HOVER);
			Gfx.icon(ctx, Icon.SEARCH, hx0 + 2, hy + (hh - 9) / 2, 9, hv ? WHITE : DIM, ACCENT);
			hits.add(hist);
			int bx1 = hx0 - 2, bx0 = bx1 - searchW;
			ctx.fill(bx0, hy, bx1, hy + hh, INPUT);
			boolean searching = search != null && search.isFocused();
			int frame = searching ? 0xFF7EB0FF : BORDER;
			ctx.fill(bx0, hy, bx1, hy + 1, frame);
			ctx.fill(bx0, hy + hh - 1, bx1, hy + hh, frame);
			ctx.fill(bx0, hy, bx0 + 1, hy + hh, frame);
			ctx.fill(bx1 - 1, hy, bx1, hy + hh, frame);
			if (preview || search == null) ctx.drawText(Gfx.font(), "Search...", bx0 + 3, hy + (hh - 8) / 2, MUTED, false);
			else searchBox = new int[] {sxr(pm, bx0 + 3), syr(pm, hy + (hh - 8) / 2f), sxr(pm, bx1 - 2) - sxr(pm, bx0 + 3)};
		}
		if (side > 0) {
			int y = top + 3;
			// search: a real text field of the chat screen sits on this box (see attach); in a preview only the box
			int bx0 = left + 3, bx1 = left + side - 16;
			ctx.fill(bx0, y, bx1, y + searchH, INPUT);
			boolean searching = search != null && search.isFocused();
			int frame = searching ? 0xFF7EB0FF : BORDER;
			ctx.fill(bx0, y, bx1, y + 1, frame);
			ctx.fill(bx0, y + searchH - 1, bx1, y + searchH, frame);
			ctx.fill(bx0, y, bx0 + 1, y + searchH, frame);
			ctx.fill(bx1 - 1, y, bx1, y + searchH, frame);
			if (preview || search == null) ctx.drawText(Gfx.font(), "Search...", bx0 + 3, y + (searchH - 8) / 2, MUTED, false);
			else {
				searchBox = new int[] {sxr(pm, bx0 + 3), syr(pm, y + (searchH - 8) / 2f), sxr(pm, bx1 - 2) - sxr(pm, bx0 + 3)};
			}
			Hit hist = new Hit("history", left + side - 14, y, left + side - 3, y + searchH, false);
			boolean hh = hist.in(mouse[0], mouse[1]);
			if (hh) ctx.fill(left + side - 14, y, left + side - 3, y + searchH, HOVER);
			Gfx.icon(ctx, Icon.SEARCH, left + side - 13, y + (searchH - 9) / 2, 9, hh ? WHITE : DIM, ACCENT);
			hits.add(hist);
			y += searchH + 4;
			ctx.drawText(Gfx.font(), "CHANNELS", left + 5, y, MUTED, false);
			y += ROW;
			List<ChatTab> partners = new ArrayList<>();
			y = sideRow(ctx, ChatTab.ALL, Icon.LIST, ChatLogic.unread(ChatTab.ALL), false, left, side, y, active, mouse);
			for (ChatTab t : ChatLogic.allTabs()) {
				if (t.partnerTab) {
					partners.add(t);
					continue;
				}
				y = sideRow(ctx, t.name, iconFor(t), t.unread, false, left, side, y, active, mouse);
			}
			if (!partners.isEmpty()) {
				y += 3;
				ctx.drawText(Gfx.font(), "PRIVATE", left + 5, y, MUTED, false);
				y += ROW;
				for (ChatTab t : partners) y = sideRow(ctx, t.name, null, t.unread, true, left, side, y, active, mouse);
			}
			int gy = Math.max(y + 3, msgBottom - ROW);
			{
				Hit g = new Hit("gear", left + 1, gy, left + side, gy + ROW, false);
				if (g.in(mouse[0], mouse[1])) ctx.fill(left + 1, gy, left + side, gy + ROW, HOVER);
				Gfx.icon(ctx, Icon.GEAR, left + 5, gy + 2, 9, g.in(mouse[0], mouse[1]) ? WHITE : DIM, ACCENT);
				ctx.drawText(Gfx.font(), "Settings", left + 18, gy + 2, g.in(mouse[0], mouse[1]) ? WHITE : DIM, false);
				hits.add(g);
			}
		}
		ctx.getMatrices().pop();

		// the input field sits in the panel's bottom row
		if (preview) {
			shown = false;
			return;
		}
		if (search != null) {
			search.visible = searchBox != null;
			if (searchBox != null) {
				search.setX(searchBox[0]);
				search.setY(searchBox[1]);
				search.setWidth(Math.max(10, searchBox[2]));
			}
		}
		if (mc.currentScreen instanceof ChatScreen cs) {
			TextFieldWidget field = ((ChatScreenAccess) cs).poxchat$field();
			if (field != null) {
				int fx = X0 + 4 + (prefixWidth() > 0 ? prefixWidth() + 6 : 0);
				field.setX(fx);
				field.setWidth(Math.max(40, X1 - 4 - fx));
				field.setY(IY + Math.max(1, (IB - 1 - IY - 8) / 2));
				int pw = prefixWidth();
				if (pw > 0) {
					int py = IY + Math.max(1, (IB - 1 - IY - 10) / 2);
					inScreen(ctx, () -> {
						ctx.fill(X0 + 3, py, X0 + 3 + pw + 4, py + 10, ACCENT);
						ctx.drawText(Gfx.font(), prefixLabel(), X0 + 5, py + 1, WHITE, false);
					});
				}
			}
		}
		shown = true;
	}

	/** Command buttons in rows (x0, y0, x1, y1 relative to the first row), the last one is "+". */
	private static List<int[]> commandLayout(int left, int right) {
		List<int[]> out = new ArrayList<>();
		List<QuickCommand> cmds = Config.get().commands;
		int x0 = left + 3, x1 = right - 3, x = x0, y = 0, h = 11;
		for (int i = 0; i <= cmds.size(); i++) {
			boolean plus = i == cmds.size();
			int w = plus ? (cmds.isEmpty() ? Gfx.width("+ Command") + 6 : 11) : Math.min(x1 - x0, Gfx.width(cmds.get(i).label()) + 6);
			if (x > x0 && x + w > x1) {
				x = x0;
				y += h + 2;
			}
			out.add(new int[] {x, y, x + w, y + h});
			x += w + 2;
		}
		return out;
	}

	// ------------------------------------------------------------------ search field

	/** The search field of the open chat screen (a real text field, so typing, selecting and pasting work). */
	private static TextFieldWidget search;
	/** Where the search field goes this frame: screen x, y, width. */
	private static int[] searchBox;

	/** Adds the search field to a chat screen that just opened. */
	public static void attach(ChatScreen screen, List<net.minecraft.client.gui.widget.ClickableWidget> widgets) {
		if (editor() || !Config.get().panelStyle) {
			search = null;
			return;
		}
		TextFieldWidget f = new TextFieldWidget(Gfx.font(), 0, -20, 60, 10, net.minecraft.text.Text.literal("Search the chat")) {
			// only a click puts the focus here: arrow keys / Tab stay with the input field (message history)
			@Override
			public net.minecraft.client.gui.navigation.GuiNavigationPath getNavigationPath(net.minecraft.client.gui.navigation.GuiNavigation navigation) {
				return null;
			}
		};
		f.setDrawsBackground(false);
		f.setMaxLength(100);
		f.setText(ChatLogic.search());
		f.setChangedListener(ChatLogic::setSearch);
		f.setEditableColor(0xE6E8EB);
		f.setPlaceholder(net.minecraft.text.Text.literal("Search...").withColor(0x6B717B));
		f.visible = false;
		widgets.add(f);
		search = f;
	}

	/** Keys while the search field has the focus: Enter / Esc / arrows go back to the input field instead. */
	public static boolean allowKey(ChatScreen screen, int key, int scancode) {
		if (search == null || !search.isFocused()) return !switchTabByKey(screen, key, scancode);
		if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE
			|| key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP || key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN || key == org.lwjgl.glfw.GLFW.GLFW_KEY_TAB) {
			focusInput(screen);
			return false;
		}
		return true;
	}

	/** Left / Right (input empty) and Ctrl + Up / Down go to the previous / next tab, each switchable in the settings. */
	private static boolean switchTabByKey(ChatScreen screen, int key, int scancode) {
		Config c = Config.get();
		if (!c.tabs) return false;
		boolean ctrl = net.minecraft.client.gui.screen.Screen.hasControlDown();
		TextFieldWidget field = ((ChatScreenAccess) screen).poxchat$field();
		int dir = 0;
		if (c.arrowTabs && !ctrl && field != null && field.getText().isEmpty()) {
			// owner: left goes up the tab list, right goes down
			if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT) dir = -1;
			if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT) dir = 1;
		}
		if (c.ctrlArrowTabs && ctrl) {
			if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP) dir = -1;
			if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN) dir = 1;
		}
		// own keys from Options > Controls (not set by default)
		if (PoxChat.prevTab != null && !PoxChat.prevTab.isUnbound() && PoxChat.prevTab.matchesKey(key, scancode)) dir = -1;
		if (PoxChat.nextTab != null && !PoxChat.nextTab.isUnbound() && PoxChat.nextTab.matchesKey(key, scancode)) dir = 1;
		if (dir == 0) return false;
		List<String> names = new ArrayList<>();
		names.add(ChatTab.ALL);
		// same order as the side bar: channels first, private partners at the end
		for (ChatTab t : ChatLogic.allTabs()) if (!t.partnerTab) names.add(t.name);
		for (ChatTab t : ChatLogic.allTabs()) if (t.partnerTab) names.add(t.name);
		int i = Math.max(0, names.indexOf(ChatLogic.activeTabName()));
		ChatLogic.select(names.get(Math.floorMod(i + dir, names.size())));
		return true;
	}

	private static void focusInput(ChatScreen screen) {
		TextFieldWidget field = ((ChatScreenAccess) screen).poxchat$field();
		if (search != null) search.setFocused(false);
		if (field != null) {
			screen.setFocused(field);
			field.setFocused(true);
		}
	}

	/** Runs a command button: send it at once or put it into the input field. */
	private static void runCommand(QuickCommand q) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!(mc.currentScreen instanceof ChatScreen cs) || q.command == null || q.command.isBlank()) return;
		String cmd = q.command;
		if (q.send) {
			String s = cmd.strip();
			mc.inGameHud.getChatHud().addToMessageHistory(s);
			if (mc.player == null) return;
			if (s.startsWith("/")) mc.player.networkHandler.sendChatCommand(s.substring(1));
			else mc.player.networkHandler.sendChatMessage(s);
		} else {
			TextFieldWidget field = ((ChatScreenAccess) cs).poxchat$field();
			if (field == null) return;
			field.setText(cmd);
			focusInput(cs);
		}
	}

	/** What goes in front of typed text in the open tab ("/p", "/msg name"), shown as a chip in the input field. */
	private static String prefixLabel() {
		ChatTab t = ChatLogic.activeTab();
		if (t == null || !t.hasPrefix()) return "";
		String p = t.sendPrefix.strip();
		String partner = ChatLogic.partner();
		return p.replace(ChatTab.PARTNER, partner == null ? "?" : partner);
	}

	private static int prefixWidth() {
		String p = prefixLabel();
		return p.isEmpty() ? 0 : Gfx.width(p);
	}

	/** A tab on the top bar: x range and row (chat units). */
	/** Where each tab chip was drawn last (screen pixels, centre): lets tests click exactly what the player sees. */
	public static final java.util.Map<String, int[]> chipCenters = new java.util.LinkedHashMap<>();

	private record Chip(ChatTab tab, String name, int x0, int x1, int row) {}

	private static int chipWidth(String name, int unread, boolean partner) {
		String count = Config.get().unreadCounts && unread > 0 ? (unread > 99 ? "99+" : String.valueOf(unread)) : null;
		return 6 + (partner ? 6 : 13) + Gfx.width(name) + (count == null ? 0 : Gfx.width(count) + 4) + (partner ? 9 : 0);
	}

	/** Tabs side by side, wrapping into more rows when the panel is too narrow. */
	private static List<Chip> chipLayout(int x0, int x1) {
		List<Chip> out = new ArrayList<>();
		List<ChatTab> list = new ArrayList<>();
		list.add(null);
		for (ChatTab t : ChatLogic.allTabs()) if (!t.partnerTab) list.add(t);
		for (ChatTab t : ChatLogic.allTabs()) if (t.partnerTab) list.add(t);
		int x = x0, row = 0;
		for (ChatTab t : list) {
			String name = t == null ? ChatTab.ALL : t.name;
			int w = Math.min(x1 - x0, chipWidth(name, t == null ? ChatLogic.unread(ChatTab.ALL) : t.unread, t != null && t.partnerTab));
			if (x + w > x1 && x > x0) {
				row++;
				x = x0;
			}
			out.add(new Chip(t, name, x, x + w, row));
			x += w + 2;
		}
		return out;
	}

	private static void chip(DrawContext ctx, Chip ch, int y, String active, double[] mouse) {
		boolean partner = ch.tab != null && ch.tab.partnerTab;
		int unread = ch.tab == null ? ChatLogic.unread(ChatTab.ALL) : ch.tab.unread;
		Hit h = new Hit(ch.name, ch.x0, y, ch.x1, y + ROW, partner);
		boolean on = ch.name.equals(active), hover = h.in(mouse[0], mouse[1]);
		ctx.fill(ch.x0, y, ch.x1, y + ROW, on ? ACCENT : hover ? HOVER : 0xFF1F2227);
		int fg = on || hover ? WHITE : DIM;
		int tx = ch.x0 + 3;
		if (!partner) {
			Gfx.icon(ctx, ch.tab == null ? Icon.LIST : iconFor(ch.tab), tx, y + 2, 9, fg, on ? WHITE : ACCENT);
			tx += 12;
		} else {
			ctx.fill(tx + 1, y + 4, tx + 5, y + 8, unread > 0 ? 0xFF34D399 : MUTED);
			tx += 7;
		}
		String count = Config.get().unreadCounts && !on && unread > 0 ? (unread > 99 ? "99+" : String.valueOf(unread)) : null;
		int room = ch.x1 - tx - 2 - (count == null ? 0 : Gfx.width(count) + 3) - (partner ? 9 : 0);
		ctx.drawText(Gfx.font(), Gfx.trim(ch.name, room), tx, y + 2, fg, false);
		if (count != null) ctx.drawText(Gfx.font(), count, ch.x1 - 3 - Gfx.width(count) - (partner ? 9 : 0), y + 2, on ? WHITE : 0xFF7EB0FF, false);
		if (partner) {
			boolean hc = hover && mouse[0] >= ch.x1 - 10;
			ctx.drawText(Gfx.font(), "x", ch.x1 - 8, y + 2, hc ? 0xFFFF6B6B : hover ? DIM : MUTED, false);
		}
		hits.add(h);
	}

	private static int sideRow(DrawContext ctx, String name, Icon icon, int unread, boolean partner, int left, int side,
							   int y, String active, double[] mouse) {
		Hit h = new Hit(name, left + 1, y, left + side, y + ROW, partner);
		boolean on = name.equals(active), hover = h.in(mouse[0], mouse[1]);
		if (on || hover) ctx.fill(left + 1, y, left + side, y + ROW, on ? ACCENT : HOVER);
		int fg = on || hover ? WHITE : DIM;
		int tx = left + 18;
		if (icon != null) Gfx.icon(ctx, icon, left + 5, y + 2, 9, fg, on ? WHITE : ACCENT);
		else ctx.fill(left + 7, y + 4, left + 11, y + 8, unread > 0 ? 0xFF34D399 : MUTED);
		String count = Config.get().unreadCounts && !on && unread > 0 ? (unread > 99 ? "99+" : String.valueOf(unread)) : null;
		int room = side - 18 - 3 - (count == null ? 0 : Gfx.width(count) + 3) - (partner && hover ? 9 : 0);
		ctx.drawText(Gfx.font(), Gfx.trim(name, room), tx, y + 2, fg, false);
		if (count != null) ctx.drawText(Gfx.font(), count, left + side - 3 - Gfx.width(count) - (partner && hover ? 9 : 0), y + 2, on ? WHITE : 0xFF7EB0FF, false);
		if (partner && hover) {
			boolean hc = mouse[0] >= left + side - 10;
			ctx.drawText(Gfx.font(), "x", left + side - 8, y + 2, hc ? 0xFFFF6B6B : DIM, false);
		}
		hits.add(h);
		return y + ROW;
	}

	private static Icon iconFor(ChatTab t) {
		return switch (t.name) {
			case "Chat" -> Icon.CHAT;
			case "Party" -> Icon.USER;
			case "Private" -> Icon.LOCK;
			case "Server" -> Icon.SERVER;
			case "/ad" -> Icon.TAG;
			case "Raids" -> Icon.BOLT;
			case "Mentions" -> Icon.BELL;
			default -> {
				for (Rule r : t.rules) {
					if (r.not) continue;
					if (r.type == Rule.Type.PRIVATE || r.type == Rule.Type.PARTNER) yield Icon.LOCK;
					if (r.type == Rule.Type.SERVER) yield Icon.SERVER;
					if (r.type == Rule.Type.MENTION) yield Icon.BELL;
				}
				yield Icon.CHAT;
			}
		};
	}

	/** Short line about what a tab shows ("players only, Server and /ad hidden"). */
	private static String describe(ChatTab t) {
		List<String> in = new ArrayList<>(), out = new ArrayList<>();
		for (Rule r : t.rules) {
			String d = r.type == Rule.Type.TAB ? r.value : r.type == Rule.Type.STARTS ? "badge" : r.type.label.toLowerCase();
			(r.not ? out : in).add(d);
		}
		String s = in.isEmpty() ? "everything" : String.join(", ", in.stream().distinct().toList());
		if (!out.isEmpty()) s += " - without " + String.join(", ", out.stream().distinct().toList());
		if (t.hasPrefix()) s += " - writes " + t.sendPrefix.strip();
		return s;
	}

	/** Mouse in the panel's chat coordinates (before the lines' shift). */
	private static double[] raw(ChatHud hud, double mx, double my) {
		ChatHudAccess a = (ChatHudAccess) hud;
		MinecraftClient mc = MinecraftClient.getInstance();
		double f = hud.getChatScale();
		double x = a.poxchat$toChatLineX(mx) + shift();
		double y = (mc.getWindow().getScaledHeight() - 40) / f - a.poxchat$toChatLineY(my) * a.poxchat$lineHeight();
		return new double[] {x, y};
	}

	/** Left click: open a tab (or close a partner tab on its "x"), middle click closes a partner tab, right click / gear: settings. */
	public static boolean click(double mx, double my, int button) {
		if (!shown || !openActive()) return false;
		double[] p = raw(MinecraftClient.getInstance().inGameHud.getChatHud(), mx, my);
		for (Hit h : hits) {
			if (!h.in(p[0], p[1])) continue;
			KScreen.clickSound();
			if (h.tab.equals("history")) {
				MinecraftClient.getInstance().setScreen(new dev.pox.poxchat.screen.HistoryScreen(null, ChatLogic.search()));
				return true;
			}
			if (h.tab.equals("addcmd")) {
				SettingsScreen.openAddCommand();
				return true;
			}
			if (h.tab.startsWith("cmd:") && button == 1) {
				SettingsScreen.openFromChat();
				return true;
			}
			if (h.tab.startsWith("cmd:")) {
				int i = Integer.parseInt(h.tab.substring(4));
				if (i < Config.get().commands.size()) runCommand(Config.get().commands.get(i));
				return true;
			}
			if (h.tab.equals("gear") || button == 1) SettingsScreen.openFromChat();
			else if (h.closable && (button == 2 || p[0] >= h.x1 - 10)) ChatLogic.closePartnerTab(h.tab);
			else ChatLogic.select(h.tab);
			return true;
		}
		return false;
	}

	/** Name of the side bar entry at a mouse position ("gear" for the settings), null for none (changes nothing). */
	public static String tabAt(double mx, double my) {
		if (!shown || !openActive()) return null;
		double[] p = raw(MinecraftClient.getInstance().inGameHud.getChatHud(), mx, my);
		for (Hit h : hits) if (h.in(p[0], p[1])) return h.tab;
		return null;
	}

	private static final List<Hit> cmdHits = new ArrayList<>();

	/** The search field of the open chat screen (null when none). */
	public static TextFieldWidget searchField() {
		return search;
	}

	/** Hides the search field while the panel is off (vanilla look, or a HUD editor). */
	public static void hideIfInactive() {
		if (search != null && !openActive()) search.visible = false;
	}

	public static void closed() {
		shown = false;
		liftChat = 0;
		search = null;
		ChatLogic.setSearch("");
	}

	// ------------------------------------------------------------------ closed chat: cards

	private record Card(List<OrderedText> lines, String tag, int tagColor, boolean strong, int age, String time, ChatHudLine.Visible key) {}

	private static ChatHudLine.Visible newest;
	/** Cards drawn in the last frame (for tests). */
	public static int lastCards;
	private static float lift;
	private static long lastFrame;

	private static void drawCards(ChatHud hud, DrawContext ctx, int tick) {
		Config c = Config.get();
		ChatHudAccess a = (ChatHudAccess) hud;
		float f = (float) hud.getChatScale();
		int k = MathHelper.ceil(hud.getWidth() / f);
		int m = MathHelper.floor((ctx.getScaledWindowHeight() - 40) / f);
		int life = c.cardSeconds * 20;

		// group the visible lines into messages (index 0 = last line of the newest message)
		List<ChatHudLine.Visible> vis = a.poxchat$visibleMessages();
		List<Card> cards = new ArrayList<>();
		List<ChatHudLine.Visible> group = new ArrayList<>();
		for (int i = 0; i < vis.size() && cards.size() < c.maxCards; i++) {
			ChatHudLine.Visible v = vis.get(i);
			if (tick - v.addedTime() >= life) break;
			if (v.endOfEntry() && !group.isEmpty()) {
				cards.add(card(group, tick));
				group = new ArrayList<>();
				if (cards.size() >= c.maxCards) break;
			}
			group.add(v);
		}
		if (!group.isEmpty() && cards.size() < c.maxCards) cards.add(card(group, tick));
		lastCards = cards.size();
		if (cards.isEmpty()) {
			newest = null;
			return;
		}

		// newest card arrives at the bottom, the others move up (calmly, switchable)
		long now = System.nanoTime();
		float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1e9f);
		lastFrame = now;
		int gap = 2;
		Card first = cards.get(0);
		if (newest != null && first.key != newest) lift += height(first) + gap;
		newest = first.key;
		lift = c.animations ? lift * (float) Math.exp(-dt * 12) : 0;
		if (lift < 0.3f) lift = 0;

		ctx.getMatrices().push();
		ctx.getMatrices().scale(f, f, 1);
		ctx.getMatrices().translate(4, 0, 50);
		// card size (settings): scaled around the bottom left corner of the chat
		float cs = c.cardScale / 100f;
		ctx.getMatrices().translate(-4, m, 0);
		ctx.getMatrices().scale(cs, cs, 1);
		ctx.getMatrices().translate(4, -m, 0);
		Matrix4f pm = new Matrix4f(ctx.getMatrices().peek().getPositionMatrix());
		float y = m + lift;
		float op = c.cardOpacity / 100f;
		for (Card cd : cards) {
			int h = height(cd);
			int w = 8;
			for (OrderedText t : cd.lines) w = Math.max(w, Gfx.font().getWidth(t));
			w = Math.min(k + 4, Math.max(w, Gfx.width(cd.tag + "  " + cd.time) + 10) + 10);
			if (c.cardFullWidth) w = k + 4;
			float alpha = Math.min(1f, (cd.age + 1) / 5f) * Math.min(1f, (life - cd.age) / 20f);
			if (alpha <= 0.02f) {
				y -= h + gap;
				continue;
			}
			int top = Math.round(y - h);
			int X0 = sxr(pm, -4), X1 = sxr(pm, -4 + w), Y0 = syr(pm, top), Y1 = syr(pm, top + h);
			int border = cd.strong ? ACCENT : BORDER;
			inScreen(ctx, () -> Gfx.box(ctx, X0, Y0, X1 - X0, Y1 - Y0, fade(PANEL, alpha * op), fade(border, alpha * Math.max(op, 0.5f))));
			ctx.fill(1, top + 3, 4, top + 6, fade(0xFF000000 | cd.tagColor, alpha));
			ctx.drawText(Gfx.font(), cd.tag, 7, top + 2, fade(0xFF000000 | cd.tagColor, alpha), false);
			ctx.drawText(Gfx.font(), cd.time, 7 + Gfx.width(cd.tag) + 6, top + 2, fade(MUTED, alpha), false);
			int ly = top + 12;
			for (OrderedText t : cd.lines) {
				ctx.drawText(Gfx.font(), t, 0, ly, fade(WHITE, alpha), false);
				ly += 9;
			}
			y -= h + gap;
		}
		ctx.getMatrices().pop();
	}

	private static int height(Card c) {
		return 12 + c.lines.size() * 9 + 3;
	}

	private static Card card(List<ChatHudLine.Visible> group, int tick) {
		// group: last line first -> top-down order
		List<OrderedText> lines = new ArrayList<>();
		for (int i = group.size() - 1; i >= 0; i--) lines.add(group.get(i).content());
		String plain = plain(lines);
		String time = "";
		if (plain.length() >= 8 && plain.charAt(0) == '[' && ChatLogic.withoutTime(plain).length() == plain.length() - 8) {
			time = plain.substring(1, 6);
			lines.set(0, skip(lines.get(0), 8));
			plain = plain.substring(8);
		}
		Line l = ChatLogic.analyze(plain);
		Config c = Config.get();
		String tag = "CHAT";
		int color = 0xA3A9B2;
		boolean strong = false;
		if (l.mention) {
			tag = "MENTION";
			color = c.highlightColor;
			strong = true;
		} else if (l.privateMessage) {
			tag = l.partner != null ? "PRIVATE  " + l.partner : "PRIVATE";
			color = 0xE879F9;
			strong = true;
		} else {
			for (ChatTab t : ChatLogic.allTabs()) {
				if (t.partnerTab || t.rules.stream().allMatch(r -> r.not) || !t.matches(l)) continue;
				tag = t.name.toUpperCase();
				color = t.rules.stream().anyMatch(r -> !r.not && r.type == Rule.Type.SERVER) ? 0x60A5FA : 0xA3A9B2;
				break;
			}
		}
		ChatHudLine.Visible newestLine = group.get(0);
		return new Card(lines, tag, color, strong, tick - newestLine.addedTime(), time, newestLine);
	}

	private static String plain(List<OrderedText> lines) {
		StringBuilder b = new StringBuilder();
		for (OrderedText t : lines) {
			t.accept((index, style, cp) -> {
				b.appendCodePoint(cp);
				return true;
			});
		}
		return b.toString();
	}

	/** The text without its first n characters (PoxChat's time, shown in the card's head instead). */
	private static OrderedText skip(OrderedText t, int n) {
		return visitor -> {
			int[] i = {0};
			return t.accept((index, style, cp) -> i[0]++ < n || visitor.accept(index - n, style, cp));
		};
	}

	// ------------------------------------------------------------------ helpers

	private static int fade(int argb, float alpha) {
		int a = Math.round(((argb >>> 24) & 0xFF) * alpha);
		return (Math.max(4, a) << 24) | (argb & 0xFFFFFF);
	}

	private static int sxr(Matrix4f m, float x) {
		return Math.round(x * m.m00() + m.m30());
	}

	private static int syr(Matrix4f m, float y) {
		return Math.round(y * m.m11() + m.m31());
	}

	/** Draws in plain screen (GUI) pixels, whatever transform is active: crisp 1 px frames. */
	private static void inScreen(DrawContext ctx, Runnable r) {
		ctx.getMatrices().push();
		ctx.getMatrices().peek().getPositionMatrix().identity();
		r.run();
		ctx.getMatrices().pop();
	}
}

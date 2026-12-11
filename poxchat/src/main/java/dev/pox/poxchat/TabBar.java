package dev.pox.poxchat;

import dev.pox.poxchat.mixin.ChatHudAccess;
import dev.pox.poxchat.screen.SettingsScreen;
import dev.pox.poxchat.ui.Gfx;
import dev.pox.poxchat.ui.Icon;
import dev.pox.poxchat.ui.KScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * The tabs between the chat and its input field, as wide as the chat. Drawn in the chat's own coordinates, placed
 * through the chat's own mouse conversion (which mods that move or scale the chat change too), so the bar follows
 * such a chat; clicks use the same conversion.
 */
public final class TabBar {
	private TabBar() {}

	private static final int H = 12, GEAR = 12, CLOSE = 7;
	private static final int BG = 0xC0000000, HOVER = 0xD0373C45, ACTIVE = 0xF03B82F6, SEP = 0x40FFFFFF;

	/** One tab (or the gear) on the bar, in chat coordinates; partner tabs have a close box. */
	private record Hit(String tab, int x0, int y0, int x1, int y1, boolean closable) {
		boolean in(double[] p) {
			return p[0] >= x0 && p[0] < x1 && p[1] >= y0 && p[1] < y1;
		}

		boolean inClose(double[] p) {
			return closable && in(p) && p[0] >= x1 - CLOSE - 2;
		}
	}

	private static final List<Hit> hits = new ArrayList<>();
	private static boolean shown;

	private static boolean wanted(ChatHud hud) {
		Config c = Config.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!c.tabs || !(mc.currentScreen instanceof ChatScreen)) return false;
		if (dev.pox.poxchat.core.PoxHud.isEditorOpen()) return false;
		return !((ChatHudAccess) hud).poxchat$chatHidden();
	}

	private record Item(String name, String count, boolean closable) {}

	/**
	 * Drawn by the chat screen after the chat (not inside the chat's own render, so mods that measure the chat's
	 * size - PoxHud's "Move HUD" - do not count the bar). It sits right under the chat lines (as wide as the chat):
	 * tabs flow into as many rows of 12 px as they need; the gear always follows the last tab. Only when the rows
	 * need more room than there is down to the input field does the bar reach up over the chat.
	 * @param fieldY y of the chat input field (its background starts 2 px above)
	 */
	public static void render(DrawContext ctx, int mouseX, int mouseY, int fieldY) {
		ChatHud hud = MinecraftClient.getInstance().inGameHud.getChatHud();
		if (!wanted(hud)) {
			shown = false;
			return;
		}
		Config c = Config.get();
		float f = (float) hud.getChatScale();
		int width = MathHelper.ceil(hud.getWidth() / f);
		// chat drawing coordinates <-> screen: the chat's own mouse conversion (moved / scaled chats too)
		double[] p0 = toChat(hud, 0, 0), p1 = toChat(hud, 1000, 1000);
		double ax = (p1[0] - p0[0]) / 1000.0, ay = (p1[1] - p0[1]) / 1000.0;
		if (Math.abs(ax) < 1e-6 || Math.abs(ay) < 1e-6) return;
		int bottom = (int) Math.floor(p0[1] + ay * (fieldY - 2));
		int chatBottom = MathHelper.floor((ctx.getScaledWindowHeight() - 40) / f) + 1;
		int left = -4, right = width + 8, room = right - left;
		double[] mouse = toChat(hud, mouseX, mouseY);

		String active = ChatLogic.activeTabName();
		List<Item> items = new ArrayList<>();
		items.add(new Item(ChatTab.ALL, null, false));
		for (ChatTab t : ChatLogic.allTabs()) {
			int unread = c.unreadCounts && !t.name.equals(active) ? t.unread : 0;
			items.add(new Item(t.name, unread <= 0 ? null : unread > 99 ? "99+" : String.valueOf(unread), t.partnerTab));
		}
		if (c.unreadCounts && !ChatTab.ALL.equals(active) && ChatLogic.unread(ChatTab.ALL) > 0) {
			int u = ChatLogic.unread(ChatTab.ALL);
			items.set(0, new Item(ChatTab.ALL, u > 99 ? "99+" : String.valueOf(u), false));
		}

		// rows: tabs flow left to right, a tab that does not fit starts a new row; the gear follows the last tab
		int cap = room - GEAR - 1 - 8 - CLOSE - 2;
		List<int[]> place = new ArrayList<>(); // per item: row, x, w
		int row = 0, x = left;
		for (Item it : items) {
			int w = tabWidth(Gfx.trim(it.name, cap), it.count, it.closable);
			if (x > left && x + w > right) {
				row++;
				x = left;
			}
			place.add(new int[] {row, x, w});
			x += w + 1;
		}
		if (x > left && x + GEAR > right) {
			row++;
			x = left;
		}
		int gearRow = row, gearX = x, rows = row + 1;
		// owner: rows keep their own height (they used to stretch over all the room down to the input field, which
		// looked very different with a lower field); the bar sits right under the chat lines
		int rowH = H;
		int top = Math.min(chatBottom, bottom - rows * rowH);

		hits.clear();
		ctx.getMatrices().push();
		ctx.getMatrices().translate(-p0[0] / ax, -p0[1] / ay, 200);
		ctx.getMatrices().scale((float) (1 / ax), (float) (1 / ay), 1);
		ctx.fill(left, top, right, bottom, BG);
		int textDy = (rowH - 8) / 2;
		for (int i = 0; i < items.size(); i++) {
			Item it = items.get(i);
			int[] pl = place.get(i);
			int y0 = top + pl[0] * rowH, x0 = pl[1], w = pl[2];
			Hit h = new Hit(it.name, x0, y0, x0 + w, y0 + rowH, it.closable);
			boolean on = it.name.equals(active), hover = h.in(mouse);
			if (on || hover) ctx.fill(x0, y0, x0 + w, y0 + rowH, on ? ACTIVE : HOVER);
			String label = Gfx.trim(it.name, cap);
			ctx.drawText(Gfx.font(), label, x0 + 4, y0 + textDy, on || hover ? 0xFFFFFFFF : 0xFFA3A9B2, false);
			if (it.count != null) ctx.drawText(Gfx.font(), it.count, x0 + 4 + Gfx.width(label) + 3, y0 + textDy, 0xFF7EB0FF, false);
			if (it.closable && hover) {
				boolean hc = h.inClose(mouse);
				ctx.drawText(Gfx.font(), "x", x0 + w - CLOSE, y0 + textDy, hc ? 0xFFFF6B6B : 0xFFA3A9B2, false);
			}
			ctx.fill(x0 + w, y0 + 2, x0 + w + 1, y0 + rowH - 2, SEP);
			hits.add(h);
		}
		Hit g = new Hit("gear", gearX, top + gearRow * rowH, gearX + GEAR, top + (gearRow + 1) * rowH, false);
		boolean hoverGear = g.in(mouse);
		if (hoverGear) ctx.fill(g.x0, g.y0, g.x1, g.y1, HOVER);
		Gfx.icon(ctx, Icon.GEAR, gearX + 2, g.y0 + (rowH - 9) / 2, 9, hoverGear ? 0xFFFFFFFF : 0xFFA3A9B2, 0xFF3B82F6);
		hits.add(g);
		for (int r = 1; r < rows; r++) ctx.fill(left, top + r * rowH, right, top + r * rowH + 1, SEP);
		ctx.getMatrices().pop();
		shown = true;
	}

	private static int tabWidth(String label, String count, boolean closable) {
		return Gfx.width(label) + 8 + (count == null ? 0 : Gfx.width(count) + 3) + (closable ? CLOSE + 2 : 0);
	}

	/** Mouse position in the chat's drawing coordinates (x from the chat's left edge, y from the screen top). */
	private static double[] toChat(ChatHud hud, double mx, double my) {
		ChatHudAccess a = (ChatHudAccess) hud;
		MinecraftClient mc = MinecraftClient.getInstance();
		double f = hud.getChatScale();
		double x = a.poxchat$toChatLineX(mx);
		double y = (mc.getWindow().getScaledHeight() - 40) / f - a.poxchat$toChatLineY(my) * a.poxchat$lineHeight();
		return new double[] {x, y};
	}

	/** Name of the tab at a mouse position, "gear" for the settings button, null for none (changes nothing). */
	public static String tabAt(double mx, double my) {
		if (!shown || !Config.get().tabs) return null;
		double[] p = toChat(MinecraftClient.getInstance().inGameHud.getChatHud(), mx, my);
		for (Hit h : hits) if (h.in(p)) return h.tab;
		return null;
	}

	/**
	 * Left click: open the tab (or close a partner tab on its "x"), middle click: close a partner tab, right click /
	 * gear: settings.
	 * @return true if the click hit the bar (it is then used up)
	 */
	public static boolean click(double mx, double my, int button) {
		if (!shown || !Config.get().tabs) return false;
		double[] p = toChat(MinecraftClient.getInstance().inGameHud.getChatHud(), mx, my);
		for (Hit h : hits) {
			if (!h.in(p)) continue;
			KScreen.clickSound();
			if (h.tab.equals("gear") || button == 1) SettingsScreen.openFromChat();
			else if (h.closable && (button == 2 || h.inClose(p))) ChatLogic.closePartnerTab(h.tab);
			else ChatLogic.select(h.tab);
			return true;
		}
		return false;
	}
}

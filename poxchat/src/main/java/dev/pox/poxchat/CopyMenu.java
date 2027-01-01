package dev.pox.poxchat;

import dev.pox.poxchat.mixin.ChatHudAccess;
import dev.pox.poxchat.ui.Gfx;
import dev.pox.poxchat.ui.Icon;
import dev.pox.poxchat.ui.KScreen;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import org.lwjgl.glfw.GLFW;

/**
 * Right click on a chat line (open chat, panel or vanilla look): a small menu to copy the message (owner 2027-01-01).
 * A message wrapped over several rows is copied whole, without PoxChat's time stamp.
 */
public final class CopyMenu {
	private CopyMenu() {}

	private record Item(String label, Icon icon, String text) {}

	private static final List<Item> items = new ArrayList<>();
	private static int x, y, w;
	private static final int ROW = 14;

	public static boolean open() {
		return !items.isEmpty();
	}

	public static void close() {
		items.clear();
	}

	/** The whole message under the mouse (rows joined, time stamp taken off), null when the mouse is on no line. */
	public static String messageAt(double mx, double my) {
		ChatHud hud = MinecraftClient.getInstance().inGameHud.getChatHud();
		ChatHudAccess a = (ChatHudAccess) hud;
		int idx = a.poxchat$messageLineIndex(a.poxchat$toChatLineX(mx), a.poxchat$toChatLineY(my));
		List<ChatHudLine.Visible> vis = a.poxchat$visibleMessages();
		if (idx < 0 || idx >= vis.size()) return null;
		// rows of one message: the newest row carries endOfEntry, older rows follow at higher indices
		int end = idx;
		while (end > 0 && !vis.get(end).endOfEntry()) end--;
		int start = idx;
		while (start + 1 < vis.size() && !vis.get(start + 1).endOfEntry()) start++;
		StringBuilder sb = new StringBuilder();
		for (int i = start; i >= end; i--) {
			StringBuilder row = new StringBuilder();
			vis.get(i).content().accept((index, style, cp) -> {
				row.appendCodePoint(cp);
				return true;
			});
			if (sb.length() > 0 && !sb.toString().endsWith(" ") && !row.toString().startsWith(" ")) sb.append(' ');
			sb.append(row);
		}
		return ChatLogic.withoutTime(sb.toString().strip());
	}

	/** Right click: opens the menu over a chat line. True when the click was used. */
	public static boolean rightClick(double mx, double my) {
		close();
		if (!Config.get().copyMenu) return false;
		String plain = messageAt(mx, my);
		if (plain == null || plain.isBlank()) return false;
		Line l = new Line(plain);
		String readable = Line.readable(plain);
		items.add(new Item("Copy message", Icon.COPY, readable));
		if (l.sender != null && l.message != null && !l.message.isBlank()) items.add(new Item("Copy text only", Icon.COPY, Line.readable(l.message)));
		if (l.sender != null) items.add(new Item("Copy name", Icon.USER, l.sender));
		else if (l.partner != null) items.add(new Item("Copy name", Icon.USER, l.partner));
		w = 0;
		for (Item it : items) w = Math.max(w, Gfx.width(it.label) + 24);
		MinecraftClient mc = MinecraftClient.getInstance();
		int sw = mc.getWindow().getScaledWidth(), sh = mc.getWindow().getScaledHeight();
		x = (int) Math.min(mx, sw - w - 2);
		y = (int) Math.min(my, sh - items.size() * ROW - 6);
		KScreen.clickSound();
		return true;
	}

	/** Any click while the menu is open: an item copies, everything else just closes it. Always used. */
	public static boolean click(double mx, double my, int button) {
		if (!open()) return false;
		int i = itemAt(mx, my);
		if (i >= 0 && button == 0) {
			MinecraftClient.getInstance().keyboard.setClipboard(items.get(i).text);
			KScreen.clickSound();
		}
		close();
		return true;
	}

	public static boolean key(int key) {
		if (!open() || key != GLFW.GLFW_KEY_ESCAPE) return false;
		close();
		return true;
	}

	private static int itemAt(double mx, double my) {
		if (mx < x || mx >= x + w || my < y + 3) return -1;
		int i = (int) ((my - y - 3) / ROW);
		return i < items.size() ? i : -1;
	}

	public static void render(DrawContext ctx, int mx, int my) {
		if (!open()) return;
		ctx.getMatrices().push();
		ctx.getMatrices().translate(0, 0, 400);
		int h = items.size() * ROW + 6;
		Gfx.box(ctx, x, y, w, h, 0xF217191D, 0xFF30343B);
		int hover = itemAt(mx, my);
		for (int i = 0; i < items.size(); i++) {
			int ry = y + 3 + i * ROW;
			if (i == hover) ctx.fill(x + 2, ry, x + w - 2, ry + ROW, 0xFF272B32);
			Gfx.icon(ctx, items.get(i).icon, x + 5, ry + 2, 10, i == hover ? 0xFFFFFFFF : 0xFFA3A9B2, 0xFF3B82F6);
			ctx.drawText(Gfx.font(), items.get(i).label, x + 19, ry + 3, i == hover ? 0xFFFFFFFF : 0xFFE6E8EB, false);
		}
		ctx.getMatrices().pop();
	}

	/** For tests: where the menu's first item is (screen pixels, centre). */
	public static int[] firstItem() {
		return new int[] {x + w / 2, y + 3 + ROW / 2};
	}

	/** For tests: the texts the open menu would copy. */
	public static List<String> texts() {
		List<String> out = new ArrayList<>();
		for (Item it : items) out.add(it.label + "=" + it.text);
		return out;
	}
}

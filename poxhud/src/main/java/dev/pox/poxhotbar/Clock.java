package dev.pox.poxhotbar;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import dev.pox.poxhotbar.core.PoxPanel;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Real-time clock (HUD part {@code poxhud:clock}): time of the computer, optional seconds and date. */
public final class Clock {
	private Clock() {}

	public static final String PART = "poxhud:clock";
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE dd.MM.", Locale.ENGLISH);

	public static void declarePanel() {
		PoxPanel.declare(PART, "Clock", PoxPanel.row("seconds", "Seconds"), PoxPanel.row("date", "Date"));
	}

	static String time(LocalDateTime t, boolean seconds) {
		String s;
		if (Config.clock24) s = two(t.getHour()) + ":" + two(t.getMinute());
		else {
			int h = t.getHour() % 12;
			s = (h == 0 ? 12 : h) + ":" + two(t.getMinute());
		}
		if (seconds) s += ":" + two(t.getSecond());
		if (!Config.clock24) s += t.getHour() < 12 ? " AM" : " PM";
		return s;
	}

	private static String two(int v) {
		return v < 10 ? "0" + v : String.valueOf(v);
	}

	public static void renderHud(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.clock || mc.player == null || mc.options.hudHidden) return;
		LocalDateTime now = LocalDateTime.now();
		PoxPanel.Builder p = PoxPanel.begin(PART, 60);
		String t = time(now, p.shown("seconds"));
		String d = p.shown("date") ? DATE.format(now) : "";
		var tr = mc.textRenderer;
		int iw0 = p.inner();
		if (!d.isEmpty() && tr.getWidth(t) + 6 + tr.getWidth(d) <= iw0) {
			p.custom(null, PoxPanel.LINE, (gg, x, y, iw) -> {
				gg.drawText(tr, t, x, y, PoxPanel.TEXT, false);
				gg.drawText(tr, d, x + iw - tr.getWidth(d), y, PoxPanel.TEXT_MUTED, false);
			});
		} else {
			p.custom(null, PoxPanel.LINE, (gg, x, y, iw) -> gg.drawText(tr, t, x + (iw - tr.getWidth(t)) / 2, y, PoxPanel.TEXT, false));
			if (!d.isEmpty()) p.custom(null, PoxPanel.LINE, (gg, x, y, iw) -> gg.drawText(tr, d, x + (iw - tr.getWidth(d)) / 2, y, PoxPanel.TEXT_MUTED, false));
		}
		int w = p.width(), h = p.height();
		p.draw(g, g.getScaledWindowWidth() - w - 6, g.getScaledWindowHeight() - h - 6);
	}
}

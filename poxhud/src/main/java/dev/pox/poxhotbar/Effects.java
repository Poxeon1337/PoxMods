package dev.pox.poxhotbar;

import dev.pox.poxhotbar.ui.Gfx;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.Sprite;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import dev.pox.poxhotbar.core.PoxPanel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Effects panel (HUD part {@code poxhud:effects}): every active status effect with its icon, level, time left and a
 * bar of the time left (measured from the longest time seen for that effect). The time turns orange in the last 10 s
 * and a message says once that the effect is about to end. While it is on, the vanilla effect icons are left out.
 */
public final class Effects {
	private Effects() {}

	public static final String PART = "poxhud:effects";
	static final int WARN_TICKS = 200;
	private static final Map<RegistryEntry<StatusEffect>, Integer> longest = new HashMap<>();
	private static final Set<RegistryEntry<StatusEffect>> warned = new HashSet<>();

	public static void declarePanel() {
		PoxPanel.declare(PART, "Effects", PoxPanel.row("bars", "Time bars"), PoxPanel.row("beacon", "Beacon effects"));
	}

	/** True when the vanilla effect icons should not be drawn. */
	public static boolean hidesVanilla() {
		return Config.effectsPanel && Config.effectsHideVanilla && PoxHud.active();
	}

	private static List<StatusEffectInstance> list(MinecraftClient mc) {
		List<StatusEffectInstance> l = new ArrayList<>(mc.player.getStatusEffects());
		if (!PoxPanel.rowShown(PART, "beacon")) l.removeIf(StatusEffectInstance::isAmbient);
		l.removeIf(e -> !e.shouldShowIcon());
		// harmful last, then the ones that end first on top
		l.sort(Comparator.<StatusEffectInstance>comparingInt(e -> e.getEffectType().value().getCategory() == StatusEffectCategory.HARMFUL ? 1 : 0)
			.thenComparingInt(e -> e.isInfinite() ? Integer.MAX_VALUE : e.getDuration()));
		return l;
	}

	public static void tick(MinecraftClient mc) {
		if (mc.player == null) {
			longest.clear();
			warned.clear();
			return;
		}
		Set<RegistryEntry<StatusEffect>> now = new HashSet<>();
		for (StatusEffectInstance e : mc.player.getStatusEffects()) {
			RegistryEntry<StatusEffect> t = e.getEffectType();
			now.add(t);
			if (e.isInfinite()) continue;
			int d = e.getDuration();
			Integer best = longest.get(t);
			// a new or refreshed effect: its current time is the full length
			if (best == null || d > best) longest.put(t, d);
			if (d > WARN_TICKS + 20) warned.remove(t);
			else if (Config.effectsPanel && Config.effectsWarn && d > 0 && d <= WARN_TICKS && !warned.contains(t)
				&& !e.isAmbient() && best != null && best > WARN_TICKS * 2) {
				warned.add(t);
				Text name = t.value().getName();
				mc.inGameHud.setOverlayMessage(Text.literal("").append(name).append(" ends in 10s").styled(s -> s.withColor(0xF59E0B)), false);
				if (Config.sounds) mc.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 0.5f, 1.2f);
			}
		}
		longest.keySet().retainAll(now);
		warned.retainAll(now);
	}

	public static void renderHud(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.effectsPanel || mc.player == null || mc.options.hudHidden) return;
		List<StatusEffectInstance> l = list(mc);
		boolean sample = l.isEmpty() && dev.pox.poxhotbar.editor.HudSlots.editorOpen;
		if (l.isEmpty() && !sample) return;
		PoxPanel.Builder p = PoxPanel.begin(PART, 120);
		boolean bars = p.shown("bars");
		if (sample) {
			// "Move HUD" without effects: an example, so the panel can be placed
			row(p, mc, null, "Speed II", "1:30", 0xFF7CAFC6, 0.6f, false, bars);
			row(p, mc, null, "Night Vision", "0:08", 0xFFC2FF66, 0.05f, true, bars);
		}
		for (StatusEffectInstance e : l) {
			RegistryEntry<StatusEffect> t = e.getEffectType();
			String name = t.value().getName().getString();
			int amp = e.getAmplifier();
			if (amp > 0) name += " " + roman(amp + 1);
			boolean inf = e.isInfinite();
			int d = e.getDuration();
			String time = inf ? "\u221E" : clock(d);
			Integer best = longest.get(t);
			float frac = inf ? 1f : best == null || best <= 0 ? 1f : Math.min(1f, d / (float) best);
			row(p, mc, t, name, time, 0xFF000000 | t.value().getColor(), frac, !inf && d <= WARN_TICKS, bars);
		}
		int w = p.width(), h = p.height();
		p.draw(g, g.getScaledWindowWidth() - w - 6, 6);
	}

	private static void row(PoxPanel.Builder p, MinecraftClient mc, RegistryEntry<StatusEffect> t, String name, String time,
							int colour, float frac, boolean ending, boolean bars) {
		p.custom(null, bars ? 14 : 11, (g, x, y, iw) -> {
			if (t != null) {
				Sprite s = mc.getStatusEffectSpriteManager().getSprite(t);
				g.drawSprite(x, y - 1, 0, 9, 9, s);
			} else {
				g.fill(x + 1, y, x + 8, y + 7, colour);
			}
			int tc = ending ? PoxPanel.WARN : PoxPanel.TEXT_DIM;
			int tw = Gfx.width(time);
			g.drawText(Gfx.font(), PoxPanel.trim(name, iw - 12 - tw - 4), x + 12, y, PoxPanel.TEXT, false);
			g.drawText(Gfx.font(), time, x + iw - tw, y, tc, false);
			if (bars) {
				int by = y + 10, bw = iw - 12;
				g.fill(x + 12, by, x + 12 + bw, by + 2, PoxPanel.TRACK);
				int fw = Math.round(bw * Math.max(0, Math.min(1, frac)));
				if (fw > 0) g.fill(x + 12, by, x + 12 + fw, by + 2, ending ? PoxPanel.WARN : colour);
			}
		});
	}

	static String clock(int ticks) {
		int s = Math.max(0, ticks / 20);
		if (s >= 3600) return s / 3600 + ":" + two(s / 60 % 60) + ":" + two(s % 60);
		return s / 60 + ":" + two(s % 60);
	}

	private static String two(int v) {
		return v < 10 ? "0" + v : String.valueOf(v);
	}

	static String roman(int n) {
		String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
		return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
	}
}

package dev.pox.poxmon.pc;

import dev.pox.poxmon.ui.Button;
import dev.pox.poxmon.ui.Comp;
import dev.pox.poxmon.ui.Dialogs;
import dev.pox.poxmon.ui.Gfx;
import dev.pox.poxmon.ui.Icon;
import dev.pox.poxmon.ui.Popup;
import dev.pox.poxmon.ui.TextBox;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Deletes several teams at once (owner 2027-01-02): the bin at the end of the team list's "New team ..." row opens a
 * list with tick boxes (click, Shift+click for a range, drag over rows), a filter, "All shown" / "None" / "Default
 * names" (Team 3 ...) / "Empty" (no Pokemon); "Delete N teams" asks once more on top (Cancel comes back with the ticks
 * kept). The Pokemon stay where they are, only the teams go.
 */
public final class DeleteTeams extends Popup {
	static final Pattern DEFAULT = Pattern.compile("(?i)team \\d+");
	static final int R = 16;

	final GlassPc pc;
	final List<Teams.Team> items = new ArrayList<>(Teams.all());
	final LinkedHashSet<Teams.Team> chosen = new LinkedHashSet<>();
	final List<Teams.Team> shown = new ArrayList<>();
	String query = "";
	Button deleteBtn;

	public DeleteTeams(GlassPc pc, Collection<Teams.Team> ticked) {
		super("Delete teams");
		this.pc = pc;
		titleIcon = Icon.TRASH;
		if (ticked != null) for (Teams.Team t : ticked) if (items.contains(t)) chosen.add(t);
		filter();
	}

	@Override
	protected void build(int sw, int sh) {
		int w = Math.min(280, sw - 16), h = Math.min(Math.max(170, 106 + Math.min(items.size() + 2, 14) * R), sh - 16);
		center(sw, sh, w, h);
		int cy = contentY() + 4;
		TextBox box = add(new TextBox(pc, query, 40).placeholder("Filter by name...").onChange(q -> {
			query = q;
			filter();
		}));
		box.bounds(x + 8, cy, w - 16, 16);
		cy += 20;
		int bx = x + 8;
		Button all = new Button("All shown", () -> chosen.addAll(shown));
		all.tip("Ticks every team the list shows now (with a filter: only the ones that match)");
		Button none = new Button("None", chosen::clear);
		none.tip("Takes every tick off");
		Button def = new Button("Default names", () -> {
			for (Teams.Team t : items) if (DEFAULT.matcher(t.name.strip()).matches()) chosen.add(t);
		});
		def.tip("Ticks the teams still called Team 1, Team 2 ...");
		Button empty = new Button("Empty", () -> {
			for (Teams.Team t : items) if (t.filled() == 0) chosen.add(t);
		});
		empty.tip("Ticks the teams without Pokemon");
		for (Button b : new Button[] {all, none, def, empty}) {
			int bw = b.preferredWidth();
			if (bx + bw > x + w - 8) break;
			add(b).bounds(bx, cy, bw, 16);
			bx += bw + 4;
		}
		cy += 20;
		add(new Checks()).bounds(x + 8, cy, w - 16, y + h - 30 - cy);
		int by = y + h - 24;
		deleteBtn = add(new Button("Delete", this::askDelete).style(Button.Style.DANGER).withIcon(Icon.TRASH).enabledWhen(() -> !chosen.isEmpty()));
		deleteBtn.tip("Deletes the ticked teams (asks once more); their Pokemon stay where they are");
		int dw = Math.max(70, Gfx.width("Delete " + items.size() + " teams") + 24);
		deleteBtn.bounds(x + w - 8 - dw, by, dw, 18);
		add(new Button("Cancel", this::close)).bounds(x + w - 8 - dw - 4 - 60, by, 60, 18);
		pc.focusText(box);
	}

	@Override
	public void render(DrawContext g, int mx, int my, float delta) {
		if (deleteBtn != null) deleteBtn.label = chosen.isEmpty() ? "Delete" : "Delete " + chosen.size() + (chosen.size() == 1 ? " team" : " teams");
		super.render(g, mx, my, delta);
		Gfx.text(g, Gfx.trim(chosen.size() + " of " + items.size() + " ticked", deleteBtn == null ? 90 : deleteBtn.x - 68 - x - 8), x + 8, y + h - 19,
			chosen.isEmpty() ? Theme.TEXT_MUTED : Theme.TEXT_DIM);
	}

	void askDelete() {
		if (chosen.isEmpty()) return;
		List<Teams.Team> list = new ArrayList<>(chosen);
		int n = list.size();
		StringBuilder names = new StringBuilder();
		for (int i = 0; i < Math.min(8, n); i++) names.append(i == 0 ? "" : ", ").append(list.get(i).name);
		if (n > 8) names.append(" and ").append(n - 8).append(" more");
		pc.unfocusText(); // else typing / Enter would still go to the filter under the question
		pc.openPopup(Dialogs.confirm(n == 1 ? "Delete 1 team?" : "Delete " + n + " teams?",
			(n == 1 ? "The team is" : "These " + n + " teams are") + " gone for good.",
			names + ".\nTheir Pokemon stay where they are; only the teams are deleted.", "Delete", () -> {
				close();
				Teams.delete(list);
				pc.rebuild();
				pc.teamLabelChanged();
				pc.say(n == 1 ? "Deleted 1 team" : "Deleted " + n + " teams", false);
			}));
	}

	void filter() {
		shown.clear();
		String q = query.toLowerCase(Locale.ROOT).strip();
		for (Teams.Team t : items) if (q.isEmpty() || t.name.toLowerCase(Locale.ROOT).contains(q)) shown.add(t);
	}

	/** The teams with tick boxes. */
	final class Checks extends Comp {
		double scroll;
		int last = -1;
		Boolean paint;
		boolean bar;

		int inner() {
			return h - 2;
		}

		int content() {
			return shown.size() * R;
		}

		void clamp() {
			scroll = Math.max(0, Math.min(scroll, Math.max(0, content() - inner())));
		}

		int rowAt(double my) {
			int i = (int) Math.floor((my - y - 1 + scroll) / R);
			return my < y + 1 || my >= y + 1 + inner() || i < 0 || i >= shown.size() ? -1 : i;
		}

		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			clamp();
			Gfx.box(g, x, y, w, h, Theme.PANEL, Theme.PANEL_BORDER);
			if (shown.isEmpty()) {
				Gfx.textCentered(g, items.isEmpty() ? "No teams yet" : "No team matches", x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
				return;
			}
			int ix = x + 1, iy = y + 1, iw = w - 2, ih = inner();
			boolean scrollable = content() > ih;
			int right = ix + iw - (scrollable ? 6 : 3);
			int hov = over(mx, my) ? rowAt(my) : -1;
			Teams.Team cur = Teams.current();
			g.enableScissor(ix, iy, ix + iw, iy + ih);
			for (int k = Math.max(0, (int) (scroll / R)); k <= Math.min(shown.size() - 1, (int) ((scroll + ih) / R)); k++) {
				int ry = iy + k * R - (int) scroll;
				Teams.Team t = shown.get(k);
				boolean on = chosen.contains(t);
				if (on) Gfx.fill(g, ix, ry, iw, R, Theme.SELECTED);
				else if (k == hov) Gfx.fill(g, ix, ry, iw, R, Theme.ROW_HOVER);
				tick(g, ix + 4, ry + 3, on);
				Gfx.fill(g, ix + 18, ry + 3, 2, R - 6, t.color);
				String cnt = t.filled() + "/6";
				boolean picked = t == cur;
				int rw = Gfx.width(cnt) + 6 + (picked ? Gfx.width("picked") + 6 : 0);
				Gfx.text(g, Gfx.trim(t.name, right - ix - 24 - rw), ix + 24, ry + 4, on || k == hov ? Theme.WHITE : Theme.TEXT);
				Gfx.textRight(g, cnt, right, ry + 4, Theme.TEXT_DIM);
				if (picked) Gfx.textRight(g, "picked", right - Gfx.width(cnt) - 6, ry + 4, Theme.ACCENT_LIGHT);
			}
			g.disableScissor();
			if (scrollable) {
				int barH = Math.max(10, ih * ih / content());
				int barY = iy + (int) ((ih - barH) * (scroll / Math.max(1, content() - ih)));
				Gfx.fill(g, ix + iw - 3, barY, 2, barH, Theme.LINE_A);
			}
		}

		/** A 10 px tick box. */
		void tick(DrawContext g, int bx, int by, boolean on) {
			if (on) {
				Gfx.box(g, bx, by, 10, 10, Theme.ACCENT, Theme.ACCENT);
				Gfx.icon(g, Icon.CHECK, bx + 1, by + 1, 8, Theme.WHITE, Theme.WHITE);
			} else Gfx.box(g, bx, by, 10, 10, Theme.INPUT_BG, Theme.PANEL_BORDER);
		}

		@Override
		public boolean click(double mx, double my, int button) {
			if (button != 0) return true;
			if (content() > inner() && mx >= x + w - 7) {
				bar = true;
				barTo(my);
				return true;
			}
			int k = rowAt(my);
			if (k < 0) return true;
			Teams.Team t = shown.get(k);
			if (Screen.hasShiftDown() && last >= 0 && last < shown.size()) {
				boolean to = chosen.contains(shown.get(last));
				for (int a = Math.min(last, k); a <= Math.max(last, k); a++) set(shown.get(a), to);
				paint = null;
			} else {
				paint = !chosen.contains(t);
				set(t, paint);
			}
			last = k;
			return true;
		}

		void set(Teams.Team t, boolean on) {
			if (on) chosen.add(t);
			else chosen.remove(t);
		}

		void barTo(double my) {
			scroll = (my - y) / Math.max(1, h) * (content() - inner());
			clamp();
		}

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			if (bar) {
				barTo(my);
				return;
			}
			if (paint == null) return;
			if (my < y + 4) scroll -= 4;
			else if (my > y + h - 4) scroll += 4;
			clamp();
			int k = rowAt(Math.max(y + 1, Math.min(y + h - 2, my)));
			if (k >= 0) {
				set(shown.get(k), paint);
				last = k;
			}
		}

		@Override
		public void release(double mx, double my, int button) {
			bar = false;
			paint = null;
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			scroll -= amount * R * 2;
			clamp();
			return true;
		}

		@Override
		public boolean interactive() {
			return true;
		}

		@Override
		public String tooltipAt(double mx, double my) {
			return rowAt(my) < 0 ? null : "Click: tick / untick  ·  Shift+click: everything up to here  ·  Hold and drag: several";
		}
	}

	/** Bench: ticks the teams with these names (null = the default names) and returns what is ticked. */
	public String benchTick(Collection<String> names) {
		for (Teams.Team t : items)
			if (names == null ? DEFAULT.matcher(t.name.strip()).matches() : names.contains(t.name)) chosen.add(t);
		StringBuilder b = new StringBuilder(chosen.size() + " of " + items.size() + ":");
		for (Teams.Team t : chosen) b.append(' ').append(t.name).append(';');
		return b.toString();
	}

	/** Bench: presses "Delete N teams" (opens the question on top). */
	public void benchDelete() {
		askDelete();
	}
}

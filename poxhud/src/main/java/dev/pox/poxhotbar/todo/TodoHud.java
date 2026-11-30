package dev.pox.poxhotbar.todo;

import dev.pox.poxhotbar.Config;
import dev.pox.poxhotbar.ui.Gfx;
import dev.pox.poxhotbar.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import dev.pox.poxhotbar.core.PoxTasks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The to-do checklist on the HUD (part {@code poxhud:todo}, movable with "Move HUD") and the goal check: an item goal
 * ticks itself as soon as the inventory holds the wanted amount of the goal item.
 */
public final class TodoHud {
	private TodoHud() {}

	public static final String PART = "poxhud:todo";
	private static final int ROW = 10;
	private static int ticks;
	private static List<PoxTasks.Source> external = List.of();
	private static long externalAt;
	private static final Map<String, String> PART_NAMES = new HashMap<>();

	/** One drawn line. */
	private record Line(int kind, String text, String right, int color, int rightColor, ItemStack icon, boolean done) {}
	// kinds: 0 list header, 1 task, 2 note, 3 goal, 4 ingredient, 5 "more"

	static List<PoxTasks.Source> external() {
		if (!Config.todoOtherMods) return List.of();
		long now = System.currentTimeMillis();
		if (now - externalAt > 1000) {
			externalAt = now;
			external = PoxTasks.all().stream().filter(s -> !TodoStore.TASKS_ID.equals(s.modId())).toList(); // not our own lists again
		}
		return external;
	}

	static void refreshExternal() {
		externalAt = 0;
	}

	static String partName(List<String> items) {
		return PART_NAMES.computeIfAbsent(String.join(",", items), k -> Recipes.partName(items));
	}

	// ------------------------------------------------------------------ goal check

	public static void tick(MinecraftClient mc) {
		TodoStore.tick(mc);
		if (mc.player == null || ++ticks % 10 != 0) return;
		TodoStore.Data d = TodoStore.data();
		if (d == null) return;
		boolean changed = false;
		for (TodoStore.TList l : d.lists) {
			for (TodoStore.Entry e : l.entries) {
				if (!e.isGoal() || e.done || e.count <= 0) continue;
				if (Counts.inventory(e.item) >= e.count) {
					e.done = true;
					changed = true;
					if (Config.todoNotify) {
						String name = Recipes.stack(e.item).getName().getString();
						mc.inGameHud.setOverlayMessage(Text.literal("Goal reached: " + e.count + " " + name).styled(s -> s.withColor(0x34D399)), false);
						if (Config.sounds) mc.player.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 0.5f, 1.6f);
					}
				}
			}
		}
		if (changed) TodoStore.save();
	}

	// ------------------------------------------------------------------ drawing

	public static void render(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.todoHud || mc.player == null || mc.options.hudHidden) return;
		if (mc.currentScreen != null && !(mc.currentScreen instanceof ChatScreen)) return;
		List<Line> lines = lines();
		boolean editor = dev.pox.poxhotbar.core.PoxHud.isEditorOpen();
		if (lines.isEmpty()) {
			if (!editor) return;
			lines.add(new Line(0, "TO-DO LIST", "", Theme.TEXT_DIM, 0, null, false));
			lines.add(new Line(2, "Add tasks in PoxHud > To-do list", "", Theme.TEXT_DIM, 0, null, false));
		}
		dev.pox.poxhotbar.core.PoxPanel.Builder p = panel(lines);
		// default place: top right (move it with "Move HUD")
		p.draw(g, g.getScaledWindowWidth() - p.width() - 6, 6);
	}

	/** Rows the player can switch off in "Move HUD". */
	public static void declarePanel() {
		dev.pox.poxhotbar.core.PoxPanel.declare(PART, "To-do list", dev.pox.poxhotbar.core.PoxPanel.row("notes", "Notes"),
			dev.pox.poxhotbar.core.PoxPanel.row("ingredients", "Ingredients"), dev.pox.poxhotbar.core.PoxPanel.row("done", "Finished tasks"),
			dev.pox.poxhotbar.core.PoxPanel.row("other", "Lists of other mods"));
	}

	private static boolean row(String id) {
		return dev.pox.poxhotbar.core.PoxPanel.rowShown(PART, id);
	}

	private static List<Line> lines() {
		List<Line> out = new ArrayList<>();
		TodoStore.Data d = TodoStore.data();
		if (d != null) {
			for (TodoStore.TList l : d.lists) {
				if (!l.hud) continue;
				List<Line> body = new ArrayList<>();
				for (TodoStore.Entry e : l.entries) {
					if (e.done && (Config.todoHideDone || !row("done"))) continue;
					if (e.isNote() && !row("notes")) continue;
					if (e.isNote()) body.add(new Line(2, e.text, "", Theme.TEXT_DIM, 0, null, false));
					else if (e.isGoal()) goal(body, e);
					else body.add(new Line(1, e.text, "", e.done ? Theme.TEXT_MUTED : Theme.TEXT, 0, null, e.done));
				}
				if (body.isEmpty() && l.entries.isEmpty()) continue;
				int total = l.taskCount();
				out.add(new Line(0, l.title.toUpperCase(Locale.ROOT), total == 0 ? "" : l.doneCount() + "/" + total,
						Theme.TEXT_DIM, l.doneCount() == total && total > 0 ? Theme.GOOD : Theme.TEXT_MUTED, null, false));
				out.addAll(body);
			}
		}
		for (PoxTasks.Source s : row("other") ? external() : List.<PoxTasks.Source>of()) {
			if (s.list().tasks().isEmpty()) continue;
			List<Line> body = new ArrayList<>();
			int done = 0;
			for (PoxTasks.Task t : s.list().tasks()) {
				boolean isDone = isDone(t);
				if (isDone) done++;
				if (isDone && (Config.todoHideDone || !row("done"))) continue;
				if (t.itemId() != null) {
					int have = have(t.itemId());
					body.add(new Line(4, t.text(), have + "/" + t.needed(), isDone ? Theme.TEXT_MUTED : Theme.TEXT,
							haveColor(t.itemId(), t.needed()), Recipes.stack(t.itemId()), isDone));
				} else {
					body.add(new Line(1, t.text(), "", isDone ? Theme.TEXT_MUTED : Theme.TEXT, 0, null, isDone));
				}
			}
			out.add(new Line(0, (s.list().title() + "  " + s.modName()).toUpperCase(Locale.ROOT),
					done + "/" + s.list().tasks().size(), Theme.TEXT_DIM, Theme.TEXT_MUTED, null, false));
			out.addAll(body);
		}
		int max = Math.max(3, Config.todoLines);
		if (out.size() > max) {
			int more = out.size() - (max - 1);
			out = new ArrayList<>(out.subList(0, max - 1));
			out.add(new Line(5, "+" + more + " more", "", Theme.TEXT_MUTED, 0, null, false));
		}
		return out;
	}

	static boolean isDone(PoxTasks.Task t) {
		if (t.itemId() != null && t.needed() > 0) return have(t.itemId()) >= t.needed();
		return t.done();
	}

	/** Inventory plus remembered chests. */
	static int have(String id) {
		return Counts.inventory(id) + (Counts.chestsCounted() ? Counts.chests(id) : 0);
	}

	/** Green: enough in the inventory; orange: enough only with the chests; dim: not enough. */
	static int haveColor(String id, int need) {
		int inv = Counts.inventory(id);
		if (inv >= need) return Theme.GOOD;
		if (have(id) >= need) return Theme.CONFLICT;
		return Theme.TEXT_DIM;
	}

	private static void goal(List<Line> out, TodoStore.Entry e) {
		ItemStack st = Recipes.stack(e.item);
		int inv = Counts.inventory(e.item);
		out.add(new Line(3, st.getName().getString(), Math.min(inv, e.count) + "/" + e.count,
				e.done ? Theme.TEXT_MUTED : Theme.TEXT, e.done || inv >= e.count ? Theme.GOOD : Theme.TEXT_DIM, st, e.done));
		if (e.done || !Config.todoIngredients || !row("ingredients")) return;
		int crafts = e.craftsLeft(inv);
		if (crafts <= 0) return;
		for (TodoStore.Part p : e.parts) {
			int need = p.perCraft * crafts;
			int have = Counts.inventory(p.items) + (Counts.chestsCounted() ? Counts.chests(p.items) : 0);
			int invHave = Counts.inventory(p.items);
			int c = invHave >= need ? Theme.GOOD : have >= need ? Theme.CONFLICT : Theme.TEXT_DIM;
			out.add(new Line(4, partName(p.items), Math.min(have, need) + "/" + need, Theme.TEXT_DIM, c, Recipes.shown(p.items), false));
		}
	}

	private static dev.pox.poxhotbar.core.PoxPanel.Builder panel(List<Line> lines) {
		dev.pox.poxhotbar.core.PoxPanel.Builder p = dev.pox.poxhotbar.core.PoxPanel.begin(PART, dev.pox.poxhotbar.core.PoxPanel.DEFAULT_WIDTH);
		boolean first = true;
		for (Line l : lines) {
			if (l.kind == 0) {
				if (!first) p.separator();
				p.header(l.text, l.right);
				first = false;
				continue;
			}
			first = false;
			p.custom(null, ROW, (g, x, y, iw) -> {
				int rw = l.right.isEmpty() ? 0 : Gfx.width(l.right) + 4;
				switch (l.kind) {
					case 1, 3 -> {
						box(g, x, y, l.done);
						int tx = x + 10;
						if (l.icon != null && !l.icon.isEmpty()) {
							item(g, l.icon, tx, y - 1, 0.5f);
							tx += 10;
						}
						String t = Gfx.trim(l.text, x + iw - rw - tx);
						Gfx.text(g, t, tx, y, l.color);
						if (l.done) Gfx.fill(g, tx, y + 3, Gfx.width(t), 1, Theme.TEXT_MUTED);
						if (rw > 0) Gfx.textRight(g, l.right, x + iw, y, l.rightColor);
					}
					case 2 -> {
						Gfx.fill(g, x + 2, y + 3, 2, 2, Theme.TEXT_MUTED);
						Gfx.text(g, Gfx.trim(l.text, iw - 10), x + 10, y, l.color);
					}
					case 4 -> {
						int tx = x + 20;
						if (l.done) box(g, x + 10, y, true);
						if (l.icon != null && !l.icon.isEmpty()) item(g, l.icon, tx, y - 1, 0.5f);
						tx += 10;
						Gfx.text(g, Gfx.trim(l.text, x + iw - rw - tx), tx, y, l.color);
						if (rw > 0) Gfx.textRight(g, l.right, x + iw, y, l.rightColor);
					}
					default -> Gfx.text(g, l.text, x + 10, y, l.color);
				}
			});
		}
		return p;
	}

	/** Small check box; ticked: green with a tick. */
	static void box(DrawContext g, int x, int y, boolean done) {
		if (done) {
			Gfx.fill(g, x, y, 7, 7, Theme.GOOD);
			Gfx.fill(g, x + 1, y + 3, 2, 1, 0xFF0E0F12);
			Gfx.fill(g, x + 2, y + 4, 2, 1, 0xFF0E0F12);
			Gfx.fill(g, x + 3, y + 3, 1, 1, 0xFF0E0F12);
			Gfx.fill(g, x + 4, y + 2, 1, 1, 0xFF0E0F12);
			Gfx.fill(g, x + 5, y + 1, 1, 1, 0xFF0E0F12);
		} else {
			Gfx.outline(g, x, y, 7, 7, Theme.TEXT_DIM);
		}
	}

	static void item(DrawContext g, ItemStack st, int x, int y, float scale) {
		g.getMatrices().push();
		g.getMatrices().translate(x, y, 0);
		g.getMatrices().scale(scale, scale, 1f);
		g.drawItem(st, 0, 0);
		g.getMatrices().pop();
	}

	/** Half-size text (for headers and ingredient lines). */
	static void small(DrawContext g, String s, int x, int y, int color) {
		g.getMatrices().push();
		g.getMatrices().translate(x, y, 0);
		g.getMatrices().scale(0.5f, 0.5f, 1f);
		g.drawText(Gfx.font(), s, 0, 0, color, false);
		g.getMatrices().pop();
	}
}

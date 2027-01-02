package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.Config;
import dev.pox.poxbattle.data.*;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.screen.Screen;

import java.util.*;

/** Makes a new trainer or changes one: name, level, theme and team (fixed, or a new ranked team every battle). */
public class TrainerEditScreen extends PbScreen {
	private final String id;            // null = new trainer
	private final Opponents.Def def;
	private List<TeamSet> team;
	private String note = "";
	private String tempTeam;            // team handed to the team builder, read back on return
	private boolean rolling;

	public TrainerEditScreen(Screen parent, String id) {
		super("PoxBattle trainer", parent);
		this.id = id;
		Opponents.Def have = id == null ? null : Opponents.def(id);
		if (have != null) def = have.copy();
		else {
			def = new Opponents.Def();
			if (id != null) {
				Trainers.Trainer t = Trainers.byId(id);
				def.id = id; def.name = t.name; def.style = t.style; def.level = t.level == null ? "" : t.level.label;
			} else { def.name = "New trainer"; def.style = ""; def.level = "Hard"; }
		}
		if (def.id.isEmpty() && id != null) def.id = id;
		team = id == null ? new ArrayList<>() : currentTeam(id);
	}

	/** The team the trainer plays now: own fixed team, else its default team, else the saved rolled one. */
	private static List<TeamSet> currentTeam(String id) {
		List<TeamSet> t = Trainers.signature(id);
		if (!t.isEmpty()) return t;
		List<TeamSet> shown = LobbyScreen.TEAMS.get(id);
		return shown == null ? new ArrayList<>() : new ArrayList<>(shown);
	}

	@Override
	protected void build() {
		if (tempTeam != null) {   // back from the team builder
			List<TeamSet> t = Teams.load(tempTeam);
			if (!t.isEmpty()) { team = t; def.rolled = false; }
			Teams.delete(tempTeam);
			tempTeam = null;
		}
		boolean custom = id == null || Opponents.isCustom(id);
		root.add(new TitleBar(Icon.USER, id == null ? "New trainer" : "Edit trainer", def.name)).bounds(0, 0, width, TITLE_H);
		int bx = width - M;
		int sw = Gfx.width("Save") + 26;
		bx -= sw;
		root.add(new Button("Save", this::save).style(Button.Style.ACCENT).withIcon(Icon.SAVE).tip("[Enter]")).bounds(bx, 3, sw, 18);
		if (id != null) {
			int dw = Gfx.width("Delete trainer") + 26;
			bx -= dw + 4;
			root.add(new Button("Delete trainer", () -> openPopup(Dialogs.confirm("Delete trainer",
				custom ? "Your trainer " + def.name + " and its team are gone." : def.name + " is hidden from the list.",
				custom ? "Its record and replays stay." : "Settings > Trainers & teams > Restore default trainers brings it back.", "Delete", () -> {
					Opponents.delete(id);
					LobbyScreen.forget(id);
					client.setScreen(parent);
				}))).style(Button.Style.DANGER).withIcon(Icon.TRASH)).bounds(bx, 3, dw, 18);
		}

		int top = top(), bottom = bottom();
		int lw = Math.min(200, width / 3), rw = Math.min(150, width / 4);
		int x1 = M, x2 = M + lw + M, x3 = width - M - rw, mw = x3 - M - x2;

		panel("Trainer", x1, top, lw, bottom - top);
		int y = top + 22;
		root.add(new Panel.Text("Name", Theme.TEXT_DIM)).bounds(x1 + 8, y, lw - 16, 10);
		TextBox nb = root.add(new TextBox(this, def.name, 32));
		nb.onChange(v -> def.name = v);
		nb.bounds(x1 + 8, y + 11, lw - 16, 16);
		y += 32;
		root.add(new Panel.Text("Theme", Theme.TEXT_DIM)).bounds(x1 + 8, y, lw - 16, 10);
		TextBox tb = root.add(new TextBox(this, def.style, 48)).placeholder("e.g. Rain, Delta only, Stall");
		tb.onChange(v -> def.style = v);
		tb.bounds(x1 + 8, y + 11, lw - 16, 16);
		y += 32;
		Trainers.Trainer orig = id == null ? null : Trainers.byId(id);
		boolean levelFree = orig != null && orig.level == null;
		root.add(new Panel.Text(levelFree ? "Difficulty (chosen in the lobby)" : "Difficulty", Theme.TEXT_DIM)).bounds(x1 + 8, y, lw - 16, 10);
		y += 11;
		int segW = (lw - 16) / Trainers.Level.values().length;
		for (Trainers.Level lv : Trainers.Level.values()) {
			int i = lv.ordinal();
			Button b = root.add(new Button(lv.label, () -> def.level = lv.label));
			b.activeWhen(() -> lv.label.equalsIgnoreCase(def.level));
			b.enabledWhen(() -> !levelFree);
			b.bounds(x1 + 8 + i * segW, y, segW - (i == Trainers.Level.values().length - 1 ? 0 : 2), 16);
		}
		y += 24;
		root.add(new Panel.Text("Team", Theme.TEXT_DIM)).bounds(x1 + 8, y, lw - 16, 10);
		y += 11;
		int hw = (lw - 18) / 2;
		Button fixed = root.add(new Button("Fixed", () -> def.rolled = false));
		fixed.activeWhen(() -> !def.rolled);
		fixed.tip("Always the team on the right");
		fixed.bounds(x1 + 8, y, hw, 16);
		Button rolled = root.add(new Button("New each battle", () -> def.rolled = true));
		rolled.activeWhen(() -> def.rolled);
		rolled.tip("A new team from the Delta ranked usage at every battle start");
		rolled.bounds(x1 + 10 + hw, y, lw - 18 - hw, 16);
		y += 22;
		if (!custom && id != null && Opponents.def(id) != null) {
			root.add(new Button("Reset to default", () -> {
				Opponents.get().edited.remove(id);
				Opponents.save();
				LobbyScreen.forget(id);
				client.setScreen(new TrainerEditScreen(parent, id));
			}).withIcon(Icon.RESET).tip("Name, theme, level and team as shipped")).bounds(x1 + 8, y, lw - 16, 16);
		}

		Panel tp = panel("Team", x2, top, mw, bottom - top);
		tp.rightText = def.rolled ? "rolled at battle start" : team.size() + " / 6";
		ListView list = root.add(new ListView());
		list.frame = false;
		list.rowH = 22;
		list.emptyText = def.rolled ? "A new ranked team is built at every battle start" : "No team yet: fill it on the right";
		List<ListView.Row> rows = new ArrayList<>();
		for (TeamSet s : team) {
			List<String> mv = new ArrayList<>();
			for (String m : s.moves) if (m != null && !m.isEmpty()) mv.add(m);
			ListView.Row r = new ListView.Row(s.species + (s.item.isEmpty() ? "" : " @ " + s.item)).sub(String.join(", ", mv));
			if (Config.get().models) r.icon((g, ix, iy, sz) -> Models.portrait(g, "trainer", s.species, Models.look(s), ix, iy, sz, false));
			rows.add(r);
		}
		list.setRows(rows);
		list.bounds(x2 + 2, top + 20, mw - 4, bottom - top - 22);

		panel("Fill the team", x3, top, rw, bottom - top);
		y = top + 22;
		List<String> names = Teams.names();
		final int menuY = y;
		root.add(new Button("Load my team", () -> {
			Menu m = new Menu(x3 + 8, menuY + 18);
			if (names.isEmpty()) m.item("No saved teams yet", "", () -> {});
			for (String n : names) m.item(n, "", () -> { team = Teams.load(n); def.rolled = false; note = "Copied " + n; rebuild(); });
			openPopup(m);
		}).withIcon(Icon.LIST).tip("Copies one of your saved teams")).bounds(x3 + 8, y, rw - 16, 16);
		y += 20;
		root.add(new Button("Paste Showdown text", () -> {
			List<TeamSet> t = TeamSet.parse(client.keyboard.getClipboard());
			if (t.isEmpty()) { note = "The clipboard holds no team text"; rebuild(); return; }
			team = t; def.rolled = false; note = "Pasted " + t.size() + " Pokemon"; rebuild();
		}).withIcon(Icon.COPY)).bounds(x3 + 8, y, rw - 16, 16);
		y += 20;
		Button roll = root.add(new Button("Roll a ranked team", this::roll).withIcon(Icon.RESET));
		roll.enabledWhen(() -> !rolling && Data.get().loaded());
		roll.tip("Builds a team from the Delta ranked usage for this level and keeps it");
		roll.bounds(x3 + 8, y, rw - 16, 16);
		y += 20;
		Button copy = root.add(new Button("Copy as text", () -> { client.keyboard.setClipboard(TeamSet.format(team)); note = "Copied to the clipboard"; rebuild(); }).withIcon(Icon.COPY));
		copy.enabledWhen(() -> !team.isEmpty());
		copy.bounds(x3 + 8, y, rw - 16, 16);
		y += 20;
		root.add(new Button("Edit in team builder", this::openBuilder).style(Button.Style.ACCENT).withIcon(Icon.EDIT)
			.tip("Opens the team in the team builder; back here with Esc")).bounds(x3 + 8, y, rw - 16, 16);
		y += 24;
		if (!note.isEmpty()) root.add(new Dialogs.Label(note, rw - 16)).bounds(x3 + 8, y, rw - 16, 30);
	}

	private void roll() {
		rolling = true;
		note = "Building a team...";
		rebuild();
		Trainers.Level lv = Trainers.level(def.level, Trainers.Level.HARD);
		TeamGen.build(new Random().nextLong(), Trainers.Kind.TRAINER, 60, lv, Rules.byName(Config.get().rules), Data.get(), false)
			.whenComplete((t, err) -> client.execute(() -> {
				rolling = false;
				if (t != null && !t.isEmpty()) { team = t; def.rolled = false; note = "Rolled a " + lv.label + " team"; }
				else note = "Could not build a team (no data?)";
				if (client.currentScreen == this) rebuild();
			}));
	}

	private void openBuilder() {
		tempTeam = Teams.freeName("Trainer team - " + (def.name.isBlank() ? "trainer" : def.name.trim()));
		Teams.save(tempTeam, team);
		client.setScreen(new TeamBuilderScreen(this, tempTeam));
	}

	private void save() {
		if (def.name.isBlank()) { note = "Give the trainer a name"; rebuild(); return; }
		if (!def.rolled && team.isEmpty()) { note = "Give the trainer a team, or choose \"New each battle\""; rebuild(); return; }
		if (def.id.isEmpty()) def.id = Opponents.newId(def.name);
		def.team = def.rolled ? "" : TeamSet.format(team);
		Opponents.put(def);
		LobbyScreen.forget(def.id);
		Config.get().opponent = def.id;
		Config.save();
		client.setScreen(parent);
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		if ((key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) && !hasPopup()) { save(); return true; }
		return super.onKey(key, scan, mods);
	}

	@Override
	protected String status() { return "Changes are kept when you press Save · Esc: back without saving"; }
}

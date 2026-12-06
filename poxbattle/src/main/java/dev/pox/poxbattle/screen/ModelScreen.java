package dev.pox.poxbattle.screen;

import dev.pox.poxbattle.data.TeamSet;
import dev.pox.poxbattle.render.Models;
import dev.pox.poxbattle.ui.*;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * Big view of one Pokemon of the team: its model large, turned by the player (drag with the mouse, arrow keys or the
 * buttons; scroll to zoom), with skin, Radiant and Shiny. Nothing moves by itself: the model stands still and only
 * turns while the player turns it.
 */
public class ModelScreen extends PbScreen {
	private static final String RADIANT = "radiant";
	private final TeamSet set;
	private final Runnable onChange;
	private float yaw = 35, pitch = 13, zoom = 1;

	public ModelScreen(Screen parent, TeamSet set, Runnable onChange) {
		super("PoxBattle", parent);
		this.set = set;
		this.onChange = onChange;
	}

	@Override
	protected void build() {
		root.add(new TitleBar(Icon.EYE, "PoxBattle", "Look · " + set.species)).bounds(0, 0, width, TITLE_H);
		int top = top(), bottom = bottom();
		int sideW = Math.min(180, width / 4);
		int vw = width - sideW - 3 * M;
		root.add(new BigView()).bounds(M, top, vw, bottom - top);

		int rx = M + vw + M;
		panel("Look", rx, top, sideW, bottom - top);
		List<String> all = Models.skins(set.species);
		boolean hasRadiant = all.contains(RADIANT);
		List<String> skins = new ArrayList<>(all);
		skins.remove(RADIANT);
		int y = top + 22, bw = (sideW - 16) / 2;
		Button shiny = root.add(new Button("Shiny", this::toggleShiny));
		shiny.activeWhen(() -> set.shiny && !RADIANT.equals(set.skin));
		shiny.tip("Shiny colours  [S]");
		shiny.bounds(rx + 6, y, bw, 16);
		Button radiant = root.add(new Button("Radiant", () -> { set.skin = RADIANT.equals(set.skin) ? "" : RADIANT; if (RADIANT.equals(set.skin)) set.shiny = false; changed(); }));
		radiant.activeWhen(() -> RADIANT.equals(set.skin));
		radiant.enabledWhen(() -> hasRadiant && (set.skin.isEmpty() || RADIANT.equals(set.skin)));
		radiant.tip(hasRadiant ? "Radiant colours (instead of Shiny; skins have no Radiant look)  [R]" : "No Radiant look for this Pokemon in the loaded resources");
		radiant.bounds(rx + 10 + bw, y, bw, 16);
		y += 24;

		root.add(new Panel.Text("SKIN", Theme.TEXT_MUTED)).bounds(rx + 8, y, sideW - 16, 10);
		y += 12;
		int listBottom = bottom - 3 * 20 - 16;
		ListView list = root.add(new ListView());
		list.rowH = 16;
		List<ListView.Row> rows = new ArrayList<>();
		rows.add(new ListView.Row("Normal").data(""));
		for (String a : skins) rows.add(new ListView.Row(Models.skinName(a)).data(a));
		list.setRows(rows);
		list.selected = 0;
		for (int i = 0; i < rows.size(); i++) if (rows.get(i).data.equals(set.skin)) list.selected = i;
		list.onSelect = r -> { set.skin = (String) r.data; changed(); };
		list.bounds(rx + 6, y, sideW - 12, Math.max(20, listBottom - y));
		if (skins.isEmpty()) root.add(new Panel.Text(Models.hasModel(set.species) ? "No skins for this Pokemon" : "No model loaded", Theme.TEXT_MUTED))
			.bounds(rx + 8, y + 20, sideW - 16, 10);

		int ry = bottom - 3 * 20 - 8;
		root.add(new Panel.Text("TURN", Theme.TEXT_MUTED)).bounds(rx + 8, ry, sideW - 16, 10);
		ry += 12;
		int tw = (sideW - 12 - 8) / 3;
		root.add(new Button(Icon.ARROW_LEFT, () -> yaw += 45).tip("Turn left  [Left]")).bounds(rx + 6, ry, tw, 16);
		root.add(new Button(Icon.RESET, () -> { yaw = 35; pitch = 13; zoom = 1; }).tip("Front view, normal size  [Home]")).bounds(rx + 10 + tw, ry, tw, 16);
		root.add(new Button(Icon.ARROW_RIGHT, () -> yaw -= 45).tip("Turn right  [Right]")).bounds(rx + 14 + 2 * tw, ry, tw, 16);
		ry += 20;
		root.add(new Button(Icon.MINUS, () -> zoom = Math.max(0.5f, zoom / 1.2f)).tip("Smaller  [-]")).bounds(rx + 6, ry, (sideW - 16) / 2, 16);
		root.add(new Button(Icon.PLUS, () -> zoom = Math.min(2.5f, zoom * 1.2f)).tip("Bigger  [+]")).bounds(rx + 10 + (sideW - 16) / 2, ry, (sideW - 16) / 2, 16);
	}

	private void changed() {
		if (onChange != null) onChange.run();
		rebuild();
	}

	@Override
	protected boolean onKey(int key, int scan, int mods) {
		switch (key) {
			case GLFW.GLFW_KEY_LEFT -> yaw += 45;
			case GLFW.GLFW_KEY_RIGHT -> yaw -= 45;
			case GLFW.GLFW_KEY_UP -> pitch = Math.min(60, pitch + 15);
			case GLFW.GLFW_KEY_DOWN -> pitch = Math.max(-30, pitch - 15);
			case GLFW.GLFW_KEY_HOME -> { yaw = 35; pitch = 13; zoom = 1; }
			case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> zoom = Math.max(0.5f, zoom / 1.2f);
			case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> zoom = Math.min(2.5f, zoom * 1.2f);
			case GLFW.GLFW_KEY_S -> toggleShiny();
			case GLFW.GLFW_KEY_R -> { if (Models.skins(set.species).contains(RADIANT)) { set.skin = RADIANT.equals(set.skin) ? "" : RADIANT; changed(); } }
			default -> { return false; }
		}
		return true;
	}

	@Override
	protected String status() { return "Drag to turn · scroll to zoom · only the look, the battle is the same"; }

	/** The model, large; turns only while the player drags it. */
	final class BigView extends Comp {
		float cx = Float.NaN, cy = Float.NaN;
		@Override
		public void render(DrawContext g, int mx, int my, float delta) {
			Gfx.box(g, x, y, w, h, Theme.INPUT_BG, Theme.PANEL_BORDER);
			g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
			String sp = dev.pox.poxbattle.data.Data.get().lookSpecies(set);
			// measured once from the front, turned around its own middle: no re-measuring, nothing jumps
			Models.live = true;
			boolean drawn = Models.drawTurnable(g, "big", sp, Models.look(set), x, y, w, h, 0.9f, yaw, pitch, zoom);
			Models.live = false;
			g.draw();
			g.disableScissor();
			com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
			if (!drawn) Gfx.textCentered(g, "No model loaded for " + set.species, x + w / 2, y + h / 2 - 4, Theme.TEXT_MUTED);
			Gfx.text(g, Models.skinName(set.skin) + (set.shiny ? " · Shiny" : ""), x + 8, y + 8, Theme.TEXT_DIM);
		}

		@Override
		public boolean click(double mx, double my, int button) { return button == 0; }

		@Override
		public void drag(double mx, double my, int button, double dx, double dy) {
			yaw -= (float) dx * 0.8f;
			pitch = Math.max(-30, Math.min(60, pitch + (float) dy * 0.5f));
		}

		@Override
		public boolean scroll(double mx, double my, double amount) {
			zoom = (float) Math.max(0.5, Math.min(2.5, zoom * Math.pow(1.12, amount)));
			return true;
		}
	}

	/** Shiny on / off; Shiny and Radiant are the two colour variants, so Radiant goes when Shiny comes. */
	private void toggleShiny() {
		set.shiny = !set.shiny;
		if (set.shiny && RADIANT.equals(set.skin)) set.skin = "";
		changed();
	}
}

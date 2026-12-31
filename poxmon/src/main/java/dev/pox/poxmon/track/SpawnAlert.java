package dev.pox.poxmon.track;

import dev.pox.poxmon.Config;
import dev.pox.poxmon.cobble.R;
import dev.pox.poxmon.cobble.SpeciesList;
import dev.pox.poxmon.ui.Theme;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.Tameable;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import dev.pox.poxmon.core.PoxHud;
import dev.pox.poxmon.core.PoxPanel;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Shiny and watch-list alert (owner 2026-12-03): every half second the wild Pokemon the client can see are checked;
 * a shiny one or one on the watch list (picked by search in the settings) gives one quiet bell and a chat line with
 * species, level, distance, direction and position. The PoxPanel "PoxMon spawn alert" lists them with live distance
 * until they are gone (caught, despawned, out of sight) or two minutes old. Each Pokemon alerts once.
 */
public final class SpawnAlert {
	private SpawnAlert() {}

	static final String P = "poxmon:spawnalert";
	static final String ENTITY = "com.cobblemon.mod.common.entity.pokemon.PokemonEntity";

	record Hit(UUID id, int entityId, String name, int level, boolean shiny, boolean watched, long since) {}

	private static final Set<UUID> told = new HashSet<>();
	private static final List<Hit> hits = new ArrayList<>();
	private static Object world;
	private static int tick;

	/** For the bench: what was alerted so far. */
	public static String benchHits() {
		return hits.stream().map(h -> (h.shiny() ? "shiny " : "") + h.name() + " " + h.level() + (h.watched() ? " (watch list)" : "")).toList().toString();
	}

	public static void declarePanel() {
		PoxPanel.declare(P, "PoxMon spawn alert", PoxPanel.row("where", "Position"));
	}

	public static void tick(MinecraftClient mc) {
		if (mc.world != world) {
			world = mc.world;
			told.clear();
			hits.clear();
		}
		if (mc.world == null || mc.player == null || !Config.get().spawnAlert || ++tick % 10 != 0) return;
		Config c = Config.get();
		for (Entity e : mc.world.getEntities()) {
			if (!R.isInstance(e, ENTITY) || told.contains(e.getUuid())) continue;
			if (owned(e)) continue; // someone's own Pokemon
			Object mon = R.call(e, "getPokemon");
			if (mon == null) continue;
			Object sp = R.call(mon, "getSpecies");
			String id = SpeciesList.norm(String.valueOf(R.call(sp, "showdownId")));
			boolean shiny = R.b(R.call(mon, "getShiny"));
			boolean watched = c.watchList.contains(id);
			if (!(shiny && c.spawnAlertShiny) && !watched) continue;
			told.add(e.getUuid());
			SpeciesList.Entry en = SpeciesList.get(id);
			String name = en != null ? en.name() : R.str(R.call(sp, "getName"));
			int level = R.i(R.call(mon, "getLevel"), 0);
			Hit h = new Hit(e.getUuid(), e.getId(), name, level, shiny, watched, System.currentTimeMillis());
			hits.add(0, h);
			while (hits.size() > 5) hits.remove(hits.size() - 1);
			if (c.spawnAlertSound) mc.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 0.6f, shiny ? 1.4f : 1.0f);
			int dist = (int) Math.round(Math.sqrt(e.squaredDistanceTo(mc.player)));
			mc.inGameHud.getChatHud().addMessage(Text.literal("[PoxMon] ").formatted(Formatting.AQUA)
				.append(Text.literal((shiny ? "Shiny " : "") + name + " Lv. " + level).formatted(shiny ? Formatting.GOLD : Formatting.WHITE))
				.append(Text.literal(" - " + dist + " blocks " + direction(mc, e) + " (" + e.getBlockX() + " " + e.getBlockY() + " " + e.getBlockZ() + ")")
					.formatted(Formatting.GRAY)));
		}
		if (told.size() > 2000) told.clear();
		long now = System.currentTimeMillis();
		for (Iterator<Hit> it = hits.iterator(); it.hasNext(); ) {
			Hit h = it.next();
			Entity e = mc.world.getEntityById(h.entityId());
			if (e == null || !e.getUuid().equals(h.id()) || !e.isAlive() || owned(e) || now - h.since() > 120_000) it.remove();
		}
	}

	/**
	 * Somebody's Pokemon, not a wild one. Asked through Minecraft's own class, never by name through R: Minecraft's
	 * method names are different in the real game, so the name was not found there and every owned shiny was announced.
	 */
	static boolean owned(Entity e) {
		return e instanceof Tameable t && t.getOwnerUuid() != null;
	}

	static String direction(MinecraftClient mc, Entity e) {
		double dx = e.getX() - mc.player.getX(), dz = e.getZ() - mc.player.getZ();
		double a = Math.toDegrees(Math.atan2(dx, -dz)); // 0 = north, 90 = east
		String[] d = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};
		return d[(int) Math.round(((a % 360) + 360) % 360 / 45.0) % 8];
	}

	public static void hud(DrawContext g) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Config.get().spawnAlert || hits.isEmpty() || mc.player == null || mc.world == null || mc.options.hudHidden) return;
		int sw = g.getScaledWindowWidth();
		PoxHud.draw(g, P, "PoxMon spawn alert", () -> {
			PoxPanel.Builder p = PoxPanel.begin(P, 170);
			p.accent(Theme.CONFLICT);
			p.header("SPAWN ALERT", hits.size() + "");
			for (Hit h : hits) {
				Entity e = mc.world.getEntityById(h.entityId());
				if (e == null) continue;
				int dist = (int) Math.round(Math.sqrt(e.squaredDistanceTo(mc.player)));
				p.row("hit", (h.shiny() ? "★ " : "") + h.name() + " " + h.level(), dist + " m " + shortDir(direction(mc, e)),
					h.shiny() ? Theme.CONFLICT : PoxPanel.TEXT, PoxPanel.TEXT_DIM);
				p.text("where", e.getBlockX() + " " + e.getBlockY() + " " + e.getBlockZ(), PoxPanel.TEXT_MUTED);
			}
			p.draw(g, sw / 2 + 110, 4);
		});
	}

	static String shortDir(String d) {
		StringBuilder b = new StringBuilder();
		for (String part : d.split("-")) b.append(Character.toUpperCase(part.charAt(0)));
		return b.toString().toUpperCase(Locale.ROOT);
	}
}

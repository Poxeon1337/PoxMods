package dev.pox.poxjournal;

import net.minecraft.advancement.AdvancementDisplay;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.advancement.AdvancementProgress;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.AdvancementUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.Identifier;
import net.minecraft.world.biome.Biome;
import dev.pox.poxjournal.core.PoxEvents;
import dev.pox.poxjournal.core.PoxParty;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Writes the journal by itself: play time, new biomes / dimensions, new items, Pokémon, advancements (from the game),
 * deaths, pictures and waypoints (from the shared shared events, so nothing is hooked twice) and builds ({@link Builds}).
 */
public final class Recorder {
	private Recorder() {}

	private static int ticks;
	/** Ticks in the world since joining; the party and inventory need a moment to arrive. */
	private static int inWorld;
	private static String lastDim;

	public static void tick(MinecraftClient mc) {
		Store.tick();
		ClientPlayerEntity p = mc.player;
		if (p == null || mc.world == null || !Store.loaded() || Store.readingOther()) {
			inWorld = 0;
			lastDim = null;
			return;
		}
		inWorld++;
		Config c = Config.get();
		Store.Data d = Store.data();
		// play time: real seconds in the world (not while a singleplayer game is paused)
		if (++ticks % 20 == 0 && c.playtime && !mc.isPaused()) {
			d.playtime.merge(LocalDate.now().toString(), 1, Integer::sum);
			Store.changed();
		}
		if (inWorld > 40) Track.tick(mc);
		if (inWorld < 60 || ticks % 10 != 0) return; // wait 3 s after joining, then look twice a second
		if (!d.seeded) seed(mc, d);
		dimension(mc, d, c);
		biome(mc, d, c);
		items(p, d, c);
		if (ticks % 20 == 0) pokemon(d, c);
		Builds.tick(mc);
	}

	/** First visit of a world with PoxJournal: what is already there is not news. */
	private static void seed(MinecraftClient mc, Store.Data d) {
		d.seeded = true;
		ClientPlayerEntity p = mc.player;
		for (ItemStack s : p.getInventory().main) if (!s.isEmpty()) d.seenItems.add(id(s));
		for (ItemStack s : p.getInventory().armor) if (!s.isEmpty()) d.seenItems.add(id(s));
		for (ItemStack s : p.getInventory().offHand) if (!s.isEmpty()) d.seenItems.add(id(s));
		d.seenDims.add(mc.world.getRegistryKey().getValue().toString());
		String b = biomeId(mc);
		if (b != null) d.seenBiomes.add(b);
		Entry e = new Entry();
		e.kind = Kind.NOTE.name();
		e.title = "Journal started";
		e.detail = "From now on PoxJournal writes down what happens here";
		at(e, mc);
		Store.add(e);
	}

	private static void dimension(MinecraftClient mc, Store.Data d, Config c) {
		String dim = mc.world.getRegistryKey().getValue().toString();
		if (dim.equals(lastDim)) return;
		lastDim = dim;
		if (!d.seenDims.add(dim)) return;
		Store.changed();
		if (!c.dimensions) return;
		Entry e = new Entry();
		e.kind = Kind.PLACE.name();
		e.title = "New dimension: " + Names.dimension(dim);
		at(e, mc);
		announce(Store.add(e));
	}

	private static String biomeId(MinecraftClient mc) {
		try {
			// an unloaded chunk would answer with the default biome (plains)
			if (!mc.world.isChunkLoaded(mc.player.getBlockPos())) return null;
			RegistryEntry<Biome> b = mc.world.getBiome(mc.player.getBlockPos());
			return b.getKey().map(k -> k.getValue().toString()).orElse(null);
		} catch (Throwable t) {
			return null;
		}
	}

	private static void biome(MinecraftClient mc, Store.Data d, Config c) {
		String b = biomeId(mc);
		if (b == null || !d.seenBiomes.add(b)) return;
		Store.changed();
		if (!c.biomes) return;
		Entry e = new Entry();
		e.kind = Kind.PLACE.name();
		e.title = "New biome: " + Names.biome(b);
		e.detail = Names.dimension(mc.world.getRegistryKey().getValue().toString());
		at(e, mc);
		announce(Store.add(e));
	}

	private static String id(ItemStack s) {
		return Registries.ITEM.getId(s.getItem()).toString();
	}

	private static void items(ClientPlayerEntity p, Store.Data d, Config c) {
		Set<String> now = new HashSet<>();
		for (ItemStack s : p.getInventory().main) if (!s.isEmpty()) now.add(id(s));
		for (ItemStack s : p.getInventory().armor) if (!s.isEmpty()) now.add(id(s));
		for (ItemStack s : p.getInventory().offHand) if (!s.isEmpty()) now.add(id(s));
		for (String id : now) {
			if (!d.seenItems.add(id)) continue;
			Store.changed();
			boolean rare = c.rareItems && c.rareList.contains(id);
			if (!rare && !c.everyNewItem) continue;
			// a flower picked for the first time is pressed into the day's page
			if (c.flowers && isFlower(id)) {
				Store.today().flowers.add(id);
				Store.changed();
			}
			Entry e = new Entry();
			e.kind = Kind.FIND.name();
			String name = name(id);
			e.title = (rare ? "Rare find: " : "First ") + name;
			e.detail = rare ? "On your rare list" : "New item in this world";
			at(e, MinecraftClient.getInstance());
			e.y = p.getBlockY();
			Store.add(e);
			if (rare || c.hintItems) announce(e);
		}
	}

	private static boolean isFlower(String itemId) {
		Identifier i = Identifier.tryParse(itemId);
		if (i == null) return false;
		try {
			return new ItemStack(Registries.ITEM.get(i)).isIn(net.minecraft.registry.tag.ItemTags.FLOWERS);
		} catch (Throwable t) {
			return false;
		}
	}

	private static String name(String itemId) {
		Identifier i = Identifier.tryParse(itemId);
		if (i == null) return itemId;
		return Registries.ITEM.get(i).getName().getString();
	}

	private static void pokemon(Store.Data d, Config c) {
		if (!PoxParty.available()) return;
		List<PoxParty.Member> party = PoxParty.members();
		if (party.isEmpty()) return;
		if (!d.monsSeeded) {
			// first look in this world: the party the player already has is not news
			d.monsSeeded = true;
			for (PoxParty.Member m : party) d.seenMons.add(m.uuid().toString());
			Store.changed();
			return;
		}
		for (PoxParty.Member m : party) {
			if (!d.seenMons.add(m.uuid().toString())) continue;
			Store.changed();
			if (!c.pokemon) continue;
			// more of the same kind today: counted on that line
			if (!m.shiny() && Mons.join(m.name(), m.level(), java.time.LocalDate.now())) continue;
			Entry e = new Entry();
			e.kind = Kind.POKEMON.name();
			e.title = "New Pokémon: " + m.name() + " (Lv " + m.level() + ")" + (m.shiny() ? " - shiny" : "");
			e.detail = Mons.PARTY + " (caught, traded or given)";
			at(e, MinecraftClient.getInstance());
			announce(Store.add(e));
		}
	}

	// ------------------------------------------------------------------ from the shared events

	public static void event(PoxEvents.Event ev) {
		if (!Store.loaded() || Store.readingOther()) return;
		Config c = Config.get();
		Entry e = new Entry();
		e.source = ev.source();
		if (ev.hasPos()) {
			e.dim = ev.dimension();
			e.x = ev.x();
			e.y = ev.y();
			e.z = ev.z();
		}
		switch (ev.type()) {
			case PoxEvents.DEATH -> {
				if (!c.deaths) return;
				e.kind = Kind.DEATH.name();
				e.title = Names.deathTitle(ev.title(), ev.data("player"));
				String lvl = ev.data("level");
				e.detail = lvl != null && !"0".equals(lvl) ? "Level " + lvl + " when you died" : "";
			}
			case PoxEvents.PICTURE -> {
				if (!c.pictures) return;
				e.kind = Kind.PICTURE.name();
				e.file = ev.data("file");
				e.title = "poxphoto".equals(ev.source()) ? "Picture from the phone" : "Screenshot";
				e.detail = e.file == null ? "" : e.file;
			}
			case PoxEvents.WAYPOINT -> {
				if (!c.waypoints) return;
				e.kind = Kind.PLACE.name();
				e.title = "Waypoint: " + ev.title();
				e.detail = e.hasPos() ? Names.dimension(e.dim) : "";
			}
			default -> {
				return;
			}
		}
		Entry added = Store.add(e);
		if (PoxEvents.DEATH.equals(ev.type())) Track.died(added);
		announce(added);
	}

	// ------------------------------------------------------------------ advancements (mixin)

	/** After the game took in an advancement update: the ones it shows a toast for are written down too. */
	public static void advancements(AdvancementUpdateS2CPacket packet) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!Store.loaded() || Store.readingOther() || mc.getNetworkHandler() == null) return;
		Store.Data d = Store.data();
		var manager = mc.getNetworkHandler().getAdvancementHandler();
		for (Map.Entry<Identifier, AdvancementProgress> en : packet.getAdvancementsToProgress().entrySet()) {
			AdvancementProgress pr = en.getValue();
			if (!pr.isDone()) continue;
			String id = en.getKey().toString();
			boolean fresh = d.seenAdvancements.add(id);
			if (fresh) Store.changed();
			if (packet.shouldClearCurrent() || !fresh) continue; // the full list on joining is not news
			AdvancementEntry a = manager.get(en.getKey());
			AdvancementDisplay disp = a == null ? null : a.value().display().orElse(null);
			if (disp == null || !disp.shouldShowToast() || !Config.get().advancements) continue;
			Entry e = new Entry();
			e.kind = Kind.ADVANCEMENT.name();
			e.title = "Advancement: " + disp.getTitle().getString();
			e.detail = disp.getDescription().getString();
			at(e, mc);
			announce(Store.add(e));
		}
	}

	// ------------------------------------------------------------------ helpers

	public static void at(Entry e, MinecraftClient mc) {
		if (mc.player == null || mc.world == null) return;
		e.dim = mc.world.getRegistryKey().getValue().toString();
		e.x = mc.player.getBlockX();
		e.y = mc.player.getBlockY();
		e.z = mc.player.getBlockZ();
	}

	public static void announce(Entry e) {
		if (e != null) Hint.show(e);
	}
}

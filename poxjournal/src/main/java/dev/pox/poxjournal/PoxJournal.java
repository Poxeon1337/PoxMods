package dev.pox.poxjournal;

import dev.pox.poxjournal.book.BookScreen;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import dev.pox.poxjournal.core.PoxEvents;

/**
 * PoxJournal: a diary per world / server that writes itself. Deaths (place and cause), finds, new biomes and
 * dimensions, Pokémon, builds, pictures, advancements and the play time per day go onto a timeline; the player adds
 * notes, tags and build projects. Searchable, filterable.
 */
public final class PoxJournal implements ClientModInitializer {
	public static final String MOD_ID = "poxjournal";
	public static final Logger LOG = LoggerFactory.getLogger("PoxJournal");
	public static final int COLOR = 0xF59E0B;

	public static KeyBinding openKey, noteKey, stepsKey;

	@Override
	public void onInitializeClient() {
		dev.pox.poxjournal.core.PoxViewers.markPrivate(Hint.LOST, Expeditions.HUD); // they point at places
		Config.load();
		openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxjournal.open", InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_J, "key.categories.poxjournal"));
		// a quick note without the book: no key at first (set one in Controls), nothing taken from other mods
		noteKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxjournal.note", InputUtil.Type.KEYSYM,
			InputUtil.UNKNOWN_KEY.getCode(), "key.categories.poxjournal"));
		stepsKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxjournal.footprints", InputUtil.Type.KEYSYM,
			InputUtil.UNKNOWN_KEY.getCode(), "key.categories.poxjournal"));
		ClientTickEvents.END_CLIENT_TICK.register(PoxJournal::tick);
		// footprints and opened chests: drawn after the solid world, so walls hide them and glass does not
		net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.AFTER_ENTITIES.register(Steps::render);
		net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (world.isClient) Steps.clickedBlock(hit.getBlockPos());
			return net.minecraft.util.ActionResult.PASS;
		});
		net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> Steps.screenOpened(screen));
		dev.pox.poxjournal.book.Recap.register();
		PoxEvents.listen(Recorder::event);
		HudRenderCallback.EVENT.register((g, t) -> {
			Hint.render(g);
			Hint.renderLost(g);
			Expeditions.render(g);
		});
		ClientPlayConnectionEvents.JOIN.register((h, sender, mc) -> {
			Track.joined();
			Steps.clear();
			dev.pox.poxjournal.book.Recap.joined();
		});
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClient) Track.hit(entity);
			return net.minecraft.util.ActionResult.PASS;
		});
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(() -> {
			dev.pox.poxjournal.book.Recap.leaving();
			Store.unload();
			Builds.reset();
			Atlas.free();
			Steps.clear();
		}));
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Store.save());
		// today's entries as marks on a map mod's map (setting, off unless switched on)
		dev.pox.poxjournal.core.PoxMapMarks.source(MOD_ID, PoxJournal::mapMarks);
		// pieces cut out of a map mod's map are glued into the atlas
		Atlas.register();
	}

	private static java.util.List<dev.pox.poxjournal.core.PoxMapMarks.Mark> mapMarks(String dim) {
		java.util.List<dev.pox.poxjournal.core.PoxMapMarks.Mark> out = new java.util.ArrayList<>();
		if (!Config.get().mapMarks || !Store.loaded() || Store.readingOther()) return out;
		for (Entry e : Store.of(java.time.LocalDate.now())) {
			if (!e.hasPos() || !dim.equals(e.dim)) continue;
			String t = e.local().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) + "  " + e.title;
			out.add(new dev.pox.poxjournal.core.PoxMapMarks.Mark(e.dim, e.x, e.y, e.z, dev.pox.poxjournal.book.Pages.ink(e.kind()) & 0xFFFFFF, t));
		}
		return out;
	}

	private static void tick(MinecraftClient mc) {
		Recorder.tick(mc);
		Steps.tick(mc);
		while (stepsKey.wasPressed()) Steps.toggle(mc);
		if (Store.loaded() && !Store.readingOther()) Expeditions.tick(mc);
		dev.pox.poxjournal.book.Recap.tick();
		while (noteKey.wasPressed()) {
			if (mc.currentScreen == null && Store.loaded()) mc.setScreen(new dev.pox.poxjournal.book.QuickNote());
		}
		while (openKey.wasPressed()) {
			if (mc.currentScreen != null) continue;
			// right after a picture: the book opens at it, ready for a caption
			Entry e = Hint.current();
			if (e != null && e.kind() == Kind.PICTURE) BookScreen.pendingCaption = e;
			mc.setScreen(new BookScreen(null, false));
		}
	}

}

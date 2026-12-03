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
 * notes, tags and build projects. Searchable, filterable, also in the Pox phone.
 */
public final class PoxJournal implements ClientModInitializer {
	public static final String MOD_ID = "poxjournal";
	public static final Logger LOG = LoggerFactory.getLogger("PoxJournal");
	public static final int COLOR = 0xF59E0B;

	public static KeyBinding openKey;

	@Override
	public void onInitializeClient() {
		Config.load();
		openKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.poxjournal.open", InputUtil.Type.KEYSYM,
			GLFW.GLFW_KEY_J, "key.categories.poxjournal"));
		ClientTickEvents.END_CLIENT_TICK.register(PoxJournal::tick);
		PoxEvents.listen(Recorder::event);
		HudRenderCallback.EVENT.register((g, t) -> {
			Hint.render(g);
			Hint.renderLost(g);
		});
		ClientPlayConnectionEvents.JOIN.register((h, sender, mc) -> Track.joined());
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClient) Track.hit(entity);
			return net.minecraft.util.ActionResult.PASS;
		});
		ClientPlayConnectionEvents.DISCONNECT.register((h, mc) -> mc.execute(() -> {
			Store.unload();
			Builds.reset();
		}));
		ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> Store.save());
	}

	private static void tick(MinecraftClient mc) {
		Recorder.tick(mc);
		while (openKey.wasPressed()) {
			if (mc.currentScreen != null) continue;
			// right after a picture: the book opens at it, ready for a caption
			Entry e = Hint.current();
			if (e != null && e.kind() == Kind.PICTURE) BookScreen.pendingCaption = e;
			mc.setScreen(new BookScreen(null, false));
		}
	}

}

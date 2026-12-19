package dev.pox.poxhotbar.party;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.pox.poxhotbar.Config;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import org.lwjgl.opengl.GL11;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

/**
 * 2.14.0 (owner 2026-12-19): Cobblemon draws its HUD (party list, battle overlay with tiles and messages, ride
 * controls; the Cobblemon Delta client draws its battle overlay in the same hook) as the very first layer of the HUD,
 * so every other HUD part, Pox panels included, lay on top of it. With "Cobblemon above other HUD" on, that hook is
 * held back when Minecraft calls it ({@code CobblemonClientLayerMixin}) and called here instead, after the other
 * mods' HUD parts: this listener is put behind them ({@code HudCallbacks.refresh}), together with PoxHud's own party
 * tiles and the other HUD listeners of Cobblemon and its Delta client. The depth buffer is cleared first, so nothing
 * drawn before (3D items, models) pokes through.
 */
public final class CobbleLayer implements HudRenderCallback {
	public static final CobbleLayer INSTANCE = new CobbleLayer();

	private CobbleLayer() {}

	/** Cobblemon's hook was asked for this frame (it is only asked while the HUD is shown) */
	private static boolean pending;
	private static float pendingDelta;
	/** inside our own call of the hook: let it run */
	private static boolean running;
	private static MethodHandle hook;
	private static boolean broken;

	/** Cobblemon's hook is held back now (called from the mixin at its start). */
	public static boolean holdBack(float delta) {
		if (running || broken || !Config.cobbleOnTop) return false;
		if (!MinecraftClient.getInstance().isOnThread()) return false;
		pending = true;
		pendingDelta = delta;
		return true;
	}

	@Override
	public void onHudRender(DrawContext ctx, RenderTickCounter tick) {
		boolean drawHook = pending;
		pending = false;
		if (!drawHook) {
			PartyHud.render(ctx, tick);
			BattleSample.draw(ctx);
			return;
		}
		// everything drawn so far is finished; what comes now lies on top
		ctx.draw();
		RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, MinecraftClient.IS_SYSTEM_MAC);
		RenderSystem.enableDepthTest(); // as inside InGameHud's layers, where the hook normally runs
		try {
			PartyHud.render(ctx, tick);
			callHook(ctx, pendingDelta);
			BattleSample.draw(ctx);
		} finally {
			ctx.draw();
			RenderSystem.disableDepthTest();
		}
	}

	private static void callHook(DrawContext ctx, float delta) {
		MethodHandle h = hook;
		if (h == null) {
			try {
				Class<?> c = Class.forName("com.cobblemon.mod.common.client.CobblemonClient");
				Object instance = c.getField("INSTANCE").get(null);
				h = MethodHandles.publicLookup()
						.findVirtual(c, "beforeChatRender", MethodType.methodType(void.class, DrawContext.class, float.class))
						.bindTo(instance);
				hook = h;
			} catch (Throwable t) {
				broken = true; // from now on Cobblemon draws at its own place again
				dev.pox.poxhotbar.editor.EditorGuard.LOG.warn("Cobblemon's HUD cannot be drawn on top (Cobblemon changed?)", t);
				return;
			}
		}
		running = true;
		try {
			h.invokeExact(ctx, delta);
		} catch (RuntimeException | Error e) {
			throw e; // as if Cobblemon had thrown at its usual place
		} catch (Throwable t) {
			throw new RuntimeException(t);
		} finally {
			running = false;
		}
	}

	/** Bench: the hook was held back this frame and drawn by this layer. */
	public static boolean active() {
		return Config.cobbleOnTop && !broken;
	}
}

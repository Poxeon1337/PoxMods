package dev.pox.inventory;

import dev.pox.inventory.ui.Icon;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.hit.EntityHitResult;
import org.lwjgl.glfw.GLFW;

/**
 * Tool protection: a held tool / weapon with little durability left cannot be used (attack and use are
 * blocked), so it does not break. Hold Alt to use it anyway. Warns with a pop-up and a sound.
 */
public final class ToolGuard {
	private ToolGuard() {}

	private static long lastWarn;
	private static String lastKey;
	private static boolean lastProtected;

	public static int percentLeft(ItemStack st) {
		int max = st.getMaxDamage();
		if (max <= 0) return 100;
		return (int) Math.floor((max - st.getDamage()) * 100.0 / max);
	}

	public static boolean isProtected(ItemStack st) {
		return Config.toolGuard && st != null && !st.isEmpty() && st.isDamageable() && percentLeft(st) <= Config.toolGuardPercent;
	}

	private static boolean altDown(MinecraftClient mc) {
		long h = mc.getWindow().getHandle();
		return InputUtil.isKeyPressed(h, GLFW.GLFW_KEY_LEFT_ALT) || InputUtil.isKeyPressed(h, GLFW.GLFW_KEY_RIGHT_ALT);
	}

	/**
	 * Right click on an entity (villager, wandering trader, server NPC, armour stand ...) does not wear the item,
	 * so it stays allowed. Items that do lose durability when used on mobs stay blocked.
	 */
	private static boolean entityUseAllowed(MinecraftClient mc, ItemStack held) {
		if (!Config.toolGuardEntities || !(mc.crosshairTarget instanceof EntityHitResult)) return false;
		String id = String.valueOf(Registries.ITEM.getId(held.getItem()));
		return !id.equals("minecraft:shears") && !id.equals("minecraft:flint_and_steel") && !id.equals("minecraft:brush");
	}

	/** Runs at the start of every client tick, before vanilla reads the attack / use keys. */
	public static void startTick(MinecraftClient mc) {
		if (mc.player == null) return;
		ItemStack main = mc.player.getMainHandStack();
		boolean prot = isProtected(main);

		// pop-up + sound when the held tool just crossed the limit
		String key = main.isEmpty() ? "" : Pickups.key(main);
		if (prot && !lastProtected && key.equals(lastKey)) {
			Pickups.warn(Icon.SHIELD, main, main.getName().getString() + " is now protected");
			if (Config.toolGuardSound) Pickups.sound("block.anvil.land", 1.4f, 0.35f);
		}
		lastKey = key;
		lastProtected = prot;

		if (!prot || mc.currentScreen != null || altDown(mc)) return;
		boolean blocked = false;
		while (mc.options.attackKey.wasPressed()) blocked = true; // short clicks
		boolean npc = entityUseAllowed(mc, main);
		if (!npc) while (mc.options.useKey.wasPressed()) blocked = true;
		if (mc.options.attackKey.isPressed()) { // held buttons (mining, using)
			mc.options.attackKey.setPressed(false);
			blocked = true;
		}
		if (!npc && mc.options.useKey.isPressed()) {
			mc.options.useKey.setPressed(false);
			blocked = true;
		}
		long now = System.currentTimeMillis();
		if (blocked && now - lastWarn > 1500) {
			lastWarn = now;
			Pickups.warn(Icon.SHIELD, main, main.getName().getString() + " protected (" + percentLeft(main) + "%, hold Alt)");
			if (Config.toolGuardSound) Pickups.sound("block.note_block.bass", 0.5f, 0.8f);
		}
	}
}

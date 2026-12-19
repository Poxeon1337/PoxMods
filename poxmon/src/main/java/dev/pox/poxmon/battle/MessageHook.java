package dev.pox.poxmon.battle;

import dev.pox.poxmon.PoxMon;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * Reads Cobblemon's battle message packets before Cobblemon shows them (owner 2026-12-19: stat changes were missed).
 * Cobblemon cuts every message into lines of the battle log's width before anyone else sees it, so a long message
 * ("Benny's Garchomp's Attack rose sharply!") never matched as a whole. The packet still has the whole message as a
 * translation key with its arguments. Done with Fabric API only: Cobblemon's own receiver is taken out and called
 * again by ours, right after PoxMon has read the messages, so the game shows them exactly as before.
 */
public final class MessageHook {
	private MessageHook() {}

	public static volatile boolean active;
	public static int packets;
	private static Object lastPacket;

	/** Once, after every mod has registered its receivers (client started). */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void install() {
		if (active) return;
		try {
			Class<?> pc = Class.forName("com.cobblemon.mod.common.net.messages.client.battle.BattleMessagePacket");
			Object companion = pc.getField("Companion").get(null);
			Identifier id = (Identifier) companion.getClass().getMethod("getID").invoke(companion);
			ClientPlayNetworking.PlayPayloadHandler old = ClientPlayNetworking.unregisterGlobalReceiver(id);
			if (old == null) {
				PoxMon.LOG.warn("PoxMon: Cobblemon's battle messages have no receiver to read along ({})", id);
				return;
			}
			ClientPlayNetworking.PlayPayloadHandler mine = (payload, ctx) -> {
				try {
					read(payload);
				} catch (Throwable t) {
					PoxMon.LOG.warn("PoxMon: battle message: {}", t.toString());
				}
				old.receive((CustomPayload) payload, ctx);
			};
			ClientPlayNetworking.registerGlobalReceiver(new CustomPayload.Id(id), mine);
			active = true;
			PoxMon.LOG.info("PoxMon: reading Cobblemon's battle messages as they arrive");
		} catch (Throwable t) {
			PoxMon.LOG.warn("PoxMon: cannot read battle message packets ({}), using the battle log's lines", t.toString());
		}
	}

	static void read(Object packet) throws Exception {
		if (packet == lastPacket) return;
		lastPacket = packet;
		packets++;
		Object list = packet.getClass().getMethod("getMessages").invoke(packet);
		if (!(list instanceof List<?> l)) return;
		BattleLog.tick(); // a battle that just began is known before its first messages
		for (Object o : l) if (o instanceof Text t) BattleLog.message(t);
	}
}

package dev.pox.poxprinter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxprinter.Printer;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.PlayerInteractBlockC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Notes every look the server is told (own movement, teleports answered by the game, other mods): a block that faces a
 * direction is only placed when the server really has the look it needs. Riding, that look leaves together with the click.
 */
@Mixin(ClientConnection.class)
public abstract class ClientConnectionMixin {
	@WrapMethod(method = "send(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/PacketCallbacks;Z)V")
	private void poxprinter$look(Packet<?> packet, PacketCallbacks callbacks, boolean flush, Operation<Void> original) {
		float[] l = Printer.ridingLook;
		if (l != null && packet instanceof PlayerInteractBlockC2SPacket) {  // look, click, look back in one go
			Printer.ridingLook = null;
			original.call(new PlayerMoveC2SPacket.LookAndOnGround(l[0], l[1], false), null, false);
			original.call(packet, callbacks, false);
			original.call(new PlayerMoveC2SPacket.LookAndOnGround(l[2], l[3], false), null, true);
			Printer.told(l[2], l[3]);
			return;
		}
		original.call(packet, callbacks, flush);
		if (packet instanceof PlayerMoveC2SPacket m) { if (m.changesLook()) Printer.told(m.getYaw(0), m.getPitch(0)); }
		else if (packet instanceof PlayerInteractItemC2SPacket i) Printer.told(i.getYaw(), i.getPitch());
	}
}

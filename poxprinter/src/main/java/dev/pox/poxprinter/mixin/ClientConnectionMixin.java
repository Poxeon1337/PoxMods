package dev.pox.poxprinter.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.pox.poxprinter.Printer;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.PlayerInteractItemC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Notes every look the server is told (own movement, teleports answered by the game, other mods): a block that faces a
 * direction is only placed when the server really has the look it needs.
 */
@Mixin(ClientConnection.class)
public abstract class ClientConnectionMixin {
	@WrapMethod(method = "send(Lnet/minecraft/network/packet/Packet;Lnet/minecraft/network/PacketCallbacks;Z)V")
	private void poxprinter$look(Packet<?> packet, PacketCallbacks callbacks, boolean flush, Operation<Void> original) {
		original.call(packet, callbacks, flush);
		if (packet instanceof PlayerMoveC2SPacket m) { if (m.changesLook()) Printer.told(m.getYaw(0), m.getPitch(0)); }
		else if (packet instanceof PlayerInteractItemC2SPacket i) Printer.told(i.getYaw(), i.getPitch());
	}
}

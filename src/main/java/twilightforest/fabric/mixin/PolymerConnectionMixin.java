package twilightforest.fabric.mixin;

import io.netty.channel.ChannelFutureListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import twilightforest.compat.polymer.TFPolymer;
import twilightforest.compat.polymer.TFVanillaDialogs;
import twilightforest.compat.polymer.TFVanillaNetworking;

@Mixin(ServerCommonPacketListenerImpl.class)
public class PolymerConnectionMixin {
	@ModifyVariable(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V", at = @At("HEAD"), argsOnly = true)
	private Packet<?> twilightforest$vanillaRegistry(Packet<?> packet) {
		return TFVanillaNetworking.registryPacket(packet);
	}

	@Inject(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V", at = @At("HEAD"), cancellable = true)
	private void twilightforest$vanillaPayload(Packet<?> packet, ChannelFutureListener listener, CallbackInfo ci) {
		if (packet instanceof ClientboundCustomPayloadPacket custom && TFPolymer.owns(custom.payload().type().id())) {
			if ((Object) this instanceof ServerGamePacketListenerImpl game) {
				TFVanillaNetworking.send(game, custom.payload());
			}
			ci.cancel();
			return;
		}
		if (packet instanceof ClientboundEntityEventPacket eventPacket
			&& (Object) this instanceof ServerGamePacketListenerImpl game
			&& game.player != null
			&& TFVanillaNetworking.shouldSuppressEntityEvent(game.player.level(), eventPacket)) {
			ci.cancel();
		}
	}

	@Inject(method = "handleCustomClickAction", at = @At("HEAD"), cancellable = true)
	private void twilightforest$vanillaDialogClick(ServerboundCustomClickActionPacket packet, CallbackInfo ci) {
		if (TFPolymer.owns(packet.id()) && (Object) this instanceof ServerGamePacketListenerImpl game) {
			var server = game.player.level().getServer();
			server.execute(() -> TFVanillaDialogs.handleAction(game.player, packet.id(), packet.payload().orElse(null)));
			ci.cancel();
		}
	}
}

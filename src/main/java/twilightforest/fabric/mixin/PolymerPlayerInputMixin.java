package twilightforest.fabric.mixin;

import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import twilightforest.compat.polymer.TFVanillaControls;

@Mixin(ServerGamePacketListenerImpl.class)
public class PolymerPlayerInputMixin {
	@Shadow public ServerPlayer player;

	@Inject(method = "handlePlayerInput", at = @At("TAIL"))
	private void twilightforest$input(ServerboundPlayerInputPacket packet, CallbackInfo ci) {
		TFVanillaControls.input(this.player, packet.input());
	}

	@Inject(method = "handlePlayerAction", at = @At("HEAD"), cancellable = true)
	private void twilightforest$equipment(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
		// 首次在网络线程进入时交给原版排队，实际处理只在服务端线程进行。
		if (this.player.level().getServer().isSameThread()
			&& packet.getAction() == ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND
			&& TFVanillaControls.open(this.player)) {
			ci.cancel();
		}
	}
}

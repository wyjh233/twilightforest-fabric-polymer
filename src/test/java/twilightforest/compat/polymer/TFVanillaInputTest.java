package twilightforest.compat.polymer;

import net.minecraft.world.entity.player.Input;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TFVanillaInputTest {
	private static final Input JUMP = new Input(false, false, false, false, true, false, false);
	private static final Input LEFT = new Input(false, false, true, false, false, false, false);
	private static final Input RIGHT = new Input(false, false, false, true, false, false, false);

	@Test void airborneJumpRequiresReleaseAndAnotherPress() {
		TFInputGestures state = new TFInputGestures();
		assertFalse(state.input(JUMP, 1, true).jump());
		state.tick(false);
		assertFalse(state.input(JUMP, 2, false).jump());
		assertFalse(state.input(Input.EMPTY, 3, false).jump());
		assertTrue(state.input(JUMP, 4, false).jump());
		assertFalse(state.input(JUMP, 5, false).jump());
	}

	@Test void walkingOffAnEdgeAllowsTheFirstAirbornePress() {
		TFInputGestures state = new TFInputGestures();
		state.tick(false);
		assertTrue(state.input(JUMP, 1, false).jump());
		state.tick(true);
		assertFalse(state.input(Input.EMPTY, 2, true).jump());
		assertFalse(state.input(JUMP, 3, true).jump());
	}

	@Test void sidestepRequiresTwoDistinctPressesInTheWindow() {
		TFInputGestures state = new TFInputGestures();
		assertFalse(state.input(LEFT, 1, true).left());
		assertFalse(state.input(LEFT, 2, true).left());
		state.input(Input.EMPTY, 3, true);
		assertTrue(state.input(LEFT, 8, true).left());
		state.input(Input.EMPTY, 9, true);
		assertFalse(state.input(LEFT, 10, true).left());
		state.input(Input.EMPTY, 11, true);
		assertFalse(state.input(LEFT, 18, true).left());
	}

	@Test void directionWindowsAreIndependentAndOppositeKeysDoNotTrigger() {
		TFInputGestures state = new TFInputGestures();
		state.input(LEFT, 1, true);
		assertFalse(state.input(RIGHT, 2, true).right());
		state.input(Input.EMPTY, 3, true);
		assertTrue(state.input(RIGHT, 4, true).right());
		state.input(Input.EMPTY, 5, true);
		var both = state.input(new Input(false, false, true, true, false, false, false), 6, true);
		assertFalse(both.left());
		assertFalse(both.right());
	}

	@Test void inputMixinsMatchActualVanillaPacketMethods() throws Exception {
		Class<?> handler = net.minecraft.server.network.ServerGamePacketListenerImpl.class;
		assertNotNull(handler.getDeclaredMethod("handlePlayerInput", net.minecraft.network.protocol.game.ServerboundPlayerInputPacket.class));
		assertNotNull(handler.getDeclaredMethod("handlePlayerAction", net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.class));
	}
}

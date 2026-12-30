package twilightforest.compat.polymer;

import java.util.Arrays;

/** 原版六行容器到原拆解台逻辑槽位的双向映射。 */
public final class TFMenuLayout {
	public static final int[] BUTTONS = {45, 46, 47, 49, 50, 51};
	private static final int[] CLIENT_TO_SERVER = new int[90];
	private static final int[] SERVER_TO_CLIENT = new int[56];
	static {
		Arrays.fill(CLIENT_TO_SERVER, -1);
		map(0, 0); map(8, 1);
		for (int row = 0; row < 3; row++) for (int column = 0; column < 3; column++) {
			map(10 + row * 9 + column, 2 + row * 3 + column);
			map(14 + row * 9 + column, 11 + row * 3 + column);
		}
		for (int i = 0; i < 36; i++) map(54 + i, 20 + i);
	}
	private TFMenuLayout() {}
	private static void map(int client, int server) { CLIENT_TO_SERVER[client] = server; SERVER_TO_CLIENT[server] = client; }
	public static int serverSlot(int client) { return client >= 0 && client < 90 ? CLIENT_TO_SERVER[client] : -1; }
	public static int clientSlot(int server) { return server >= 0 && server < 56 ? SERVER_TO_CLIENT[server] : -1; }
	public static int operation(int client) {
		for (int i = 0; i < BUTTONS.length; i++) if (BUTTONS[i] == client) return i;
		return -1;
	}
}

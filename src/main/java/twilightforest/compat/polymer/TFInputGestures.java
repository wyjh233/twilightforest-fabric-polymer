package twilightforest.compat.polymer;

import net.minecraft.world.entity.player.Input;

/** 只识别原版已经上报的按键边沿，不根据位置包猜测玩家意图。 */
public final class TFInputGestures {
	public record Actions(boolean jump,boolean left,boolean right) {}
	private Input previous=Input.EMPTY;
	private int leftTick=-1000,rightTick=-1000;
	private boolean jumpArmed;
	public void tick(boolean onGround) {
		if(onGround)this.jumpArmed=false;
		else if(!this.previous.jump())this.jumpArmed=true;
	}
	public Actions input(Input input,int tick,boolean onGround) {
		boolean jump=input.jump()&&!this.previous.jump()&&!onGround&&this.jumpArmed;
		if(jump)this.jumpArmed=false;
		boolean left=false,right=false;
		if(input.left()&&!input.right()&&!this.previous.left()) {left=tick-this.leftTick<=7;this.leftTick=left?-1000:tick;}
		if(input.right()&&!input.left()&&!this.previous.right()) {right=tick-this.rightTick<=7;this.rightTick=right?-1000:tick;}
		this.previous=input;
		this.tick(onGround);
		return new Actions(jump,left,right);
	}
	public Input current() {return this.previous;}
}

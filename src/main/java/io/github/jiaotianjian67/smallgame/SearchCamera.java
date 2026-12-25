package io.github.jiaotianjian67.smallgame;

/** One seat. The activating Shift must be released before counting another press. */
final class SearchCamera {
    boolean flying=true,armed;
    private int held;
    static final int HOLD=60;
    int held(){return held;}
    String progress(){
        if(held==0)return "";
        int bars=Math.min(20,held*20/HOLD);
        return "§e解除固定 §a"+"▰".repeat(bars)+"§7"+"▱".repeat(20-bars)+" §f"+(held*100/HOLD)+"%";
    }
    // Only a fresh request immediately after an unlock may survive a delayed ground packet.
    static final class Landing {
        private int remaining=10;
        private boolean requested;
        boolean consume(boolean press,boolean grounded){
            if(remaining<=0)return false;
            remaining--;
            requested|=press;
            if(!grounded)return false;
            remaining=0;
            return requested;
        }
        boolean done(){return remaining==0;}
    }
    SearchCamera(boolean down){armed=!down;}
    private boolean returnToFlight;
    boolean update(boolean down){
        if(!down){
            if(held>0&&held<HOLD&&returnToFlight)flying=true;
            armed=true;held=0;returnToFlight=false;return false;
        }
        if(!armed)return false;
        if(held==0)returnToFlight=!flying;
        flying=false;
        return ++held>=HOLD;
    }
    static boolean inside(double x,double y,double z,int edge){
        return Math.abs(x)<=edge+.49&&Math.abs(z)<=edge+.49&&y>=1&&y<=12;
    }
}

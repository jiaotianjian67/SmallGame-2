package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;

/** Public config uses one-based slots. Runtime input and packet slots are zero-based. */
record Loadout(int toolSlot,int firstSlot,int lastSlot,int initial,int yieldPerLayer) {
    static Loadout parse(JsonObject data){
        return data==null?null:new Loadout(data.get("toolSlot").getAsInt(),data.get("firstSlot").getAsInt(),
            data.get("lastSlot").getAsInt(),data.get("initial").getAsInt(),data.get("yield").getAsInt());
    }

    static final class Belt {
        final Loadout spec;
        private final int[] slots=new int[8];
        private int revision,total;
        private long nextThrow;
        Belt(Loadout spec){
            this.spec=spec;
            add(spec.initial);
        }
        int revision(){return revision;}
        int total(){return total;}
        long cooldown(long now){return Math.max(0,nextThrow-now);}
        int count(int slot){return slot<0||slot>=slots.length?0:slots[slot];}
        private void add(int amount){
            for(int i=spec.firstSlot-1;i<spec.lastSlot&&amount>0;i++){
                int n=Math.min(amount,16-slots[i]);
                if(n==0)continue;
                slots[i]+=n;total+=n;amount-=n;revision++;
            }
        }
        void harvest(){add(spec.yieldPerLayer);}
        void clear(){
            java.util.Arrays.fill(slots,0);
            total=0;revision++;
        }
        boolean consume(int slot,long now){
            if(now<nextThrow||count(slot)==0)return false;
            slots[slot]--;total--;revision++;
            nextThrow=now+6;
            return true;
        }
    }
}

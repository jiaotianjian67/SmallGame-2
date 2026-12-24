package io.github.jiaotianjian67.smallgame;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;

final class HallDesign {
    private static final Block[] COLORS={CYAN_CONCRETE,ORANGE_CONCRETE,LIGHT_BLUE_CONCRETE,PURPLE_CONCRETE,
        RED_CONCRETE,YELLOW_CONCRETE,LIME_CONCRETE,PINK_CONCRETE};
    private static final Block[] GLASS_COLORS={CYAN_STAINED_GLASS,ORANGE_STAINED_GLASS,LIGHT_BLUE_STAINED_GLASS,
        PURPLE_STAINED_GLASS,RED_STAINED_GLASS,YELLOW_STAINED_GLASS,LIME_STAINED_GLASS,PINK_STAINED_GLASS};
    private static final String[] NUMBERS={"","010110010010111","111001111100111","111001111001111","101101111001001"};

    static Block deck(int x,int z,int h){
        int edge=Math.max(Math.abs(x),Math.abs(z));
        if(h>0)return edge==5&&h<=4?BARRIER:AIR;
        return edge==5?SEA_LANTERN:edge==4?LIGHT_BLUE_STAINED_GLASS:GLASS;
    }
    static Block sky(int dimension,int x,int z,int h){
        int edge=Math.max(Math.abs(x),Math.abs(z));
        Block glass=GLASS_COLORS[Math.floorMod(dimension,GLASS_COLORS.length)];
        if(h>0)return edge==7&&h<=4?(h==1||h==4?glass:GLASS):AIR;
        if(Math.abs(x)==7&&Math.abs(z)==7)return SEA_LANTERN;
        return edge==7?glass:GLASS;
    }
    static Block legacy(int slot,int x,int z,int h){
        boolean edge=Math.max(Math.abs(x),Math.abs(z))==5;
        if(h>0)return edge&&h<=2?GLASS:AIR;
        if(edge)return SEA_LANTERN;
        return x==0||z==0?(slot==0?BLUE_CONCRETE:CYAN_CONCRETE):QUARTZ_BLOCK;
    }

    static Block tile(int dimension,int slot,int x,int z,int h){
        int theme=(dimension-1)%8, accent=slot==0?theme:8-slot;
        int radius=Math.max(Math.abs(x),Math.abs(z)), distance=Math.abs(x)+Math.abs(z);
        if(h==2&&radius==5)return GLASS_COLORS[accent];
        if(h>0||radius==5)return legacy(slot,x,z,h);
        if(radius==4)return COLORS[theme];
        if(slot>0){
            if(radius==3)return COLORS[accent];
            boolean ink=Math.abs(x)<=1&&NUMBERS[slot].charAt((z+2)*3+x+1)=='1';
            return ink?BLACK_CONCRETE:QUARTZ_BLOCK;
        }
        // Eight secondary marks distinguish dimensions sharing a palette.
        if(z==-3&&Math.abs(x)<=1)return ((dimension-1)&(8<<(x+1)))!=0?GOLD_BLOCK:QUARTZ_BLOCK;
        boolean motif=switch(theme%4){
            case 0->distance==3;
            case 1->Math.abs(x)==Math.abs(z);
            case 2->x==0||z==0||distance==2;
            default->radius==2;
        };
        return radius==0?SEA_LANTERN:motif?COLORS[theme]:QUARTZ_BLOCK;
    }
}

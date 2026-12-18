package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import java.util.Arrays;

public final class DimensionCheck {
    static byte[] resource(String id)throws IOException{
        try(var in=DimensionCheck.class.getResourceAsStream("/data/smallgame/dimension/"+id+".json")){
            assert in!=null:id;
            return in.readAllBytes();
        }
    }
    public static void main(String[] args)throws IOException{
        assert Arenas.DEFAULT_CAPACITY==32;
        byte[] first=resource("arena_1");
        for(int n=2;n<=Arenas.DEFAULT_CAPACITY;n++)
            assert Arrays.equals(first,resource("arena_"+n)):n;
        assert !Arrays.equals(first,resource("winter_hub"));
    }
}

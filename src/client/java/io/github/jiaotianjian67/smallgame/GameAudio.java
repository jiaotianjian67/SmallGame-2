package io.github.jiaotianjian67.smallgame;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;

/** Only the current match may attenuate these categories. Never write vanilla sliders. */
public final class GameAudio {
    private static String game="";
    private static volatile boolean music,effects;
    public static boolean muted(SoundSource source){
        return switch(source){
            case MUSIC,RECORDS->music;
            case PLAYERS,BLOCKS,HOSTILE,NEUTRAL->effects;
            default->false;
        };
    }
    static void enter(String id){
        game=id;apply();
    }
    static void apply(){
        boolean m=!game.isEmpty()&&!PanelPrefs.enabled(PanelPrefs.Channel.MUSIC);
        boolean e=!game.isEmpty()&&!PanelPrefs.enabled(PanelPrefs.Channel.GAME,game);
        if(m==music&&e==effects)return;
        music=m;effects=e;
        var mgr=Minecraft.getInstance().getSoundManager();
        for(var source:SoundSource.values())switch(source){
            case MUSIC,RECORDS,PLAYERS,BLOCKS,HOSTILE,NEUTRAL->mgr.refreshCategoryVolume(source);
            default->{}
        }
    }
}

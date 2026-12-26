package io.github.jiaotianjian67.smallgame;

import java.time.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.sounds.*;

/** J. Pierpont, Jingle Bells. H. R. Waite, College Songs (Oliver Ditson, 1887), p. 70.
 * Refrain in C, one slot per sixteenth note at 120 bpm. */
final class Carol {
    private static final String MARK="smallgame.carol_20261225";
    static final Instant START=LocalDate.of(2026,12,25).atTime(20,0).toInstant(ZoneOffset.ofHours(8));
    static final Instant END=START.plusSeconds(4*3600);
    private static final String REFRAIN=
        "E-E-E---E-E-E---"+"E-G-C--DE-------"+"F-F-F-F-F-E-E-E-"+"E-D-D-E-D---G---"+
        "E-E-E---E-E-E---"+"E-G-C--DE-------"+"F-F-F-F-F-E-E-E-"+"G-G-F-D-C-------";
    private static final String CHORDS="CCCCFCGGCCCCFCGC";
    static final int DURATION=REFRAIN.length()*5/2;
    private boolean inside,pending;
    private int tick=-1,cursor;
    boolean step(boolean hub,boolean ready,Instant arrival,boolean played){
        if(!hub){inside=pending=false;tick=-1;return false;}
        if(!inside){
            inside=true;
            pending=!played&&!arrival.isBefore(START)&&arrival.isBefore(END);
        }
        if(pending&&ready){pending=false;tick=cursor=0;}
        if(tick<0)return false;
        if(tick>=DURATION){tick=-1;return false;}
        tick++;
        return true;
    }
    boolean play(ServerPlayer p,boolean hub,boolean ready){
        boolean entering=hub&&!inside;
        if(!step(hub,ready,entering?Instant.now():null,entering&&p.entityTags().contains(MARK)))return false;
        if(tick==1&&!p.addTag(MARK)){tick=-1;return false;}
        if(tick-1==cursor*5/2){
            int slot=cursor++;
            char note=REFRAIN.charAt(slot);
            if(note!='-')tone(p,note,false);
            if(slot%8==0)tone(p,CHORDS.charAt(slot/8),true);
        }
        return true;
    }
    private static void tone(ServerPlayer p,char note,boolean bass){
        int semitones=switch(note){case 'D'->2;case 'E'->4;case 'F'->5;case 'G'->7;default->0;};
        float pitch=(float)Math.pow(2,(semitones-2)/12.0);
        p.connection.send(new ClientboundSoundPacket(bass?SoundEvents.NOTE_BLOCK_HARP:SoundEvents.NOTE_BLOCK_CHIME,
            SoundSource.RECORDS,p.getX(),p.getY(),p.getZ(),bass?.22f:.38f,pitch,p.level().getGameTime()));
    }
}

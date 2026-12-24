package io.github.jiaotianjian67.smallgame;

import java.io.IOException;
import java.nio.file.*;

enum PanelSkin {
    CLASSIC("原版"), CHRISTMAS("圣诞限定"), NEW_YEAR("元旦限定"), AUTO("跟随节日");
    static PanelSkin season(java.time.LocalDate date){
        return switch(HubSeason.on(date)){case NEW_YEAR->NEW_YEAR;case CHRISTMAS->CHRISTMAS;default->CLASSIC;};
    }
    static PanelSkin current(){
        if(active!=AUTO)return active;
        long day=Math.floorDiv(System.currentTimeMillis()+28800000L,86400000L);
        if(day!=cachedDay){cachedDay=day;cached=season(java.time.LocalDate.ofEpochDay(day));}
        return cached;
    }
    private static long cachedDay=Long.MIN_VALUE;
    private static PanelSkin cached=CLASSIC;
    PanelSkin next(){return this==CLASSIC?CHRISTMAS:this==CHRISTMAS?NEW_YEAR:CLASSIC;}

    final String label;
    PanelSkin(String label){this.label=label;}
    private static Path file;
    static PanelSkin active=AUTO;
    static boolean temporary;
    static boolean winter(){return current()==CHRISTMAS;}
    static void load(Path config){
        file=config.resolve("smallgame-panel-skin.txt");
        active=AUTO;temporary=false;
        try{
            if(Files.isRegularFile(file)&&Files.size(file)<128)
                active=valueOf(Files.readString(file).strip());
        }catch(IOException|IllegalArgumentException|SecurityException ignored){
            // A stale or unreadable setting must never prevent the client from starting.
        }
    }
    static void select(PanelSkin skin){
        active=skin;
        temporary=true;
        try{
            Files.createDirectories(file.getParent());
            Path staged=Files.createTempFile(file.getParent(),"smallgame-skin-",".tmp");
            try{
                Files.writeString(staged,skin.name());
                Files.move(staged,file,StandardCopyOption.REPLACE_EXISTING);
                temporary=false;
            }finally{Files.deleteIfExists(staged);}
        }catch(IOException|SecurityException ignored){
            // Show the session-only state in settings.
        }
    }
}

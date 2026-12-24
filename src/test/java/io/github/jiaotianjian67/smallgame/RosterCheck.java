package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;

public final class RosterCheck {
    public static void main(String[] args)throws Exception{
        var world=Files.createTempDirectory("roster-test");
        var root=world.resolve("smallgame");var cache=world.resolve("usercache.json");
        var data=Files.createDirectories(world.resolve("players/data"));var id=UUID.randomUUID();
        Files.createFile(data.resolve(id+".dat"));
        Files.writeString(cache,"""
            [{"name":"OldPlayer","uuid":"%s"},{"name":"LookupOnly","uuid":"%s"}]
            """.formatted(id,UUID.randomUUID()));
        var roster=new PlayerRoster(root,cache,List.of("Former","oldplayer"));
        for(var name:List.of("SGEnhanced","SGVanilla","sgthird","SGFourth","SGView33A","SG37N11"))roster.join(name);
        assert !PlayerRoster.fixture("SG_Player")&&!PlayerRoster.fixture("SGVanilla2");
        assert roster.batch(0).equals(List.of("OldPlayer","Former"));
        for(int i=0;i<4100;i++)roster.join("New"+i);
        roster.join("NEW0");roster.join("bad name");
        var reload=new PlayerRoster(root,cache,List.of());
        assert reload.size()==4102;
        int sent=0;
        while(sent<reload.size()){
            var chunk=reload.batch(sent);
            assert !chunk.isEmpty()&&chunk.size()<=64;
            sent+=chunk.size();
        }
        reload.join("Live");
        assert reload.batch(sent).equals(List.of("Live"));
        System.out.println("RosterCheck PASS");
    }
}

package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;

final class PackCheck {
    public static void main(String[] args) throws Exception {
        if (!PackCheck.class.desiredAssertionStatus()) throw new AssertionError("use -ea");
        var packs=new Packs(Path.of("."));
        var path=Path.of("packs/doghunt.zip");
        String report=packs.reload();
        var original=Map.copyOf(packs.all());
        assert original.size()==5 && !original.containsKey("doghunt"):report;
        Files.copy(Path.of("town.zip"),path);
        report=packs.reload();
        if (!args[0].equals("new")) {
            assert report.contains(args[0].equals("old")?"arena:enclosure":"targets:wolf") && packs.all().equals(original):report;
            System.out.println("OFFLINE "+args[0]+" rejects missing capability, original five intact");
            return;
        }
        var pack=packs.all().get("doghunt");
        assert pack!=null && packs.all().size()==6:report;
        assert pack.min()==1 && pack.max()==16;
        var ids=new ArrayList<UUID>();
        var expected=new EnclosedLayout(11,3,TownCheck.HOUSES,List.of(TownCheck.point(10)));
        for(int n=1;n<=16;n++) {
            ids.add(new UUID(113,n));
            var board=new Game(pack,ids,0,17).board();
            ArenaGeometry.validate(board);
            assert board.cells().size()==1313 && board.cells().keySet().containsAll(expected.blocks);
            board.cells().forEach((pos,key)->{
                assert key.equals(pos.y()==0?"minecraft:smooth_stone":"minecraft:sandstone");
            });
            Set<Api.Pos> used=new HashSet<>();
            for(int i=0;i<n;i++) {
                var p=ArenaGeometry.spawn(board,i,n);
                assert expected.wide.contains(p) && used.add(p);
                assert p.equals(TownCheck.point((10+5*(16*i/n))%80));
            }
        }
        for(int i=0;i<6;i++) {
            Files.copy(Path.of("bad"+i+".zip"),path,StandardCopyOption.REPLACE_EXISTING);
            report=packs.reload();
            assert report.contains("失败 1") && packs.all().get("doghunt").hash().equals(pack.hash()):report;
        }
        Files.delete(path);
        packs.reload();
        assert packs.all().equals(original);
        System.out.println("OFFLINE 5+1, 16 boards, 136 starts, 6 rejections and rollback PASS");
    }
}

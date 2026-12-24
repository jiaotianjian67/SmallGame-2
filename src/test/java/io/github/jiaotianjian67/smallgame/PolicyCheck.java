package io.github.jiaotianjian67.smallgame;
import java.nio.file.*;
import java.util.*;
public final class PolicyCheck {
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("sg-policy-"),file=root.resolve("fair-play.txt");
        try{
            for(boolean strict:List.of(false,true)){
                var w=new IncidentWindow();
                for(int burst=0;burst<4;burst++){
                    for(int n=0;n<11;n++)assert w.sample(burst*100+n,true,strict).ordinal()<2;
                    assert w.sample(burst*100+11,true,strict)==switch(burst){
                        case 0->IncidentWindow.Decision.WARN;
                        case 1->IncidentWindow.Decision.ALERT;
                        case 2->IncidentWindow.Decision.IGNORE;
                        default->strict?IncidentWindow.Decision.DISCONNECT:IncidentWindow.Decision.ALERT;
                    };
                }
                assert w.sample(410,false,strict)==IncidentWindow.Decision.IGNORE;
                assert w.sample(411,true,strict)==IncidentWindow.Decision.RECORD;
                assert w.sample(2000,true,strict)==IncidentWindow.Decision.RECORD;
            }
            assert AssetIndex.scan(root).items().isEmpty();
            Path sample=root.resolve("base/sample.json");
            Files.writeString(sample,"{}");
            var first=AssetIndex.scan(root);
            assert first.bytes()==2&&first.equals(AssetIndex.scan(root));
            Files.writeString(sample,"[]");
            assert !first.equals(AssetIndex.scan(root));
            Files.writeString(root.resolve("music/no.json"),"{}");
            try{AssetIndex.scan(root);throw new AssertionError();}catch(java.io.IOException expected){}
            Files.delete(root.resolve("music/no.json"));
            Files.delete(sample);
            for(String module:AssetIndex.MODULES)Files.delete(root.resolve(module));
            var p=new PlayPolicy(root);
            p.reload();
            assert FairPlay.IDS.size()<64&&new HashSet<>(FairPlay.IDS).size()==FairPlay.IDS.size();
            for(String mod:FairPlay.IDS){
                long mask=FairPlay.mask(mod::equals);
                assert Long.bitCount(mask)==1;
                assert p.denied("arena",mask,false).isEmpty();
            }
            assert !p.denied("arena",0,true).isEmpty();
            UUID id=UUID.randomUUID();
            Files.writeString(file,"rule * freecam deny\nrule arena freecam allow\nrule arena minihud deny\ngrant "+id+" gate\n");
            p.reload();
            assert p.granted(id,"gate")&&!p.granted(id,"status")&&!p.granted(id,"fairreload");
            assert !p.granted(UUID.randomUUID(),"gate");
            long mask=FairPlay.mask("freecam"::equals);
            assert !p.denied("other",mask,false).isEmpty();
            assert p.denied("arena",mask,false).isEmpty();
            assert !p.denied("arena",mask|FairPlay.mask("minihud"::equals),false).isEmpty();
            for(String bad:List.of("rule * * kick","rule * * warn\nrule * * deny","grant "+id+" fairreload","rule * unknown deny","x".repeat(65537))){
                Files.writeString(file,bad);
                try{p.reload();throw new AssertionError();}catch(java.io.IOException expected){}
                assert p.revision==2&&p.granted(id,"gate")&&!p.denied("other",mask,false).isEmpty();
            }
            Files.writeString(file,"rule * * warn");
            p.reload();assert !p.granted(id,"gate")&&p.denied("other",mask,false).isEmpty();
            for(int i=0;i<200;i++)p.record(i,id,"test");
            assert p.recent().lines().count()==5&&p.recent().startsWith("199 ");
            System.out.println("PolicyCheck PASS "+FairPlay.IDS.size()+" IDs, default, precedence, grants, rollback, maintenance, audit");
        }finally{Files.deleteIfExists(file);Files.delete(root);}
    }
}

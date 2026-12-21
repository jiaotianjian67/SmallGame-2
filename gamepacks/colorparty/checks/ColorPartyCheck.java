package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import java.util.zip.ZipFile;
import static io.github.jiaotianjian67.smallgame.Api.*;

// Standalone offline test. Never packaged inside ColorParty.zip.
public final class ColorPartyCheck {
    static final UUID A=new UUID(0,1), B=new UUID(0,2);
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void reject(Runnable action){
        try{action.run();}catch(IllegalStateException expected){return;}
        throw new AssertionError("Unexpectedly allowed");
    }
    static final class Floor implements Effects {
        final Map<Pos,String> cells=new HashMap<>();
        public void block(Pos p,String name){
            if(name.equals("minecraft:air"))cells.remove(p);
            else cells.put(p,name);
        }
        public void particle(Pos p){}
    }
    static Room waiting(Pack p,int slot){
        Room r=new Room(p,slot);
        r.add(A,"A",p);r.add(B,"B",p);
        r.ready(A,true,1);r.ready(B,true,1);
        return r;
    }
    static void simulate(Pack p,boolean party) {
        Room r=waiting(p,party?2:1);
        check(r.selectedMode().id().equals("classic"),"default");
        reject(()->r.selectMode(B,"party"));
        if(party){
            r.selectMode(A,"party");
            check(r.ready.isEmpty()&&r.countdown==0,"ready reset");
            r.ready(A,true,1);r.ready(B,true,1);
        }
        r.begin(101);reject(()->r.selectMode(A,"classic"));
        Game g=r.game;
        Floor f=new Floor();
        f.replace(g.board().cells());
        String last="";
        long now=101;
        var received=new ArrayList<Integer>();
        for(int i=1;i<=32;i++){
            int duration=Math.max(40,120-(i-1)*10);
            check(g.round()==i && g.deadline()==now+duration,"round timing "+i);
            String target="minecraft:"+g.hotbarTarget();
            check(!target.equals(last)&&f.cells.size()==289&&f.cells.equals(g.board().cells()),"board "+i);
            check(new HashSet<>(f.cells.values()).size()==6,"palette");
            last=target;
            var safe=f.cells.entrySet().stream().filter(e->target.equals(e.getValue())).map(Map.Entry::getKey).toList();
            check(i<21?safe.size()>16:safe.size()==16,"density "+i);
            for(Pos cell:f.cells.keySet())check(safe.stream().anyMatch(q->{
                int x=cell.x()-q.x(),z=cell.z()-q.z();return x*x+z*z<=8;
            }),"safe distance");
            r.grantItems();
            boolean due=party&&i>=11&&(i-11)%3==0;
            check(r.hasItem(A)==due && r.hasItem(B)==(party&&i>=11),"grant "+i);
            if(due){
                received.add(i);
                check(r.consumeItem(A,now)&&!r.consumeItem(A,now),"duplicate use");
                r.grantItems();check(!r.hasItem(A),"duplicate grant");
            }
            now+=duration;
            g.tick(now,Map.of(),f);
            check(f.cells.keySet().equals(Set.copyOf(safe)),"expiry");
            now+=40;
            g.tick(now,Map.of(),f);
        }
        check(!party||r.consumeItem(B,now)&&!r.consumeItem(B,now+1),"no stacking");
        Foot fallen=new Foot(0,-3,0,false);
        g.tick(now+2,party?Map.of(A,fallen,B,fallen):Map.of(A,fallen),f);
        check(g.done()&&Objects.equals(g.winner(),party?null:B),"winner/tie");
        r.finish();check(!r.hasItem(A)&&!r.hasItem(B),"cleanup");
        System.out.println("PASS "+r.modeLabel()+" 32 rounds, grants "+received);
    }
    static void preview(Pack p) {
        Game game=new Game(p,List.of(A,B),1,20261215L);
        Floor floor=new Floor();
        floor.replace(game.board().cells());
        for(int round=1;round<=21;round++){
            StringBuilder row=new StringBuilder();
            for(int z=-8;z<=8;z++)for(int x=-8;x<=8;x++){
                String material=floor.cells.get(new Pos(x,0,z));
                row.append(material.substring(10,material.length()-5)).append(" ");
            }
            System.out.println("GRID "+round+" "+game.hotbarTarget().replace("_wool","")+" "+row.toString().strip());
            long end=game.deadline();
            game.tick(end,Map.of(),floor);
            game.tick(end+40,Map.of(),floor);
        }
    }
    public static void main(String[] args)throws Exception {
        Path root=Path.of(args[0]),work=Path.of(args[1]);
        Path latest=root.resolve("releases/1.0.2/candidate-01/ColorParty.zip");
        try(var zip=new ZipFile(latest.toFile())){
            check(zip.size()==4,"entry count");
            for(String name:List.of("arena.json","manifest.json","rules.json","views.json"))
                try(var in=zip.getInputStream(zip.getEntry(name))){
                    check(Arrays.equals(in.readAllBytes(),Files.readAllBytes(root.resolve("src").resolve(name))),name);
                }
        }
        Path path=Files.createDirectory(work.resolve("packs")).resolve("ColorParty.zip");
        Files.copy(root.resolve("releases/1.0.1/ColorParty.zip"),path);
        Packs loader=new Packs(work);loader.reload();
        Pack old=loader.all().get("colorparty");
        Room locked=waiting(old,1);
        Files.copy(latest,path,StandardCopyOption.REPLACE_EXISTING);loader.reload();
        Pack p=loader.all().get("colorparty");
        check(old.version().equals("1.0.1")&&p.version().equals("1.0.2")&&!p.hash().equals(old.hash()),"reload");
        check(p.id().equals(old.id())&&p.alias().equals(old.alias())&&p.min()==2&&p.max()==8&&p.countdown()==5,"identity");
        locked.begin(101);
        check(locked.pack==old&&locked.modes.isEmpty()&&!locked.unavailable(p).isEmpty(),"lock");
        Room fresh=waiting(p,2);
        check(fresh.modes.size()==2&&fresh.pack==p,"new revision");
        Files.writeString(path,"invalid");loader.reload();
        check(loader.all().get("colorparty").hash().equals(p.hash()),"bad update");
        Files.copy(root.resolve("releases/1.0.1/ColorParty.zip"),path,StandardCopyOption.REPLACE_EXISTING);
        loader.reload();
        check(loader.all().get("colorparty").hash().equals(old.hash())&&fresh.pack==p,"rollback");
        System.out.println("PASS ZIP equals src, revision pin, bad update and same-name rollback");
        simulate(p,false);simulate(p,true);
        if(args.length==3 && args[2].equals("--preview"))preview(p);
    }
}

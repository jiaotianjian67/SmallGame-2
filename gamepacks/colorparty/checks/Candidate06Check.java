package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import java.util.zip.ZipFile;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.ColorPartyCheck.*;
import static io.github.jiaotianjian67.smallgame.Candidate04Check.*;

public final class Candidate06Check {
    static int side(int n){return 19+2*Math.min(3,(n-1)/2);}

    static List<UUID> players(int count){
        var ids=new ArrayList<UUID>();
        for(int i=1;i<=count;i++)ids.add(new UUID(0,i));
        return ids;
    }

    enum Shape { SQUARE,CIRCLE,DIAMOND,OCTAGON }
    static Set<Pos> mask(Shape shape,int side){
        int r=side/2;
        var result=new HashSet<Pos>();
        for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++){
            int sum=Math.abs(x)+Math.abs(z);
            if(switch(shape){
                case SQUARE -> true;
                case CIRCLE -> x*x+z*z<=r*r;
                case DIAMOND -> sum<=r;
                case OCTAGON -> sum<=Math.round(Math.sqrt(2)*r);
            })result.add(new Pos(x,0,z));
        }
        return result;
    }

    static void frequency(Pack p,Room.Mode mode){
        var random=new Random(SEED);
        var histogram=new TreeMap<Integer,Integer>();
        var ids=players(4);
        var areas=new HashSet<Integer>();
        for(var shape:Shape.values())areas.add(mask(shape,21).size());
        for(int i=0;i<2048;i++){
            long seed=random.nextLong();
            var board=new Game(p,ids,101,seed,mode).board();
            histogram.merge(board.cells().size(),1,Integer::sum);
            if(i<16)check(board.cells().equals(new Game(p,ids,101,seed,mode).board().cells()),"seed replay");
        }
        System.out.println(mode.id()+" 4 players area -> draws "+histogram);
        check(histogram.keySet().equals(areas),"expected four shapes");
        for(int hits:histogram.values())check(hits>=410&&hits<=614,"uneven distribution");
    }

    static void rounds(Pack p,Room.Mode mode,int count,boolean eliminate){
        var ids=players(count);
        var masks=new EnumMap<Shape,Set<Pos>>(Shape.class);
        for(var shape:Shape.values())masks.put(shape,mask(shape,side(count)));
        var random=new Random(SEED+count);
        for(int i=0;i<256&&!masks.isEmpty();i++){
            long gSeed=random.nextLong();
            var g=new Game(p,ids,101,gSeed,mode);
            var shape=masks.entrySet().stream().filter(e->e.getValue().equals(g.board().cells().keySet()))
                .map(Map.Entry::getKey).findFirst();
            if(shape.isPresent())play(p,mode,g,ids,masks.remove(shape.get()),eliminate,gSeed);
        }
        check(masks.isEmpty(),"unseen shapes "+masks.keySet()+" players="+count);
    }

    static Map<Integer,List<Pos>> partition(int side,Set<Pos> valid){
        int n=(side+4)/5;
        var partitions=new HashMap<Integer,List<Pos>>();
        for(Pos p:valid){
            int key=(p.x()+side/2)*n/side+n*((p.z()+side/2)*n/side);
            partitions.computeIfAbsent(key,k->new ArrayList<>()).add(p);
        }
        return partitions;
    }

    static int expected(int minimum,Set<Pos> valid,int round){
        int count=(int)Math.round(expectedCount(round)*valid.size()/289.0);
        return Math.clamp(count,minimum,valid.size()/6);
    }

    static void play(Pack pack,Room.Mode mode,Game g,List<UUID> ids,Set<Pos> valid,boolean eliminate,long gSeed){
        int count=ids.size(),side=side(count);
        var feet=new LinkedHashMap<UUID,Foot>();
        var starts=valid.stream().sorted(Comparator.comparingInt(Pos::x).thenComparingInt(Pos::z)).toList();
        for(int i=0;i<count;i++)feet.put(ids.get(i),center(starts.get(i*starts.size()/count)));
        var f=new Floor();
        f.replace(g.board().cells());
        check(g.board().size()==side,"players="+count+" size="+g.board().size()+" expected="+side);
        if(eliminate){
            var fall=new HashMap<UUID,Foot>();
            for(var id:ids.subList(2,count)){
                fall.put(id,new Foot(0,-3,0,false));
                feet.remove(id);
            }
            g.tick(102,fall,f);
            check(!g.alive(ids.getLast())&&!g.done(),"elimination");
        }
        var common=new HashSet<>(f.cells.keySet());
        Set<Pos> support=new HashSet<>();
        for(int z=-side/2-1;z<=side/2;z++)
            for(int x=-side/2-1;x<=side/2;x++)support.add(new Pos(x,0,z));
        var groups=partition(side,valid);
        long start=101;
        for(int r=1;r<=48;r++){
            pattern(g,r);
            check(g.board().size()==side&&f.cells.keySet().equals(valid),"size changed");
            checkMaterials(g,f,r);
            var target="minecraft:"+g.hotbarTarget();
            var safe=new HashSet<Pos>();
            for(var entry:f.cells.entrySet()){
                var pos=entry.getKey();
                check(Math.abs(pos.x())<=side/2&&Math.abs(pos.z())<=side/2&&pos.y()==0,"outside");
                if(target.equals(entry.getValue()))safe.add(pos);
            }
            check(safe.size()==expected(groups.size(),valid,r),"safe "+count+" r"+r+" got "+safe.size());
            common.retainAll(safe);
            support.removeIf(pos->!safe.contains(pos)&&!safe.contains(new Pos(pos.x()+1,0,pos.z()))
                &&!safe.contains(new Pos(pos.x(),0,pos.z()+1))&&!safe.contains(new Pos(pos.x()+1,0,pos.z()+1)));
            int bound=13;
            for(var pos:f.cells.keySet())check(safe.stream().anyMatch(q->dist2(pos,q)<=bound),"unreachable");
            for(var group:groups.values()){
                group.replaceAll(pt->new Pos(-pt.z(),0,pt.x()));
                check(safe.stream().anyMatch(q->group.stream().allMatch(pt->dist2(pt,q)<=13)),
                        "group without reachable anchor");
            }
            long end=g.deadline();
            check(end-start==Math.max(40,120-10*(r-1)),"timer");
            g.tick(end,feet,f);
            check(f.cells.keySet().equals(safe),"wrong survivors");
            start=end+40;
            g.tick(start,feet,f);
        }
        check(common.isEmpty(),"permanent safe cell "+common);
        if(!eliminate&&!support.isEmpty()){
            var points=support.stream().sorted(Comparator.comparingInt(Pos::x).thenComparingInt(Pos::z)).toList();
            for(Pos point:points){
                var replay=new Game(pack,ids,101,gSeed,mode);
                var floor=new Floor();
                floor.replace(replay.board().cells());
                feet.put(A,new Foot(point.x()+1,1,point.z()+1,true));
                for(int round=1;round<=64;round++){
                    long end=replay.deadline();
                    replay.tick(end,feet,floor);
                    if(floor.cells.keySet().stream().noneMatch(q->q.x()>=point.x()&&q.x()<=point.x()+1&&
                        q.z()>=point.z()&&q.z()<=point.z()+1))break;
                    if(round==64){
                        throw new AssertionError("fixed support "+side+" players="+count+" seed="+gSeed+" "+point);
                    }
                    replay.tick(end+40,feet,floor);
                }
            }
        }
    }

    static void oldCorner(Pack pack,Room.Mode mode){
        for(int count:List.of(1,2)){
            long seed=count==1?569742880813377713L:-1749328070051379197L;
            Game g=new Game(pack,players(count),101,seed,mode);
            check(g.board().cells().size()==361,"regression seed no longer square");
            var floor=new Floor();
            floor.replace(g.board().cells());
            var feet=new HashMap<UUID,Foot>();
            feet.put(A,new Foot(-7,1,-7,true));
            if(count==2)feet.put(B,new Foot(.5,1,.5,true));
            int firstDrop=0;
            for(int r=1;r<=64;r++){
                long end=g.deadline();
                g.tick(end,feet,floor);
                if(floor.cells.keySet().stream().noneMatch(p->p.x()>=-8&&p.x()<=-7&&p.z()>=-8&&p.z()<=-7)){
                    firstDrop=r;break;
                }
                g.tick(end+40,feet,floor);
            }
            check(firstDrop>0,"permanent support at (-7,-7)");
            System.out.println("PASS "+mode.id()+" players="+count+" corner unsupported round "+firstDrop);
        }
    }

    static void limits(Pack pack,Room.Mode mode,int n){
        Room room=new Room(pack,1);
        room.add(A,"A",pack);
        room.limits(A,1,128,1);
        room.selectMode(A,mode.id());
        for(int i=2;i<=n;i++)room.add(new UUID(0,i),"P"+i,pack);
        for(int i=1;i<=n;i++)room.ready(new UUID(0,i),true,1);
        room.begin(101);
        check(room.game.board().size()==(n<=2?19:n<=4?21:n<=6?23:25),"capacity vs roster");
    }

    static void invalid(Pack p){
        for(String key:List.of("missing","duplicate","unknown","empty")){
            var data=p.data();
            var pool=data.getAsJsonObject("arena").getAsJsonArray("shapePool");
            switch(key){
                case "missing" -> check(data.getAsJsonObject("manifest").getAsJsonArray("requires")
                    .remove(new com.google.gson.JsonPrimitive("arena:shape_pool")),"capability");
                case "duplicate" -> pool.add("square");
                case "unknown" -> pool.add("triangle");
                case "empty" -> pool.asList().clear();
            }
            try{Schema.validate(data,"invalid");}catch(IllegalArgumentException expected){continue;}
            throw new AssertionError("accepted "+key);
        }
        System.out.println("PASS rejected four invalid configs");
    }

    public static void main(String[] args)throws Exception{
        Path root=Path.of(args[0]),work=Path.of(args[1]);
        Path releases=root.resolve("releases/1.0.2");
        Path old=releases.resolve("candidate-05/ColorParty.zip");
        Path zip=releases.resolve("candidate-06/ColorParty.zip");
        Path live=Files.createDirectory(work.resolve("packs")).resolve("ColorParty.zip");
        Packs loader=new Packs(work);
        Pack original=load(loader,live,old);
        Room pinned=waiting(original,1);
        if(args.length>2&&args[2].equals("old")){frequency(original,Room.modes(original).getFirst());return;}
        try(var archive=new ZipFile(zip.toFile())){
            check(archive.size()==4,"entry count");
            for(var name:List.of("arena.json","rules.json","manifest.json","views.json"))
                try(var stream=archive.getInputStream(archive.getEntry(name))){
                    check(Arrays.equals(stream.readAllBytes(),Files.readAllBytes(root.resolve("src").resolve(name))),name);
                }
        }
        Pack p=load(loader,live,zip);
        check(!pinned.unavailable(p).isEmpty(),"not pinned");
        pinned.begin(101);
        Room fresh=waiting(p,2);
        fresh.begin(101);
        check(pinned.game.board().cells().size()==361&&fresh.game.board().size()==19,"room sizes");
        Files.writeString(live,"bad");loader.reload();
        check(loader.all().get("colorparty").hash().equals(p.hash()),"invalid reload");
        load(loader,live,old);
        check(fresh.pack==p&&pinned.pack==original,"rollback");
        System.out.println("PASS files, revision pin, invalid reload, rollback");
        invalid(p);
        check(Room.modes(p).size()==2,"mode count");
        for(var mode:Room.modes(p)){
            frequency(p,mode);
            oldCorner(p,mode);
            for(int n:List.of(1,2,3,4,5,6,7,8,16,128)){
                limits(p,mode,n);
                rounds(p,mode,n,false);
            }
            for(int n:List.of(3,5,7,8))rounds(p,mode,n,true);
            System.out.println("PASS "+mode.id()+" 56 games x 48 rounds");
        }
    }
}

package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import io.github.jiaotianjian67.smallgame.CaptureRound.*;
import io.github.jiaotianjian67.smallgame.CaptureTools.Item;

final class EffectsCheck {
    static final List<String> labels=List.of("NChacker","幼年 NChacker","极速 NChacker","黄金 NChacker",
            "彩虹 NChacker","幸运 NChacker","冰冻 NChacker","炸弹 NChacker","巨型 NChacker");
    static final List<UUID> ids=List.of(new UUID(1,1),new UUID(1,2),new UUID(1,3),new UUID(1,4));
    static final Set<Integer> online=Set.of(0,1,2,3);
    static final Set<String> events=new HashSet<>();
    static final Set<Item> items=EnumSet.noneOf(Item.class);
    static final int[] spawned=new int[9];
    static int captures, pushes, freezes;

    static class Field implements World,CaptureTools.Area {
        final Map<UUID,Spawn> live=new LinkedHashMap<>();
        final Map<UUID,Integer> ends=new HashMap<>();
        int serial,now;
        public void begin(int t){
            now=t;
            live.keySet().removeIf(k->ends.get(k)<=now);
        }
        public boolean present(UUID id){return live.containsKey(id);}
        public boolean remove(UUID id){return live.remove(id)!=null;}
        public UUID spawn(Spawn s,int expiry){
            DogModesCheck.inspect.accept(s);
            int k=labels.indexOf(s.name());
            assert k>=0 && s.baby()==(k==1) && s.required()==(k==8?5:1);
            assert s.scalePercent()==(k==8?175:100) && s.speedPercent()==DogModesCheck.speed(k);
            assert expiry==Math.min(now+(k==3?200:1800),1800);
            if(k==8)assert now>=400 && now<1500 && now%400<120;
            spawned[k]++;
            var id=new UUID(113,++serial);
            live.put(id,s);
            ends.put(id,expiry);
            return id;
        }
        public List<Request> near(int seat){
            return live.keySet().stream().map(id->new Request(seat,id,Button.NET,true,true,2.5)).toList();
        }
        public Set<Integer> victims(UUID id){return online;}
        public void push(UUID target,int seat){pushes++;}
        public void freeze(UUID target,int until){freezes++;}
    }

    static TargetMatch start(Api.Pack pack,Room.Mode mode,int seed,Field world){
        var m=new Game(pack,ids,0,seed,mode).targets;
        m.tools.area=world;
        m.tick(0,online,world);
        return m;
    }

    static void party(Api.Pack pack,Room.Mode mode,int seed){
        var w=new Field();
        var m=start(pack,mode,seed,w);
        for(int t=1;t<=1800;t++){
            if(t%6==1 && !w.live.isEmpty()){
                int p=t/6%4;
                var target=w.live.keySet().iterator().next();
                for(var b:List.of(Button.ATTACK,Button.INTERACT,Button.INTERACT_AT))
                    m.offer(new Request(p,target,b,true,true,2));
            }
            for(int i:online)if(m.tools.held[i]!=null){
                items.add(m.tools.held[i]);
                m.tools.use(i);
            }
            m.tick(t,online,w);
            if(t==400 || t==800 || t==1200){
                assert !m.tools.event.isEmpty();
                events.add(m.tools.event);
            }
            if(t>=1500 || t%400>=120)assert m.tools.event.isEmpty();
            assert w.live.size()<=16;
            for(int i:online)assert m.points(ids.get(i))==m.personal[i];
        }
        assert w.live.isEmpty();
        for(int i:online){
            int sum=m.breakdown(i).stream().skip(1).mapToInt(s->Integer.parseInt(s.split(" × ")[1])).sum();
            assert sum==m.captures[i];
            captures+=sum;
        }
    }

    static void inventory(Api.Pack pack, Room.Mode classic){
        for(Item item:Item.values()){
            var w=new Field();
            var m=start(pack,classic,1,w);
            m.tools.held[0]=item;
            m.tools.use(0);
            m.tick(1,Set.of(1,2,3),w);
            assert m.tools.held[0]==item;
            m.tools.use(0);
            m.tools.use(0);
            int before=freezes;
            m.tick(2,online,w);
            assert m.tools.held[0]==null;
            if(item==Item.NET)assert m.captures[0]==5;
            else if(item==Item.FREEZE)assert freezes-before==8;
            else {
                int end=item==Item.DOUBLE?122:102;
                assert m.tools.active(0,item,end-1) && !m.tools.active(0,item,end);
                if(item==Item.REACH){
                    UUID key=w.live.keySet().iterator().next();
                    m.offer(new Request(0,key,Button.INTERACT,true,true,3));
                    m.tick(3,online,w);
                    assert !w.present(key);
                }
            }
        }
    }

    static void net(Api.Pack pack,Room.Mode classic){
        var w=new Field();
        var m=start(pack,classic,111,w);
        for(int t=1;t<4;t++)m.tick(t,online,w);
        UUID first=w.live.keySet().iterator().next();
        m.tools.held[0]=Item.NET;
        m.tools.use(0);
        m.offer(new Request(1,first,Button.ATTACK,true,true,1));
        m.tick(4,online,w);
        assert m.captures[0]==4 && m.captures[1]==1 && w.live.size()==11;
        assert m.tools.held[0]==null;
        assert m.breakdown(0).getFirst().contains("最高连击 4 ");
        for(int t:List.of(44,85)){
            m.offer(new Request(0,w.live.keySet().iterator().next(),Button.INTERACT,true,true,2));
            m.tick(t,online,w);
        }
        assert m.breakdown(0).getFirst().contains("最高连击 5 ");
    }

    static void protection(Api.Pack pack,List<Room.Mode> modes){
        var m=start(pack,modes.get(2),1,new Field());
        var templates=start(pack,modes.get(1),1,new Field()).settings.templates();
        var e=new Contribution(0,new UUID(1,1),1,true);
        int[] penalties=new int[4];
        var rng=new Random(113);
        boolean updated=templates.get(6).points()<0;
        int ice=m.tools.reward(m,1,e,templates.get(6),online,penalties,rng);
        assert Arrays.equals(Arrays.copyOf(m.tools.slow,4),updated?new int[4]:new int[]{0,21,0,21});
        int bomb=m.tools.reward(m,2,e,templates.get(7),Set.of(0,1,2),penalties,rng);
        assert !updated || (ice==-2 && bomb==-3);
        assert Arrays.equals(penalties,updated?new int[4]:new int[]{0,1,0,0});
        assert m.tools.reward(m,3,e,templates.get(4),online,penalties,rng)==(updated?5:2);
        m.tools.event="double";
        assert m.tools.reward(m,4,e,templates.get(3),online,penalties,rng)==20;
        m.tools.event="";
        assert m.tools.reward(m,122,e,templates.get(3),online,penalties,rng)==20;
        assert m.tools.reward(m,123,e,templates.get(3),online,penalties,rng)==10;
    }

    public static void main(String[] args)throws Exception{
        if(!EffectsCheck.class.desiredAssertionStatus())throw new AssertionError();
        var loader=new Packs(Path.of("."));
        loader.reload();
        var path=Path.of("packs/doghunt.zip");
        Files.copy(Path.of("legacy.zip"),path);
        String status=loader.reload();
        var old=loader.all().get("doghunt");
        assert old!=null:status;
        Files.copy(Path.of("town.zip"),path,StandardCopyOption.REPLACE_EXISTING);
        status=loader.reload();
        var pack=loader.all().get("doghunt");
        assert !old.hash().equals(pack.hash()) && loader.all().size()==6:status;
        var modes=Room.modes(pack);
        assert modes.size()==5;
        for(var mode:modes)if(!mode.id().equals("party"))
            for(int n=1;n<=16;n++)DogModesCheck.play(pack,mode,n);
        assert DogModesCheck.rounds==48;
        for(int seed=0;seed<64;seed++)party(pack,modes.get(1),seed);
        assert events.size()==7 && items.size()==7 && pushes>0 && freezes>0;
        assert Arrays.stream(spawned).allMatch(n->n>0);
        System.out.printf("OFFLINE party=64 other=48 events=%d tools=%d catches=%d spawns=%s%n",
                events.size(),items.size(),captures,Arrays.toString(spawned));
        inventory(pack,modes.getFirst());
        net(pack,modes.getFirst());
        protection(pack,modes);
        for(int i=0;i<(args[0].equals("EffectsCheck")?25:6);i++){
            Files.copy(Path.of("bad"+i+".zip"),path,StandardCopyOption.REPLACE_EXISTING);
            status=loader.reload();
            assert status.contains("失败 1") && loader.all().get("doghunt").hash().equals(pack.hash()):i+" "+status;
        }
        Files.copy(Path.of("legacy.zip"),path,StandardCopyOption.REPLACE_EXISTING);
        loader.reload();
        assert loader.all().get("doghunt").hash().equals(old.hash());
    }
}

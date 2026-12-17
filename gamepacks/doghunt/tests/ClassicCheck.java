package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import io.github.jiaotianjian67.smallgame.CaptureRound.*;

final class ClassicCheck {
    static final List<String> NAMES=List.of("NChacker","幼年 NChacker","极速 NChacker","黄金 NChacker");
    static final int[] POINTS={1,2,3,10}, WEIGHTS={70,18,10,2}, seen=new int[4];
    static int total;
    record Dog(int kind,int expiry) {}
    static final class Field implements CaptureRound.World {
        final Map<UUID,Dog> live=new LinkedHashMap<>();
        int now,serial;
        public void begin(int t) {
            now=t;
            live.values().removeIf(d->d.expiry<=t);
        }
        public boolean remove(UUID id) { return live.remove(id)!=null; }
        public boolean present(UUID id) { return live.containsKey(id); }
        public UUID spawn(Spawn s,int expiry) {
            int k=NAMES.indexOf(s.name());
            assert k>=0 && (k==1)==s.baby() && s.required()==1;
            assert expiry==Math.min(now+(k==3?200:1800),1800);
            UUID id=new UUID(113,++serial);
            live.put(id,new Dog(k,expiry));
            seen[k]++;
            return id;
        }
    }

    static void play(Api.Pack pack,int n,int seed) {
        var ids=new ArrayList<UUID>();
        var online=new HashSet<Integer>();
        for(int i=0;i<n;i++) { ids.add(new UUID(0,i+1)); online.add(i); }
        var game=new Game(pack,ids,0,seed);
        var match=game.targets;
        var world=new Field();
        int[] score=new int[n], count=new int[n], first=new int[n];
        for(int tick=0;tick<=1800;tick++) {
            if(tick>0 && tick%6==1 && !world.live.isEmpty()) {
                int p=(tick/6)%n;
                var id=world.live.keySet().iterator().next();
                var dog=world.live.get(id);
                if(dog.expiry>tick) {
                    for(var b:Button.values()) match.offer(new Request(p,id,b,true,true,2));
                    score[p]+=POINTS[dog.kind];
                    count[p]++;
                    first[p]=tick;
                    total++;
                }
            }
            match.tick(tick,online,world);
            assert world.live.size()<=4*n;
            for(int p=0;p<n;p++) {
                assert match.points(ids.get(p))==score[p] : tick;
                assert match.captures[p]==count[p];
            }
        }
        assert world.live.isEmpty();
        game.tick(1800,Map.of(),new PacksCheck.Stub());
        assert game.done();
        int best=0;
        for(int i=0;i<n;i++) {
            if(score[i]>score[best] || score[i]==score[best] && first[i]<first[best]) best=i;
            String value=String.valueOf(score[i]);
            assert game.fields(ids.get(i)).stream().anyMatch(f->f.id().equals("points") && f.value().equals(value));
        }
        assert game.champions.equals(n==1?List.of():List.of(ids.get(best))) : game.champions;
    }

    public static void main(String[] args) throws Exception {
        if(!ClassicCheck.class.desiredAssertionStatus()) throw new AssertionError();
        var loader=new Packs(Path.of("."));
        loader.reload();
        var previous=Map.copyOf(loader.all());
        assert previous.size()==5;
        var path=Path.of("packs/doghunt.zip");
        Files.copy(Path.of("town.zip"),path);
        String status=loader.reload();
        var pack=loader.all().get("doghunt");
        assert pack!=null && loader.all().size()==6:status;
        for(int n=1;n<=16;n++) for(int seed=1;seed<=4;seed++) play(pack,n,seed*100+n);
        int sum=Arrays.stream(seen).sum();
        for(int k=0;k<4;k++) assert Math.abs(seen[k]/(double)sum-WEIGHTS[k]/100.0)<.015;
        for(int i=0;i<6;i++) {
            Files.copy(Path.of("bad"+i+".zip"),path,StandardCopyOption.REPLACE_EXISTING);
            status=loader.reload();
            assert status.contains("失败 1") && loader.all().get("doghunt").hash().equals(pack.hash()):status;
        }
        Files.delete(path);
        loader.reload();
        assert previous.equals(loader.all());
        System.out.println("OFFLINE classic games=64 catches="+total+" spawns="+Arrays.toString(seen));
    }
}

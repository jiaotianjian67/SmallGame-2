package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import io.github.jiaotianjian67.smallgame.CaptureRound.*;

final class DogModesCheck {
    static final List<String> NAMES=List.of("NChacker","幼年 NChacker","极速 NChacker","黄金 NChacker","巨型 NChacker");
    static final int[] VALUES={1,2,3,10,2};
    static int speed(int k){
        if(!Boolean.getBoolean("doghunt.faster"))return k==2?150:100;
        return switch(k){
            case 0,7 -> 125;
            case 1 -> 135;
            case 2 -> 180;
            case 3 -> 140;
            case 4,5 -> 130;
            case 6 -> 115;
            case 8 -> 110;
            default -> throw new AssertionError();
        };
    }
    static java.util.function.Consumer<Spawn> inspect=s->{};
    static int rounds,hits,giants;
    static class Field implements World {
        final Map<UUID,Spawn> live=new LinkedHashMap<>();
        final Map<UUID,Integer> ends=new HashMap<>();
        int serial,now;
        public void begin(int tick) {
            now=tick;
            live.keySet().removeIf(id->ends.get(id)<=tick);
        }
        public boolean present(UUID id){return live.containsKey(id);}
        public boolean remove(UUID id){return live.remove(id)!=null;}
        public UUID spawn(Spawn s,int expiry){
            inspect.accept(s);
            int k=NAMES.indexOf(s.name());
            assert k>=0 && s.speedPercent()==speed(k==4?8:k);
            assert s.baby()==(k==1) && s.required()==(k==4?5:1);
            assert expiry==Math.min(now+(k==3?200:1800),1800);
            UUID id=new UUID(113,++serial);
            live.put(id,s);
            ends.put(id,expiry);
            return id;
        }
    }
    static void play(Api.Pack pack,Room.Mode mode,int n) {
        boolean team=mode.id().equals("team"), gold=mode.id().equals("gold");
        var ids=new ArrayList<UUID>();
        var online=new HashSet<Integer>();
        for(int i=0;i<n;i++){ids.add(new UUID(0,i+1));online.add(i);}
        boolean invalid=(team && n<2)||(mode.id().equals("solo") && n!=1);
        Game game;
        try {game=new Game(pack,ids,0,n*113,mode);}
        catch(IllegalArgumentException ex){if(invalid)return;throw ex;}
        assert !invalid;
        var world=new Field();
        var match=game.targets;
        var progress=new HashMap<UUID,Integer>();
        int[] personal=new int[n], points=new int[team?2:n], first=new int[points.length];
        boolean rare=false;
        for(int t=0;t<=1800;t++){
            if(t%6==1 && !world.live.isEmpty()){
                var target=world.live.keySet().iterator().next();
                var s=world.live.get(target);
                int k=NAMES.indexOf(s.name());
                assert gold ? k==3 : k<4 || mode.id().equals("party");
                int seat=(t/6)%n;
                int side=team?seat%2:seat;
                for(Button b:Button.values())match.offer(new Request(seat,target,b,true,true,2));
                if(world.ends.get(target)>t){
                    personal[seat]+=VALUES[k];
                    points[side]+=VALUES[k];
                    first[side]=t;
                    hits++;
                    if(k==4 && progress.merge(target,1,Integer::sum)==5)giants++;
                }
            }
            match.tick(t,online,world);
            String message=match.notice(t);
            if(t==1500)assert message.contains("末段狂欢"):message;
            rare|=message.contains("稀有");
            assert world.live.size()<=n*4;
            assert Arrays.equals(match.personal,personal):mode.id()+" "+t;
            for(int i=0;i<n;i++)assert match.points(ids.get(i))==points[team?i%2:i];
        }
        assert world.live.isEmpty();
        if(gold)assert !rare;
        if(rare)notices++;
        game.tick(1800,Map.of(),new PacksCheck.Stub());
        int best=0;
        for(int i=1;i<points.length;i++)
            if(points[i]>points[best] || points[i]==points[best] && first[i]<first[best])best=i;
        var winners=new ArrayList<UUID>();
        for(int i=0;i<n;i++)if(n>1 && (team?i%2:i)==best)winners.add(ids.get(i));
        assert game.done() && game.champions.equals(winners):mode.id()+" "+n;
        rounds++;
    }
    static int notices;
    static void cadence(Api.Pack pack,Room.Mode mode){
        var player=new UUID(1,1);
        var online=Set.of(0);
        var world=new Field();
        var m=new Game(pack,List.of(player),0,42,mode).targets;
        for(int t=0;t<=1510;t++){
            if(t==1 || t==1501){
                var id=world.live.keySet().iterator().next();
                m.offer(new Request(0,id,Button.INTERACT,true,true,1));
            }
            m.tick(t,online,world);
            if(t<20 || t>=1500){
                boolean gap=(t>=1 && t<20)||(t>=1501 && t<1510);
                assert world.live.size()==(gap?3:4):t;
            }
            if(t==20)assert world.live.size()==4;
        }
    }
    static void giant(Api.Pack pack, Room.Mode mode){
        var players=List.of(new UUID(0,1),new UUID(0,2));
        for(int seed=0;seed<256;seed++){
            var m=new Game(pack,players,0,seed,mode).targets;
            var w=new Field();
            var online=Set.of(0,1);
            m.tick(0,online,w);
            for(var entry:List.copyOf(w.live.entrySet())){
                if(entry.getValue().required()!=5)continue;
                var target=entry.getKey();
                for(int t=1;t<=25;t++){
                    if(t%6==1)m.offer(new Request(t/6%2,target,Button.ATTACK,true,true,1));
                    m.tick(t,online,w);
                    assert w.present(target)==(t<25);
                }
                assert Arrays.equals(m.personal,new int[]{6,4});
                assert Arrays.equals(m.captures,new int[]{1,0});
                return;
            }
        }
        throw new AssertionError("giant missing");
    }
    public static void main(String[] args)throws Exception{
        if(!DogModesCheck.class.desiredAssertionStatus())throw new AssertionError();
        var loader=new Packs(Path.of("."));
        loader.reload();
        var original=Map.copyOf(loader.all());
        assert original.size()==5;
        var path=Path.of("packs/doghunt.zip");
        Files.copy(Path.of("legacy.zip"),path);
        String status=loader.reload();
        var old=loader.all().get("doghunt");
        assert old!=null:status;
        Files.copy(Path.of("town.zip"),path,StandardCopyOption.REPLACE_EXISTING);
        status=loader.reload();
        var pack=loader.all().get("doghunt");
        if(args[0].equals("single") || args[0].equals("previous")){
            assert status.contains("失败 1") && pack.hash().equals(old.hash()):status;
            System.out.println("OFFLINE "+args[0]+" retained previous revision");
            return;
        }
        assert !pack.hash().equals(old.hash()) && loader.all().size()==6:status;
        var modes=Room.modes(pack);
        assert modes.stream().map(Room.Mode::id).toList().equals(List.of("classic","party","team","gold","solo"));
        cadence(pack,modes.getFirst());
        giant(pack,modes.get(1));
        for(var mode:modes)for(int n=1;n<=16;n++)play(pack,mode,n);
        assert rounds==64 && giants>0 && notices>0;
        for(int i=0;i<6;i++){
            Files.copy(Path.of("bad"+i+".zip"),path,StandardCopyOption.REPLACE_EXISTING);
            status=loader.reload();
            assert status.contains("失败 1") && loader.all().get("doghunt").hash().equals(pack.hash()):i+" "+status;
        }
        Files.copy(Path.of("legacy.zip"),path,StandardCopyOption.REPLACE_EXISTING);
        loader.reload();
        assert loader.all().get("doghunt").hash().equals(old.hash());
        Files.delete(path);
        loader.reload();
        assert loader.all().equals(original);
        System.out.printf("OFFLINE rounds=%d hits=%d giants=%d rare rounds=%d%n",rounds,hits,giants,notices);
    }
}

package io.github.jiaotianjian67.smallgame;

import java.util.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class RoundLayoutsCheck {
    private static void require(boolean ok,String label) {
        if(!ok) throw new AssertionError(label);
    }
    private static void checkLayout(int size,List<String> colors,String pattern,String target,long seed) {
        var normal=RoundLayouts.build(size,colors,pattern,target,false,new Random(seed));
        var sparse=RoundLayouts.build(size,colors,pattern,target,true,new Random(seed));
        int tiles=(size+4)/5;
        if(colors.size()>1) {
            require(Collections.frequency(normal.values(),target)>tiles*tiles,"normal density");
            require(Collections.frequency(sparse.values(),target)==tiles*tiles,"sparse density");
            int low=tiles*tiles,high=size*size/colors.size();
            for(int amount:new int[]{-1,low,(low+high)/2,high}) {
                var cells=RoundLayouts.build(size,colors,pattern,target,amount,new Random(seed));
                int actual=Collections.frequency(cells.values(),target);
                require(amount==-1?actual>high:actual==amount,"exact target density");
                require(cells.size()==size*size && Set.copyOf(cells.values()).equals(Set.copyOf(colors)),"exact palette");
                for(var e:cells.entrySet())
                    require(reachable(cells,e.getKey(),target,size%5==0 && amount==low),"unreachable exact layout");
                if(pattern.equals("scatter"))checkBalance(cells,colors,target);
            }
        }
        if(pattern.equals("scatter"))checkBalance(normal,colors,null);
        for(var cells:List.of(normal,sparse)) {
            require(cells.size()==size*size && Set.copyOf(cells.values()).equals(Set.copyOf(colors)),"palette");
            int radius=size/2;
            for(var p:cells.keySet()) {
                require(p.y()==0 && Math.abs(p.x())<=radius && Math.abs(p.z())<=radius,"bounds");
                require(reachable(cells,p,target,size%5==0 && cells==sparse),"unsafe corner");
            }
        }
    }
    private static void checkBalance(Map<Pos,String> cells,List<String> colors,String skip) {
        var counts=colors.stream().filter(c->!c.equals(skip))
            .mapToInt(c->Collections.frequency(cells.values(),c)).summaryStatistics();
        require(counts.getMax()-counts.getMin()<=1,"scatter imbalance");
    }
    private static void noPermanentCell() {
        var colors=List.of("a","b","c","d","e");
        for(int size:new int[]{17,9,11,13,15,19,21,23,25}) {
            int low=((size+4)/5)*((size+4)/5);
            for(String pattern:List.of("checker","stripes","rings","scatter")) {
                // 0 and -2 select the legacy normal and sparseFrom paths.
                for(int count:new int[]{0,-2,-1,low,low+1,size*size/colors.size()}) {
                    var random=new Random(321);
                    Set<Pos> common=new HashSet<>();
                    for(int i=0;i<128;i++) {
                        var cells=(count==0 || count==-2)?RoundLayouts.build(size,colors,pattern,"a",count==-2,random)
                            :RoundLayouts.build(size,colors,pattern,"a",count,random);
                        if(i==0)common.addAll(cells.keySet());
                        common.removeIf(p->!"a".equals(cells.get(p)));
                        if(common.isEmpty())break;
                    }
                    require(common.isEmpty(),"permanent "+size+" "+pattern+" count="+count+" "+common);
                }
            }
        }
    }
    private static void legacySequence() {
        // Captured from the previous release. Layout edits must not advance the shared match RNG.
        var random=new Random(321);
        var replay=new Random(321);
        for(String pattern:List.of("checker","stripes","rings"))for(boolean sparse:List.of(true,false)) {
            var cells=RoundLayouts.build(17,List.of("a","b","c","d","e","f"),pattern,"c",sparse,random);
            require(cells.equals(RoundLayouts.build(17,List.of("a","b","c","d","e","f"),pattern,"c",sparse,replay)),"seed replay");
        }
        require(random.nextLong()==1358421338263873878L,"legacy random sequence");
    }
    private static void rejectInvalidCounts() {
        for(int amount:new int[]{-2,0,15,97}) {
            try {
                RoundLayouts.build(17,List.of("a","b","c"),"scatter","a",amount,new Random(1));
                throw new AssertionError("invalid safeCells "+amount);
            } catch(IllegalArgumentException expected) {
                require(expected.getMessage().contains("安全格"),"wrong rejection");
            }
        }
    }
    private static boolean reachable(Map<Pos,String> cells,Pos p,String target,boolean minimumTiling) {
        int radius=minimumTiling?3:2;
        for(int dx=-radius;dx<=radius;dx++) for(int dz=-radius;dz<=radius;dz++)
            if(dx*dx+dz*dz<=(minimumTiling?13:8) && target.equals(cells.get(new Pos(p.x()+dx,0,p.z()+dz)))) return true;
        return false;
    }
    private static final class Probe implements Effects {
        final Map<Pos,String> world=new HashMap<>();
        int batches;
        boolean reject;
        public void block(Pos p,String id){world.put(p,id);}
        public void particle(Pos p){}
        public void replace(Map<Pos,String> next){
            if(reject)throw new IllegalStateException("injected");
            batches++;
            Effects.super.replace(next);
        }
    }
    private static void exerciseGame(boolean mono) throws Exception {
        String choose="""
            {"op":"choose","patterns":["checker","stripes","rings"],"excludePrevious":true,"sparseFrom":2}
            """;
        var data=Schema.parse("""
            {"manifest":{"format":1,"level":"L1","requires":["core:1","arena:patterns","rules:exclude_previous","views:hotbar"],
              "optional":[],"depends":[],"id":"demo","alias":"demo","name":"demo","mode":"solo","version":"1.0.0",
              "icon":"minecraft:red_wool","description":"test","min":2,"max":2,"countdown":5,"grace":0},
             "views":{"title":"test","goal":"test","hotbar":"target","buttons":[],
               "fields":[{"id":"target","label":"target"},{"id":"time","label":"time"},{"id":"alive","label":"alive"}]},
             "arena":{"size":17,"layers":1,"spacing":4,"palette":{"red_wool":"red","blue_wool":"blue"}},
             "rules":{"end":"lastAlive","tie":"none","variables":{},"events":[
               {"on":"start","actions":[%s,{"op":"timer","after":1,"event":"drop","show":true}]},
               {"on":"drop","actions":[{"op":"removeOthers"},{"op":"timer","after":1,"event":"again","show":false}]},
               {"on":"again","actions":[%s,{"op":"timer","after":1,"event":"drop","show":true}]},
               {"on":"fall","actions":[{"op":"eliminate"}]}
             ]}}
            """.formatted(choose,choose)).getAsJsonObject();
        if(mono) data.getAsJsonObject("arena").getAsJsonObject("palette").remove("blue_wool");
        var pack=Schema.validate(data,"demo");
        for(int i:List.of(1,2)){
            var invalid=data.deepCopy();
            invalid.getAsJsonObject("manifest").getAsJsonArray("requires").remove(i);
            try {
                Schema.validate(invalid,"missing");
                throw new AssertionError("missing capability "+i);
            } catch(IllegalArgumentException expected){
                require(expected.getMessage().contains(i==1?"arena:patterns":"rules:exclude_previous"),"missing capability check");
            }
        }
        Game game=new Game(pack,List.of(new UUID(0,1),new UUID(0,2)),0,42);
        Probe fx=new Probe();
        fx.world.putAll(game.board().cells());
        for(int n=1;n<=12;n++) {
            String previous=game.hotbarTarget();
            require(game.round()==n && !previous.isEmpty(),"round");
            require(fx.world.equals(game.board().cells()),"complete replacement");
            game.tick(2*n-1,Map.of(),fx);
            require(fx.world.values().stream().allMatch(c->c.equals("minecraft:air")||c.equals("minecraft:"+previous)),"drop");
            game.tick(2*n,Map.of(),fx);
            require(previous.equals(game.hotbarTarget())==mono && fx.batches==n,"no immediate repeat");
        }
        game.tick(25,Map.of(),fx);
        var last=game.board();
        var target=game.hotbarTarget();
        fx.reject=true;
        try {
            game.tick(26,Map.of(),fx);
            throw new AssertionError("replace must propagate failure");
        }catch(IllegalStateException ex){
            require("injected".equals(ex.getMessage()),"unexpected error");
        }
        require(game.round()==13 && last==game.board() && target.equals(game.hotbarTarget()),"no premature publication");
    }
    public static void main(String[] args) throws Exception {
        int pairs=0;
        for(int size=9;size<=25;size+=2) for(int n=1;n<=Math.min(8,size/2+1);n++) {
            List<String> colors=new ArrayList<>();
            for(int i=0;i<n;i++) colors.add("color"+i);
            for(String pattern:List.of("stripes","checker","rings","scatter")) for(String target:colors)
                checkLayout(size,colors,pattern,target,++pairs);
        }
        noPermanentCell();
        legacySequence();
        rejectInvalidCounts();
        exerciseGame(false);
        exerciseGame(true);
        System.out.println("RoundLayoutsCheck PASS "+pairs+" layout pairs, legacy sequence, scatter, exact counts, mono, exclusion, full refill, failed publication");
    }
}

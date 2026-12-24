package io.github.jiaotianjian67.smallgame;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.world.level.block.Blocks;
import static io.github.jiaotianjian67.smallgame.BuildRound.Phase.*;
import io.github.jiaotianjian67.smallgame.Api.Pos;
import io.github.jiaotianjian67.smallgame.PlotField.Plot;

/** 独立离线检查。传入已有建筑包的隔离目录。 */
public final class ContestUxCheck implements BuildRound.Host {
    private final Map<Pos,String> cells=new HashMap<>();
    private int visits;
    public boolean prepared(UUID id,Plot plot,String template){return true;}
    public void creative(UUID id,boolean enabled){}
    public boolean allowed(String s,boolean floor){return s.startsWith("minecraft:");}
    public boolean write(Plot plot,Pos p,String s){cells.put(p,s);return true;}
    public boolean restore(Plot plot,String template,int budget){return true;}
    public boolean reviewReady(Plot target){visits++;return true;}
    public void alert(int seconds,boolean title){}
    public void award(UUID match,String topic,int players,BuildRound.Result result){}
    public static void main(String[] args){
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        for(var b:List.of(Blocks.CHEST,Blocks.FURNACE,Blocks.OAK_DOOR,Blocks.CRAFTING_TABLE,Blocks.LEVER,Blocks.WHITE_BED))
            assert ContestHost.safe(b.defaultBlockState()):b;
        for(var b:List.of(Blocks.COMMAND_BLOCK,Blocks.JIGSAW,Blocks.STRUCTURE_BLOCK,Blocks.BARRIER))
            assert !ContestHost.safe(b.defaultBlockState()):b;
        var packs=new Packs(Path.of(args[0]),true,true);packs.reload();
        var list=new ArrayList<>(packs.all().values());
        Pages.popular(list,Map.of());
        assert list.stream().map(Api.Pack::name).toList().equals(List.of("密室杀手","建筑大师","疯狂抓捕","方块躲猫猫"));
        var stats=new HashMap<String,Career.Totals>();
        for(var pack:packs.all().values()){
            var value=new Career.Totals();value.games=stats.size()+1;stats.put(pack.id(),value);
        }
        list=new ArrayList<>(packs.all().values());Pages.popular(list,stats);
        assert list.size()==5;
        for(int i=0;i<5;i++)assert stats.get(list.get(i).id()).games==stats.size()-i;
        var plan=BuildPlan.read(packs.all().get("buildmaster"));
        var ids=List.of(new UUID(0,1),new UUID(0,2),new UUID(0,3),new UUID(0,4));
        var h=new ContestUxCheck();
        var game=new BuildRound(UUID.randomUUID(),plan,ids,new Random(13),h,Set.of(),List.of());
        for(int i=0;i<=plan.voteTicks();i++)game.tick();
        assert game.phase()==BUILD;
        var f=game.field;var id=ids.getFirst();var floor=new Pos(0,0,0);
        assert !f.edit(id,0,floor,"minecraft:chest");
        assert f.edit(id,0,floor,PlotField.AIR);
        assert !f.edit(ids.getLast(),0,floor,"minecraft:stone");
        assert f.edit(id,0,floor,"minecraft:chest");
        var edge=new Pos(13,1,0);
        assert !f.pair(id,0,edge,"minecraft:red_bed",new Pos(14,1,0),"minecraft:red_bed");
        assert h.cells.get(edge).equals(PlotField.AIR);
        assert f.pair(id,0,edge,"minecraft:oak_door",new Pos(13,2,0),"minecraft:oak_door");
        for(int i=0;i<plan.minimumBlocks();i++)assert f.edit(id,0,new Pos(i%10,1,i/10),"minecraft:stone");
        for(int i=0;i<=plan.buildTicks();i++)game.tick();
        for(int i=0;i<200;i++){
            assert game.phase()==OBSERVE&&!game.rate(ids.get(1),1,2);
            game.tick();
        }
        assert game.phase()==REVIEW&&h.visits==1&&!game.rate(id,1,4);
        assert game.rate(ids.get(1),1,2)&&game.rate(ids.get(1),1,4);
        assert !game.rate(ids.get(1),2,4);
        for(int i=0;i<200;i++){assert game.phase()==REVIEW;game.tick();}
        assert game.phase()==STATS&&!game.rate(ids.get(1),1,2);
        System.out.println("PASS floor / pairs / 200 observe + 200 review / owner / stale");
    }
}

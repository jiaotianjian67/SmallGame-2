package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

public final class SceneRecoveryCheck {
    static final String DIM="smallgame:arena_3";
    static CompoundTag snapshot(UUID player){
        var t=new CompoundTag();
        t.putInt("format",1);t.putString("player",player.toString());
        t.putString("tx",UUID.randomUUID().toString());t.putString("game","demo");
        t.putString("dimension",DIM);
        t.putDouble("x",7.25);t.putDouble("y",81.5);t.putDouble("z",-6.75);
        t.putFloat("yaw",35);t.putFloat("pitch",12);
        t.putFloat("hp",16);t.putInt("food",18);t.putFloat("sat",3.5f);t.putInt("selected",4);
        var ops=NbtOps.INSTANCE;
        t.put("mode",GameType.CODEC.encodeStart(ops,GameType.CREATIVE).getOrThrow());
        var a=new Abilities();a.flying=true;a.mayfly=true;
        t.put("abilities",Abilities.Packed.CODEC.encodeStart(ops,a.pack()).getOrThrow());
        var items=new ArrayList<>(Collections.nCopies(43,ItemStack.EMPTY));
        items.set(4,new ItemStack(Items.AMETHYST_SHARD,3));
        t.put("items",ItemStack.OPTIONAL_CODEC.listOf().encodeStart(ops,items).getOrThrow());
        return t;
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        var holder=Items.AMETHYST_SHARD.builtInRegistryHolder();
        if(!holder.areComponentsBound())holder.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY);
        var air=Blocks.AIR.defaultBlockState();var stone=Blocks.STONE.defaultBlockState();
        if(args.length==3&&args[0].equals("stage")){
            var dir=Path.of(args[1]);
            var writer=new ArenaJournal(dir.resolve("arena.wal"));
            for(int i=0;i<4096;i++){
                var cell=new ArenaJournal.Cell(DIM,new BlockPos(512+i%64,160,i/64).asLong());
                writer.append(cell,air.toString(),stone.toString());
                if(i%2==0)writer.append(cell,air.toString(),Blocks.BARRIER.defaultBlockState().toString());
            }
            writer.sync();
            NbtIo.writeCompressed(snapshot(UUID.fromString(args[2])),dir.resolve("pending.nbt"));
            Runtime.getRuntime().halt(39);
        }
        var root=Files.createTempDirectory("sg-stage");UUID id=UUID.randomUUID();
        try{
            var child=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),
                "-cp",System.getProperty("java.class.path"),SceneRecoveryCheck.class.getName(),"stage",
                root.toString(),id.toString()).directory(root.toFile()).inheritIO().start();
            int exit=child.waitFor();assert exit==39;
            for(int attempt=0;attempt<2;attempt++){
                var wal=new ArenaJournal(root.resolve("arena.wal"));wal.read();assert wal.entries.size()==4096;
                for(var e:wal.entries.entrySet()){
                    assert Scenes.restoreState(e.getValue(),stone)==air;
                    assert Scenes.restoreState(e.getValue(),air)==air;
                    assert Scenes.restoreState(e.getValue(),Blocks.DIRT.defaultBlockState())==null;
                    boolean even=BlockPos.of(e.getKey().pos()).getX()%2==0;
                    assert (Scenes.restoreState(e.getValue(),Blocks.BARRIER.defaultBlockState())==air)==even;
                }
                var t=Arenas.readPlayer(root.resolve("pending.nbt"),id);
                var s=Arenas.decode(t,NbtOps.INSTANCE,null,43);
                assert t.getString("dimension").orElseThrow().equals(DIM)&&s.x()==7.25&&s.y()==81.5&&s.z()==-6.75;
                assert s.fire()==0&&s.frozen()==0;
                t.putInt("fire",31);t.putInt("frozen",64);
                var active=Arenas.decode(t,NbtOps.INSTANCE,null,43);
                assert active.fire()==31&&active.frozen()==64;
                assert s.hp()==16&&s.food()==18&&s.saturation()==3.5f&&s.yaw()==35&&s.pitch()==12;
                assert s.mode()==GameType.CREATIVE&&s.abilities().flying()&&s.selected()==4;
                assert s.items().get(4).is(Items.AMETHYST_SHARD)&&s.items().get(4).getCount()==3;
                var marker=Arenas.marker(t);
                assert marker.equals("sg.return."+t.getString("tx").orElseThrow());
                t.putFloat("hp",Float.NaN);SceneCheck.reject(()->Arenas.decode(t,NbtOps.INSTANCE,null,43));
            }
            var rules=new SceneRules(root);
            rules.bind("demo",1,-1,"one",new BlockPos(450,140,-64),new BlockPos(578,202,64));
            rules.bind("demo",1,1,"one",new BlockPos(514,160,2),new BlockPos(514,160,2));
            var second=new SceneRules(root);second.read();
            assert second.spawn("demo",1,0,null).equals(new Api.Pos(2,0,2));
            assert second.area("demo",1,new Api.Board(71,1,1,Map.of()))!=null;
            try{second.area("demo",1,new Api.Board(151,1,1,Map.of()));throw new AssertionError();}
            catch(IllegalStateException expected){}
            try{second.area("demo",1,new Api.Board(17,1,1,Map.of(new Api.Pos(0,-21,0),"stone")));
                throw new AssertionError();}catch(IllegalStateException expected){}
            var columns=new Api.Board(61,1,4,Map.of(),"",0,0,0,List.of(),30,false);
            var fixed=Arenas.center(1);
            assert second.origin("columns",1,columns).equals(fixed);
            var seat=fixed.offset(0,6,-25);
            second.bind("columns",1,0,"one",seat,seat);
            var shifted=second.origin("columns",1,columns);
            assert shifted.equals(fixed.offset(0,0,12)):shifted;
            assert second.origin("columns",2,columns).equals(Arenas.center(2));
            second.bind("columns",1,-1,"one",fixed.offset(-30,-25,-30),fixed.offset(30,159,30));
            try{second.origin("columns",1,columns);throw new AssertionError();}
            catch(IllegalStateException expected){}
            second.forget("one");assert second.spawn("demo",1,0,null)==null;
            System.out.println("SceneRecoveryCheck PASS");
        }finally{
            try(var walk=Files.walk(root)){for(var file:walk.sorted(Comparator.reverseOrder()).toList())Files.delete(file);}
        }
    }
}
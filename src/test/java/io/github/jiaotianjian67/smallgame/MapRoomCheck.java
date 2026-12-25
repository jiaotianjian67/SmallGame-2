package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.nio.file.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

public final class MapRoomCheck {
    static void studio(Projection model)throws Exception{
        var world=Files.createTempDirectory("map-studio");
        var root=Files.createDirectory(world.resolve("smallgame"));
        var draft=new MapDraft("my_house","house","test","建造者",2,2,false,BlockPos.ZERO);
        draft.config("title","自建 小屋");
        draft.mark(0,new BlockPos(10,0,10));
        try{draft.text();throw new AssertionError();}catch(IllegalArgumentException expected){}
        var snapshots=new StudioDrafts(root);
        var owner=java.util.UUID.randomUUID();
        var snapshot=draft.snapshot("test",3,64,"digest");
        snapshots.save(owner,draft.id,snapshot);
        assert snapshots.list(owner).equals(List.of(draft.id));
        assert snapshots.list(java.util.UUID.randomUUID()).isEmpty();
        var restored=new MapDraft(draft.id,"house","test","作者",2,2,false,BlockPos.ZERO);
        try{restored.restore(snapshot,2);throw new AssertionError();}catch(IllegalArgumentException expected){}
        restored.restore(snapshots.load(owner,draft.id),3);
        assert restored.pending();
        restored.mark(0,BlockPos.ZERO);
        assert restored.text().contains("bounds=0 0 0 10 0 10")&&!restored.text().contains("@game");
        snapshots.save(owner,draft.id,restored.snapshot("test",3,64,"digest"));
        assert !snapshots.load(owner,draft.id).containsKey("@first");
        draft.mark(0,BlockPos.ZERO);
        draft.mark(2,new BlockPos(1,0,1));draft.mark(2,new BlockPos(2,0,2));
        try{draft.mark(3,new BlockPos(2,0,2));throw new AssertionError();}catch(IllegalArgumentException expected){}
        draft.mark(3,new BlockPos(3,0,3));draft.mark(4,new BlockPos(4,0,4));
        draft.device("lift");draft.mark(6,new BlockPos(5,0,5));draft.mark(6,new BlockPos(6,0,6));
        draft.mark(5,new BlockPos(4,0,4));draft.mark(5,new BlockPos(3,0,3));
        try{MapLibrary.compile(draft.id,draft.text(),model);throw new AssertionError();}catch(IllegalArgumentException expected){}
        draft.undo();
        var copy=MapLibrary.compile(draft.id,draft.text(),model);
        assert copy.blocks().size()==121&&copy.starts().size()==2&&copy.devices().size()==1;
        assert copy.entry().card().title().equals("自建 小屋");
        var plot=StudioPlot.reserve(root,3,draft.id);
        assert plot>=64&&StudioPlot.reserve(root,3,"second")!=plot;
        var lib=new MapLibrary(root);
        var templates=Map.of("house",new Scenes.Model(1,1,model,""));
        assert lib.scan(templates).copies().isEmpty();
        assert copy.prebuilt()&&!copy.large();
        var trial=new MapLibrary.Catalog(Map.of(draft.id,copy),Map.of());
        var target=new MapLibrary.Target("test","test",3,false,false);
        assert MapLibrary.playable(world,target,trial,trial).copies().isEmpty();
        var files=Files.createDirectories(world.resolve("dimensions/smallgame/arena_3/region"));
        int number=0;
        for(var origin:StudioPlot.rooms(plot)){
            for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++)
                Files.write(files.resolve(Prebuilt.region((origin.getX()>>9)+x,(origin.getZ()>>9)+z)),new byte[8192]);
            if(++number<4){
                try{StudioPlot.publish(root,"test",draft.id,3,plot,draft.text(),copy);throw new AssertionError();}
                catch(IllegalArgumentException expected){}
                assert lib.scan(templates).copies().isEmpty();
                assert MapLibrary.playable(world,target,trial,trial).copies().isEmpty();
            }
        }
        StudioPlot.publish(root,"test",draft.id,3,plot,draft.text(),copy);
        assert MapLibrary.playable(world,target,trial,trial).copies().get(draft.id)==copy;
        for(int slot=1;slot<=4;slot++)
            assert Prebuilt.find(world,"test",3,slot,copy,false).equals(Prebuilt.center(plot,slot));
        var legacy=MapLibrary.compile(draft.id,draft.text().replace("prebuilt=true",""),model);
        assert !legacy.prebuilt()&&!legacy.large();
        var loaded=lib.scan(templates).copies().get(draft.id);
        assert loaded!=null&&loaded.entry().equals(copy.entry());
        var file=root.resolve("maps/my_house.properties");
        try{StudioPlot.publish(root,"test",draft.id,3,plot,"broken",copy);throw new AssertionError();}catch(IllegalArgumentException expected){}
        assert Files.readString(file).equals(draft.text());
        Files.writeString(file,"template=house\nmin=broken");
        var broken=lib.scan(templates);
        assert broken.copies().get(draft.id)==loaded&&broken.errors().containsKey(draft.id);
        Files.writeString(file,draft.text()+"enabled=false\n");
        assert lib.scan(templates).copies().isEmpty();
        Files.writeString(file,draft.text());assert lib.scan(templates).copies().containsKey(draft.id);
        Files.delete(file);assert lib.scan(templates).copies().isEmpty();
        assert loaded.starts().size()==2;
        assert Routes.list(List.of(),true).stream().anyMatch(r->r.path().equals("map"));
        assert Routes.list(List.of(),false).stream().noneMatch(r->r.path().startsWith("map"));
    }
    record Cell(BlockState state) implements net.minecraft.world.level.BlockGetter {
        public int getHeight(){return 384;}
        public int getMinY(){return -64;}
        public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos p){return null;}
        public BlockState getBlockState(BlockPos p){return BlockPos.ZERO.equals(p)?state:Blocks.AIR.defaultBlockState();}
        public net.minecraft.world.level.material.FluidState getFluidState(BlockPos p){return getBlockState(p).getFluidState();}
    }
    public static void main(String[] args)throws Exception{
        SharedConstants.tryDetectVersion();Bootstrap.bootStrap();
        for(int x:new int[]{-33,-32,31,32})for(int z:new int[]{-33,-32,31,32})
            for(int y:new int[]{-1,0,102,103})
                assert ContestHost.inside(new net.minecraft.core.BlockPos(x,y,z),32,64,102)
                    ==(x>=-32&&x<=31&&z>=-32&&z<=31&&y>=0&&y<=102);
        for(var type:List.of(net.minecraft.world.entity.ai.attributes.Attributes.WAYPOINT_RECEIVE_RANGE,
                net.minecraft.world.entity.ai.attributes.Attributes.WAYPOINT_TRANSMIT_RANGE)){
            var range=new net.minecraft.world.entity.ai.attributes.AttributeInstance(type,ignored->{});
            for(double initial:new double[]{0,32,128}){
                range.setBaseValue(initial);
                RoleRuntime.range(range,true);RoleRuntime.range(range,true);
                assert range.getValue()==0&&range.getBaseValue()==initial&&range.getPermanentModifiers().isEmpty();
                RoleRuntime.range(range,false);RoleRuntime.range(range,false);
                assert range.getValue()==initial&&range.getModifiers().isEmpty();
            }
        }
        for(var role:RoleRound.Role.values()){
            var title=RoleRuntime.roleTitle("本人",role);
            assert title.getString().equals("本人");
            var color=title.getStyle().getColor();
            switch(role){
                case ATTACKER -> {assert color.getValue()==net.minecraft.ChatFormatting.RED.getColor();}
                case INVESTIGATOR -> {assert color.getValue()==net.minecraft.ChatFormatting.BLUE.getColor();}
                case CIVILIAN -> {assert color==null;}
            }
        }
        assert (Arenas.COPY_FLAGS & net.minecraft.world.level.block.Block.UPDATE_SKIP_ON_PLACE)!=0;
        assert (Arenas.COPY_FLAGS & net.minecraft.world.level.block.Block.UPDATE_CLIENTS)!=0;
        var stripe=new SceneBlocks.Builder(16);
        stripe.add(0,0,0,stripe.id(Blocks.BLACK_WOOL.defaultBlockState()));
        stripe.add(1,0,0,stripe.id(Blocks.YELLOW_WOOL.defaultBlockState()));
        stripe.add(2,0,0,stripe.id(Blocks.YELLOW_WOOL.defaultBlockState()));
        stripe.add(0,2,0,stripe.id(Blocks.STONE.defaultBlockState()));
        stripe.add(1,4,0,stripe.id(Blocks.BARRIER.defaultBlockState()));
        var closed=MapLibrary.closeStripes(stripe.build());
        var deck=Prebuilt.withDeck(closed);
        var seatsOnDeck=new HashSet<BlockPos>();
        for(int i=0;i<32;i++){
            var floor=Prebuilt.deck(closed).offset(Prebuilt.seat(i));
            assert seatsOnDeck.add(floor)&&deck.get(floor).is(Blocks.BARRIER);
            assert !deck.containsKey(floor.above())&&!deck.containsKey(floor.above(2));
        }
        assert deck.size()==closed.size()+393;
        assert closed.get(BlockPos.ZERO.above()).is(Blocks.BARRIER);
        assert closed.get(BlockPos.ZERO.above(2)).is(Blocks.STONE)&&closed.get(BlockPos.ZERO.above(3))==null;
        assert closed.get(new BlockPos(1,3,0)).is(Blocks.BARRIER)&&closed.get(new BlockPos(2,1,0))==null;
        var terrain=new SceneBlocks.Builder(5000);
        int stone=terrain.id(Blocks.STONE.defaultBlockState());
        for(int x=-31;x<=31;x++)for(int z=-31;z<=31;z++)terrain.add(x,-10,z,stone);
        terrain.add(0,116,0,stone);
        var scene=terrain.build();
        var target=Prebuilt.deck(scene);
        assert target.getY()==10&&target.distSqr(new BlockPos(0,10,0))==64;
        var layout=new HashMap<BlockPos,BlockState>();
        for(int x=0;x<51;x++)for(int z=0;z<51;z++)layout.put(new BlockPos(x,0,z),Blocks.STONE.defaultBlockState());
        var boxes=AwardLayout.compile(layout);
        assert boxes.size()==1&&boxes.getFirst().width()==51&&boxes.getFirst().depth()==51;
        layout.put(new BlockPos(51,0,0),Blocks.GLASS.defaultBlockState());
        try{AwardLayout.compile(layout);throw new AssertionError();}catch(java.io.IOException expected){}
        layout.clear();
        for(int i=0;i<97;i++)layout.put(new BlockPos(i%20*2,0,i/20*2),Blocks.GLASS.defaultBlockState());
        try{AwardLayout.compile(layout);throw new AssertionError();}catch(java.io.IOException expected){}
        var before=Prebuilt.footprint(new BlockPos(0,118,0));
        var air=Blocks.AIR.defaultBlockState();
        var barrier=Blocks.BARRIER.defaultBlockState();
        var changes=Prebuilt.transition(scene,target,true,p->before.contains(p)?barrier:air);
        for(var change:changes)if(change.install())before.add(change.pos());else before.remove(change.pos());
        assert before.equals(Prebuilt.footprint(target));
        assert Prebuilt.transition(scene,target,true,p->before.contains(p)?barrier:air).isEmpty();
        before.remove(target);
        try{Prebuilt.transition(scene,target,true,p->before.contains(p)?barrier:air);throw new AssertionError();}
        catch(IllegalStateException expected){}
        var regions=new HashSet<String>();
        for(int plot=1;plot<=32;plot++)for(int slot=1;slot<=4;slot++){
            var origin=Prebuilt.center(plot,slot);
            for(int x=-1;x<=0;x++)for(int z=-1;z<=0;z++)
                assert regions.add(Prebuilt.region((origin.getX()>>9)+x,(origin.getZ()>>9)+z));
        }
        for(String name:SearchRound.EXTRA){
            var s=new SearchRound.Shape(name,"");
            var state=SearchDisplay.block(s);
            assert !state.isAir();
            assert !SearchDisplay.usesItem(s)||state.getBlock().asItem()!=net.minecraft.world.item.Items.AIR;
        }
        var water=new Cell(Blocks.WATER.defaultBlockState());
        var shallow=new Cell(water.state.setValue(net.minecraft.world.level.block.LiquidBlock.LEVEL,7));
        assert MapWater.touches(water,new AABB(.2,.8,.2,.8,2,.8));
        assert !MapWater.touches(water,new AABB(.2,.9,.2,.8,2,.8));
        assert !MapWater.touches(water,new AABB(1,0,.2,1.6,2,.8));
        assert MapWater.touches(shallow,new AABB(.2,.05,.2,.8,2,.8));
        assert !MapWater.touches(shallow,new AABB(.2,.2,.2,.8,2,.8));
        var slab=new Cell(Blocks.STONE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.WATERLOGGED,true));
        assert !MapWater.touches(slab,new AABB(.1,0,.1,.8,.5,.8));
        assert MapWater.touches(slab,new AABB(.1,.5,.1,.8,1,.8));
        var builder=new SceneBlocks.Builder(169);
        for(int x=0;x<=12;x++)for(int z=0;z<=12;z++)
            builder.add(x,0,z,builder.id(Blocks.STONE.defaultBlockState()));
        var model=new Projection(builder.build(),0);
        studio(model);
        var clock=new GoldClock();
        var field=new RolePlan.Field(600,50,true);
        var points=List.of(BlockPos.ZERO,BlockPos.ZERO.east(),BlockPos.ZERO.north());
        var pending=new HashSet<BlockPos>();
        var random=new Random(1){
            int n;
            public int nextInt(int bound){assert bound==100;return n++%2==0?49:50;}
        };
        clock.roll(599,field,points,random,pending,Set.of());assert random.n==0;
        clock.roll(600,field,points,random,pending,Set.of(points.getFirst()));
        assert pending.equals(Set.of(points.getLast()))&&random.n==3;
        clock.roll(600,field,points,random,pending,Set.of());assert random.n==3;
        clock.roll(1200,field,points,random,pending,Set.of());assert pending.size()==2&&random.n==6;
        for(var init:net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_INITIALIZERS
            .build(net.minecraft.data.registries.VanillaRegistries.createLookup()))init.apply();
        var bladeItem=net.minecraft.world.item.Items.IRON_SWORD.getDefaultInstance();
        Hotbar.bladeInput(bladeItem);
        assert bladeItem.get(net.minecraft.core.component.DataComponents.CONSUMABLE).consumeSeconds()>20;
        var bladeCooldown=bladeItem.get(net.minecraft.core.component.DataComponents.USE_COOLDOWN);
        assert bladeCooldown.ticks()==300&&bladeCooldown.cooldownGroup().orElseThrow().equals(Hotbar.BLADE_GROUP);
        assert !net.minecraft.world.item.Items.IRON_SWORD.getDefaultInstance().has(net.minecraft.core.component.DataComponents.USE_COOLDOWN);
        var speed=net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED;
        var mods=net.minecraft.world.item.Items.IRON_SWORD.components().get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS);
        assert Math.ceil(20/mods.compute(speed,4,net.minecraft.world.entity.EquipmentSlot.MAINHAND))==13;
        var dir6=Files.createTempDirectory("large-copy");
        var file6=dir6.resolve("test.wal");
        var log=new CopyJournal(file6);
        var cells=(SceneBlocks)model.blocks();
        for(int slot=1;slot<=4;slot++){
            var center=Arenas.largeCenter(slot);
            log.before("arena",center,cells,0,100);
            log.before("arena",center,cells,100,cells.size());
        }
        log.close();log.open();
        for(int slot=1;slot<=4;slot++)for(int i=0;i<cells.size();i++){
            var cell=log.next();
            assert cell.at().equals(cells.at(i,Arenas.largeCenter(slot)))&&cell.state()==cells.state(i);
        }
        assert log.next()==null;
        byte[] bytes=Files.readAllBytes(file6);bytes[10]^=1;Files.write(file6,bytes);
        log.open();
        try{log.next();throw new AssertionError();}catch(java.io.IOException expected){}
        log.checkpoint();Files.delete(dir6);
        var odds=new RoleHistory.Odds(30,10);var prior=new RoleHistory.Odds(20,20);
        assert odds.display(prior,0).contains("§a▲20%")&&odds.display(prior,10).contains("§c▼15%");
        assert odds.display(prior,20).contains("§a▲30%")&&odds.display(odds,20).contains("§710%");
        assert !odds.display(null,0).contains("§");
        String text="""
            pool=test
            min=4
            max=24
            rotation=90
            template=house
            spectator.1=11 0 11
            pickup.1=10 0 10
            facility.a=9 0 9
            action.a=lift 9 0 10
            """;
        for(int i=0;i<24;i++)text+="spawn."+i+"="+i%8+" 0 "+i/8+"\n";
        {
        var root=Files.createTempDirectory("map-edit");
        var file=Files.createDirectories(root.resolve("maps")).resolve("a.properties");
        Files.writeString(file,text);
        var library=new MapLibrary(root);
        var templates=Map.of("house",new Scenes.Model(0,0,model,""));
        var old=library.scan(templates).copies().get("a");
        assert old!=null&&library.listStarts("a").lines().count()==24;
        for(String invalid:List.of("1 0 0","13 0 0","0 1 0","-","32768 0 0")){
            try{library.edit(("scene map a spawn.0 "+invalid).split(" "));throw new AssertionError(invalid);}
            catch(java.io.IOException expected){assert Files.readString(file).equals(text);}
        }
        var local=new net.minecraft.core.BlockPos(4,0,7);
        for(int angle:new int[]{0,90,180,270})for(int slot=1;slot<=4;slot++){
            var props=new Properties();props.setProperty("offset","-10 3 6");props.setProperty("rotation",""+angle);
            var center=Arenas.center(slot);
            var at=local.rotate(SceneDraft.rotation(angle)).offset(-10,3,6).offset(center);
            assert MapLibrary.local(at,center,props).equals(local);
        }
        var center=Arenas.center(3);
        library.edit("scene map a spawn.0 here".split(" "),templates,center.offset(-7,0,4),center);
        assert library.listStarts("a").contains("spawn.0 = 4 0 7");
        assert !old.starts().equals(library.scan(templates).copies().get("a").starts());
        }
        var overlay=MapLibrary.compile("a",text,model,"4 1 6 0\n5 1 6 7");
        assert overlay.wet().size()==171&&overlay.blocks().size()==169;
        assert overlay.wet().get(new net.minecraft.core.BlockPos(-6,1,4)).is(Blocks.WATER);
        for(var bad:List.of("0 1 0 0","4 0 6 0","4 1 6 16","4 1 6 3\n4 1 6 1","0 1 127 0","10 2 10 0")){
            try{MapLibrary.compile("a",text,model,bad);throw new AssertionError(bad);}
            catch(IllegalArgumentException expected){}
        }
        var a=MapLibrary.compile("a",text,model);
        var b=MapLibrary.compile("b",text,model);
        assert Arenas.canShift(b.blocks());
        var wide=new SceneBlocks.Builder(2);
        int wideStone=wide.id(Blocks.STONE.defaultBlockState());
        wide.add(-145,-20,-100,wideStone);wide.add(164,55,150,wideStone);
        var blocks=wide.build();
        var copy=new MapLibrary.Copy(a.entry(),blocks,a.markers(),a.starts(),a.pickups(),a.spectator(),a.locked(),a.devices(),blocks,true,false,a.geometry());
        var plots=Files.createTempDirectory("studio-index");
        var poolTarget=new MapLibrary.Target("probe","test",11,true,true);
        var pool=new MapLibrary.Catalog(Map.of("a",copy),Map.of());
        var hide=new MapLibrary.Copy(a.entry(),blocks,a.markers(),a.starts(),List.of(),a.spectator(),a.locked(),Map.of(),blocks,true,false,a.geometry());
        var hiddenPool=new MapLibrary.Catalog(Map.of("a",hide),Map.of());
        var hiddenTarget=new MapLibrary.Target("probe","test",11,true,false,true);
        assert MapLibrary.playable(plots,hiddenTarget,hiddenPool,hiddenPool).copies().isEmpty();
        Files.createDirectories(plots.resolve("smallgame/prebuilt/probe"));
        var unavailable=MapLibrary.playable(plots,poolTarget,pool,pool);
        assert unavailable.copies().isEmpty()&&unavailable.errors().containsKey("a");
        var studioRegions=Files.createDirectories(plots.resolve("dimensions/smallgame/arena_11/region"));
        var lease=StudioPlot.reserve(plots.resolve("smallgame"),11,"a");
        assert lease==64;
        for(var origin:StudioPlot.rooms(lease))for(int dx=-1;dx<=0;dx++)for(int dz=-1;dz<=0;dz++)
            Files.write(studioRegions.resolve(Prebuilt.region((origin.getX()>>9)+dx,(origin.getZ()>>9)+dz)),new byte[8192]);
        StudioPlot.publish(plots.resolve("smallgame"),"probe","a",11,lease,text,copy);
        assert MapLibrary.playable(plots,poolTarget,pool,unavailable).copies().get("a")==copy;
        var changed=new MapLibrary.Copy(a.entry(),blocks,a.markers(),a.starts(),a.pickups(),a.spectator(),a.locked(),a.devices(),blocks,true,false,"wrong");
        var revised=MapLibrary.playable(plots,poolTarget,new MapLibrary.Catalog(Map.of("a",changed),Map.of()),pool);
        assert revised.copies().get("a")==copy&&revised.errors().containsKey("a");
        var last=StudioPlot.rooms(lease).getLast();
        Files.delete(studioRegions.resolve(Prebuilt.region(last.getX()>>9,last.getZ()>>9)));
        assert MapLibrary.playable(plots,poolTarget,pool,pool).copies().isEmpty();
        for(int i=0;i<9;i++)assert !MapStudio.tool(i).isEmpty();
        assert copy.allowsFoot(new net.minecraft.core.BlockPos(-145,-20,149));
        assert copy.allowsFoot(new net.minecraft.core.BlockPos(164,55,-100));
        assert !copy.allowsFoot(new net.minecraft.core.BlockPos(166,55,-100));
        assert !copy.allowsFoot(new net.minecraft.core.BlockPos(164,64,-100));
        assert a.starts().size()==24&&a.spectator().getX()==-11&&a.devices().size()==1;
        for(String bad:List.of("offset=128 0 0","spawn.1=0 0 0","exclude.wall=0 0 6 12 0 6","pickup.1=10 1 10","action.a=foo 1 0 1")){
            try{MapLibrary.compile("bad",text+bad,model);throw new AssertionError(bad);}
            catch(IllegalArgumentException expected){}
        }
        var maps=new MapLibrary.Catalog(Map.of("a",a,"b",b),Map.of());
        var root=Files.createTempDirectory("map-check");
        try{
            var file=Files.createDirectory(root.resolve("packs")).resolve("test.zip");
            RoleRoundCheck.pack(file,20);
            var packs=new Packs(root);packs.reload();
            var p=packs.all().get("private_test");
            for(String mode:List.of("one","two"))for(int n=mode.equals("one")?4:8;n<=24;n++){
                var room=new Room(p,n);
                for(int i=0;i<n;i++)room.add(new UUID(0,i),"seat"+i,p);
                var host=new UUID(0,0);
                room.selectMode(host,mode);
                for(var id:room.members.keySet())room.ready(id,true,1);
                assert !room.poll(maps,null,1);
                room.ready(host,false,2);assert room.ballot==null;
                room.ready(host,true,3);
                assert !room.poll(maps,null,3);
                assert room.ballot.cast(host,"a",4);
                assert room.poll(new MapLibrary.Catalog(Map.of(),Map.of()),null,203);
                assert room.copy==a;
                room.begin(203);
                room.building=true;
                var seats=Map.copyOf(room.members);
                if(n>room.minimum()){
                    var retry=new Room(p,1);
                    for(var member:room.members.keySet())retry.add(member,"seat",p);
                    retry.selectMode(host,mode);
                    for(var member:seats.keySet())retry.ready(member,true,1);
                    assert !retry.poll(maps,null,2);
                    var ballot=retry.ballot;
                    assert ballot.cast(host,"a",3);
                    retry.remove(new UUID(0,n-1),4);
                    assert retry.ballot==ballot&&!retry.poll(maps,null,5);
                    assert retry.poll(maps,null,202)&&retry.copy==a;
                    retry.begin(203);retry.building=retry.skyWait=true;
                    retry.remove(new UUID(0,n-2),204);
                    assert retry.restartPreparation(204).copy==a;
                    if(retry.countdown!=0){
                        assert retry.poll(maps,null,205)&&retry.copy==a;
                        retry.begin(205);
                        var scores=new ArrayList<Api.Field>();Pages.scoreBoard(retry,host,scores);
                        assert scores.stream().anyMatch(f->Standings.self(f)&&host.equals(Standings.player(f)));
                        for(var row:scores)if(Standings.contains(row)&&!Standings.header(row)){
                            assert retry.members.containsKey(Standings.player(row));
                            assert row.label().matches("#[0-9]+ seat")&&row.value().matches("[0-9]+ 分");
                        }
                    }else assert retry.members.size()<retry.minimum();
                }
                var cleanup=room.cancelMapBuild();
                assert cleanup.finished&&cleanup.key.equals(room.key)&&cleanup.copy==a;
                assert room.members.equals(seats)&&room.ready.isEmpty()&&!room.finished&&!room.building;
                assert room.game==null&&room.ballot==null&&room.copy==null&&room.countdown==0;
                for(var id:room.members.keySet())room.ready(id,true,204);
                assert !room.poll(maps,null,204)&&room.ballot.cast(host,"a",205);
                assert room.poll(maps,null,404);
                room.begin(404);
                room.shiftZ=72;
                assert room.mapOrigin().equals(Arenas.center(room.slot).offset(0,0,72));
                var game=room.game;
                game.rebase(500);
                game.tick(600,Map.of(),null);
                assert game.roles.tick==100;
                try(var history=new RoleHistory(root)){
                    history.start(p.id(),room.match,room.members.keySet(),game.roles);
                    history.start(p.id(),room.match,room.members.keySet(),game.roles);
                }
                try(var history=new RoleHistory(root)){
                    assert history.estimate(room,host).contains("§");
                    assert history.seats(p.id(),room.members.keySet()).values().stream().anyMatch(w->!w.equals(RoleRound.DEFAULT));
                }
                game.tick(5600,Map.of(),null);
                assert game.roles.outcome!=RoleRound.Outcome.OPEN;
                assert room.finish()&&!room.finish();
            }
        }finally{
            try(var paths=Files.walk(root)){for(var path:paths.sorted(Comparator.reverseOrder()).toList())Files.delete(path);}
        }
    }
}

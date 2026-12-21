package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;

public class SixCheck {
    static final String POOL = "manor_full";

    record LocalWorld(SceneBlocks data) implements net.minecraft.world.level.BlockGetter {
        public int getHeight(){return 384;}
        public int getMinY(){return -64;}
        public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(net.minecraft.core.BlockPos pos){return null;}
        public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos pos){
            return data.getOrDefault(pos,Blocks.AIR.defaultBlockState());
        }
        public net.minecraft.world.level.material.FluidState getFluidState(net.minecraft.core.BlockPos pos){
            return getBlockState(pos).getFluidState();
        }
    }

    // Feasibility only. Require a level, clear approach from a real gold point.
    static void checkMerchantSpace(String key, MapLibrary.Copy copy, LocalWorld world) {
        var sites = new ArrayList<net.minecraft.core.BlockPos>();
        for (var gold : copy.pickups()) {
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                var site = gold.relative(d,2);
                if (!copy.within(site.getX()+.5,site.getZ()+.5)
                        || sites.stream().anyMatch(p->p.distSqr(site)<36)
                        || copy.starts().stream().anyMatch(p->p.distSqr(site)<9)
                        || copy.pickups().stream().anyMatch(p->p.distSqr(site)<4)
                        || copy.spectator().distSqr(site)<4) continue;
                boolean clear=true;
                for (var p : List.of(gold.relative(d),site)) {
                    var floor=world.getBlockState(p);
                    if (!floor.isCollisionShapeFullBlock(world,p) || !floor.getFluidState().isEmpty()
                            || !world.getBlockState(p.above()).isAir()
                            || !world.getBlockState(p.above(2)).isAir()) clear=false;
                }
                if (clear) { sites.add(site);break; }
            }
        }
        System.out.println(key+" separated merchant candidates="+sites.size());
        assert sites.size()>=10 : key;
    }

    static final class Draws extends Random {
        int calls;
        @Override public int nextInt(int bound) {
            assert bound == 100;
            return calls++ % 2 == 0 ? 49 : 50;
        }
    }

    static void checkField(MapLibrary.Copy copy, RolePlan.Field field) {
        var points = copy.pickups();
        var pending = new HashSet<net.minecraft.core.BlockPos>();
        var visible = new HashSet<net.minecraft.core.BlockPos>();
        var draws = new Draws();
        var clock = new GoldClock();
        for (int i=1;i<=13;i++) {
            long at = 600L*i;
            int before = draws.calls;
            clock.roll(at-1,field,points,draws,pending,visible);
            assert draws.calls==before;
            var expected = new HashSet<>(pending);
            for (int j=0;j<points.size();j++) {
                var point = points.get(j);
                if ((before+j)%2==0 && !visible.contains(point)) expected.add(point);
            }
            clock.roll(at,field,points,draws,pending,visible);
            clock.roll(at,field,points,draws,pending,visible);
            assert draws.calls==before+points.size() && expected.equals(pending);
            assert Collections.disjoint(pending,visible);
            // Keep some chunks unloaded until the next roll, then model pickup.
            if (i%3!=1) { visible.addAll(pending);pending.clear(); }
            if (i%4==0) visible.clear();
        }
        assert draws.calls==13*points.size();
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var lookup=net.minecraft.data.registries.VanillaRegistries.createLookup();
        for(var entry:net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup))
            entry.apply();
        Path world = Path.of("world/smallgame");
        var templates = new HashMap<String, Scenes.Model>();
        long start = System.nanoTime();
        try (var stream = Files.list(world.resolve("templates"))) {
            for (var path : stream.sorted().toList()) {
                String id = path.getFileName().toString().replace(".litematic", "");
                var model = Projection.read(path);
                templates.put(id, new Scenes.Model(1, Files.size(path), model, ""));
            }
        }
        long scan = System.nanoTime();
        var library = new MapLibrary(world);
        var maps = library.scan(templates);
        long done = System.nanoTime();
        assert maps.errors().isEmpty() : maps.errors();
        assert maps.copies().size() == templates.size();
        var again = library.scan(templates);
        int count = 0, points = 0, gold = 0, water = 0, outerSpawns = 0, outerGold = 0;
        for (var entry : maps.copies().entrySet()) {
            var key = entry.getKey();
            var copy = entry.getValue();
            assert again.copies().get(key) == copy;
            if (!copy.entry().pool().equals(POOL)) continue;
            count++;
            assert copy.large();
            var bounds=copy.wet().bounds;
            assert !copy.within(bounds.high().getX()+2,0);
            assert !copy.within(0,bounds.low().getZ()-2);
            for(var pos:copy.starts()) {
                assert copy.within(pos.getX()+.5,pos.getZ()+.5);
                if(Math.max(Math.abs(pos.getX()),Math.abs(pos.getZ()))>126)outerSpawns++;
            }
            for(var pos:copy.pickups()) {
                assert copy.within(pos.getX()+.5,pos.getZ()+.5);
                if(Math.max(Math.abs(pos.getX()),Math.abs(pos.getZ()))>126)outerGold++;
            }
            assert copy.entry().max() == copy.starts().size();
            for (var a : copy.starts()) {
                assert copy.pickups().stream().anyMatch(b -> a.distSqr(b) <= 25);
                for (var b : copy.starts()) if (!a.equals(b)) {
                    long x = a.getX() - b.getX(), z = a.getZ() - b.getZ();
                    assert x*x + z*z >= 400;
                }
            }
            for (var q : copy.pickups()) assert copy.blocks().get(q).is(Blocks.GOLD_BLOCK);
            var reserved = new ArrayList<>(copy.starts());
            reserved.addAll(copy.pickups());
            reserved.add(copy.spectator());
            assert new HashSet<>(reserved).size() == reserved.size();
            for (var q : reserved)
                assert !copy.wet().containsKey(q.above()) && !copy.wet().containsKey(q.above(2));
            var model = new LocalWorld(copy.wet());
            checkMerchantSpace(key,copy,model);
            var body = new net.minecraft.world.phys.AABB(.2,.01,.2,.8,1.81,.8);
            for (var pos : reserved) assert !MapWater.touches(model,body.move(pos.above()));
            int wet = copy.wet().size() - copy.blocks().size();
            int contacts = 0;
            for (var e : copy.wet().entrySet()) if (e.getValue().is(Blocks.WATER)) {
                assert MapWater.touches(model,body.move(e.getKey()));
                contacts++;
            }
            assert contacts == wet;
            try (var lines = Files.lines(world.resolve("maps/"+key+".water"))) {
                assert wet == lines.filter(s -> !s.isBlank()).count();
            }
            points += copy.starts().size();
            gold += copy.pickups().size();
            water += wet;
        }
        assert count == 6;
        assert outerSpawns>0 && outerGold>0;
        System.out.println("Large boundary spawns="+outerSpawns+" gold="+outerGold);
        var speed=net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED;
        var modifiers=net.minecraft.world.item.Items.IRON_SWORD.components().get(
            net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS);
        double rate=modifiers.compute(speed,4.0,net.minecraft.world.entity.EquipmentSlot.MAINHAND);
        assert Math.ceil(20.0/rate)==13:rate;
        System.out.printf("Projection=%dms scan=%dms maps=%d seats=%d gold=%d water=%d%n",
            (scan-start)/1000000,(done-scan)/1000000,count,points,gold,water);

        var packs = new Packs(Path.of("game"));
        String msg = packs.reload();
        assert packs.all().size() == 11 : msg;
        var old = packs.all().get("shadowmanor");
        var unchanged = new TreeMap<String,String>();
        packs.all().forEach((k,v) -> { if (!k.equals("shadowmanor")) unchanged.put(k,v.hash()); });
        var previous = new Room(old,1);
        assert previous.rolePlan.maps().pool().equals("manor");
        for (int i=0;i<4;i++) previous.add(new UUID(1,i),"Old"+i,old);
        assert !previous.poll(maps,null,1);
        var oldCards = previous.ballot.cards();
        assert !oldCards.isEmpty();
        Path dest = Path.of("game/packs/shadowmanor.zip");
        Files.copy(Path.of("candidate.zip"),dest,StandardCopyOption.REPLACE_EXISTING);
        msg = packs.reload();
        var pack = packs.all().get("shadowmanor");
        assert !pack.hash().equals(old.hash()) && packs.all().size()==11 : msg;
        assert previous.poll(maps,null,201);
        assert previous.copy.entry().pool().equals("manor");
        assert oldCards.contains(previous.copy.entry().card());
        unchanged.forEach((k,v) -> { assert packs.all().get(k).hash().equals(v); });
        var field=RolePlan.read(pack).field();
        assert field.equals(new RolePlan.Field(600,50,true));
        for(var c:maps.copies().values()) if(c.entry().pool().equals(POOL)) checkField(c,field);
        System.out.println("Field rolls checked: "+13*gold);
        int runs=0;
        var played = new HashSet<String>();
        for (var mode : List.of("classic","double","party")) {
            for (int n=mode.equals("double")?8:4;n<=24;n++) {
                for (int i=0;i<4;i++) {
                    var room = new Room(pack,i+1);
                    for (int j=0;j<n;j++) room.add(new UUID(0,j),"S"+j,pack);
                    UUID host = new UUID(0,0);
                    room.selectMode(host,mode);
                    for (var id : room.members.keySet()) room.ready(id,true,1);
                    assert !room.poll(maps,null,1);
                    var vote = room.ballot;
                    var cards = vote.cards();
                    assert vote.deadline==201 && cards.size()==3;
                    for (var card : cards) {
                        var e = maps.copies().get(card.id()).entry();
                        assert e.pool().equals(POOL) && e.accepts(n);
                        assert room.rolePlan.pursuit().title(card).equals(card.title());
                    }
                    var key = cards.getLast().id();
                    assert vote.cast(host,cards.getFirst().id(),2);
                    assert vote.cast(host,key,200) && !vote.cast(host,cards.getFirst().id(),201);
                    assert room.poll(maps,null,201) && room.copy == maps.copies().get(key);
                    played.add(key);
                    room.begin(201);
                    var roles=room.game.roles;
                    assert (roles.shop!=null)==mode.equals("party");
                    int countPerRole=mode.equals("double")||mode.equals("party")&&n>=12?2:1;
                    assert roles.counts.attackers()==countPerRole&&roles.counts.investigators()==countPerRole;
                    assert room.game.waterHazard;
                    room.game.rebase(500);
                    room.game.tick(8899,Map.of(),null);
                    assert !room.game.done();
                    room.game.tick(8900,Map.of(),null);
                    assert room.game.done() && room.finish() && !room.finish();
                    runs++;
                }
            }
        }
        assert played.size()==6 && runs==236 : played+" "+runs;
        var pending = new Room(pack,1);
        for (int i=0;i<11;i++) pending.add(new UUID(2,i),"New"+i,pack);
        pending.selectMode(new UUID(2,0),"party");
        assert !pending.poll(maps,null,1);
        var first=pending.ballot;
        pending.add(new UUID(2,11),"New11",pack);
        for(var id:pending.members.keySet())pending.ready(id,true,5);
        assert !pending.poll(maps,null,5)&&pending.ballot!=first;
        Files.copy(Path.of("old.zip"),dest,StandardCopyOption.REPLACE_EXISTING);
        packs.reload();
        assert packs.all().get("shadowmanor").hash().equals(old.hash());
        assert pending.poll(maps,null,205) && pending.copy.entry().pool().equals(POOL);
        pending.begin(205);
        assert pending.game.roles.shop!=null&&pending.game.roles.counts.attackers()==2;
        unchanged.forEach((k,v) -> { assert packs.all().get(k).hash().equals(v); });
        System.out.println("Vote, start, end and rollback OK: "+runs);
    }
}

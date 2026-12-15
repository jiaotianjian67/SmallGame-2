package io.github.jiaotianjian67.smallgame;

import java.util.*;
import com.google.gson.JsonParser;
import net.minecraft.world.phys.Vec3;

public final class LoadoutCheck {
    private static final Vec3 EYE=new Vec3(512.5,162,0.5), SPEED=new Vec3(1.3,0,0);
    private static boolean launch(Room room,UUID id,int slot,long now){
        return room.items.launch(room,id,slot,now,EYE,SPEED);
    }
    public static void main(String[] args){
        var spec=new Loadout(1,2,8,8,2);
        var belt=new Loadout.Belt(spec);
        assert belt.total()==8 && belt.count(1)==8 && belt.count(2)==0;
        assert !belt.consume(0,20)&&!belt.consume(8,20)&&!belt.consume(2,20);
        assert belt.consume(1,20)&&!belt.consume(1,25);
        for(int i=0;i<5;i++)belt.harvest();
        assert belt.total()==17 && belt.count(1)==16 && belt.count(2)==1;
        assert belt.consume(2,26)&&belt.count(1)==16&&belt.count(2)==0;
        for(int i=0;i<60;i++)belt.harvest();
        int revision=belt.revision();
        belt.harvest();
        assert revision==belt.revision()&&belt.total()==112;
        for(int i=1;i<=7;i++)assert belt.count(i)==16;
        assert belt.consume(6,32);
        assert !belt.consume(7,32);
        belt.harvest();assert belt.total()==112&&belt.count(6)==16;
        var custom=new Loadout.Belt(new Loadout(8,2,4,0,16));
        assert custom.total()==0&&!custom.consume(1,0);
        custom.harvest();assert custom.count(1)==16;
        for(int i=0;i<16;i++)assert custom.consume(1,6L*i);
        assert !custom.consume(1,96);

        var data=JsonParser.parseString("""
            {"arena":{"radius":12,"spacing":5,"layers":1,"palette":{"snow":"雪"},
                "underlay":"minecraft:snow_block","cover":{"material":"minecraft:snow","min":1,"max":8,"cooldownTicks":8}},
             "views":{"buttons":[]},"rules":{"variables":{},"end":"lastAlive","events":[],
             "modes":[{"id":"trial","label":"测试","loadout":{"tool":"wooden_shovel","toolSlot":1,
              "item":"knockback_snowball","firstSlot":2,"lastSlot":8,"initial":8,"yield":2}}]}}
            """).getAsJsonObject();
        var pack=new Api.Pack("test","1.0.0","hash","测试","测试","","","test",2,16,1,0,data);
        var room=new Room(pack,1);
        var players=new ArrayList<UUID>();
        for(int i=0;i<16;i++){
            var id=new UUID(0,i+1);players.add(id);
            room.add(id,"P"+i,pack);
            room.ready(id,true,0);
        }
        room.begin(20);
        UUID a=players.getFirst(),b=players.getLast();
        room.building=true;assert room.belt(a)==null;
        room.building=false;
        assert room.hasLoadout()&&room.isTool(a,0)&&!room.isTool(a,1);
        assert room.item(a).isEmpty()&&!room.consumeItem(a,21)&&room.nextGrant(a)==0;
        assert !launch(room,a,0,21)&&!launch(room,a,2,21);
        for(var id:players)assert launch(room,id,1,21);
        assert !launch(room,a,1,26);
        Collections.reverse(players);
        for(var id:players)assert launch(room,id,1,27);
        for(var id:players)assert !launch(room,id,1,33)&&room.belt(id).total()==6;
        room.items.remove(b);
        assert !launch(room,a,1,34)&&launch(room,b,1,34);
        assert !room.grantItems(60)&&room.belt(a).total()==6;
        room.harvested(a);assert room.belt(a).total()==8&&room.belt(b).total()==5;
        room.offlineItems(b);room.offline.put(b,61L);
        assert !room.hasItem(b)&&!room.isTool(b,0);
        room.offline.remove(b);
        assert room.isTool(b,0)&&room.belt(b).total()==0;
        room.game.quit(a,62);room.grantItems(62);
        assert room.belt(a)==null&&!launch(room,a,1,63);
        room.finish();assert room.belt(b)==null;
        // Reserving one flight per owner applies only to large legacy offhand rooms.
        var original=data.deepCopy();
        var arena=original.getAsJsonObject("arena");
        arena.remove("cover");arena.remove("underlay");
        arena.add("palette",JsonParser.parseString("{\"stone\":\"石\"}"));
        var mode=original.getAsJsonObject("rules").getAsJsonArray("modes").get(0).getAsJsonObject();
        mode.remove("loadout");
        mode.add("grant",JsonParser.parseString("{\"intervalTicks\":20,\"pool\":[\"knockback_snowball\"]}"));
        for(int capacity:new int[]{8,16}){
            var offPack=new Api.Pack("legacy","1.0.0","hash","测试","测试","","","legacy",2,capacity,1,0,original);
            var off=new Room(offPack,1);
            for(var id:players.subList(0,capacity)){
                off.add(id,id.toString(),offPack);off.ready(id,true,0);
            }
            off.begin(20);
            assert off.grantItems(40);
            for(var id:off.members.keySet())assert launch(off,id,0,40);
            assert off.grantItems(60)&&!launch(off,b,0,60)&&off.hasItem(b);
            off.items.remove(players.get(1));
            assert launch(off,b,0,60)==(capacity==8);
            if(capacity==16){
                off.items.remove(b);
                assert launch(off,b,0,61);
            }
            off.finish();
        }
        System.out.println("LoadoutCheck PASS: stacking, overflow, slot, cooldown, 16x2 concurrent, disconnect, cleanup");
    }
}

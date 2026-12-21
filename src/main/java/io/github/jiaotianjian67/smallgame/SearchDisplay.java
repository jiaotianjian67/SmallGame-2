package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.*;
import static io.github.jiaotianjian67.smallgame.SearchRound.*;
import static io.github.jiaotianjian67.smallgame.Api.*;

final class SearchDisplay {
    final Room room;
    final SearchMatch match;
    final SearchRound round;
    final BlockPos center;
    final Effects field;
    final Map<UUID,Role> roles=new HashMap<>();
    final Map<UUID,Map<Integer,Display>> models=new HashMap<>();
    final Map<Integer,Cell> occupied=new HashMap<>();
    final Map<Integer,SearchCamera> cameras=new HashMap<>();
    final Set<Integer> pins=new HashSet<>();
    final Map<Integer,SearchCamera.Landing> landings=new HashMap<>();
    record Feedback(int until,String text){}
    final Map<Integer,Feedback> feedback=new HashMap<>();
    String pinNotice(UUID id){
        int i=match.index(id);
        if(i<0||!round.hiding(i))return "";
        var cam=cameras.get(i);
        if(cam!=null&&cam.held()>0)return cam.progress();
        var message=feedback.get(i);
        return message!=null&&round.tick<message.until()?message.text():"";
    }
    boolean flying(UUID id){
        var camera=cameras.get(match.index(id));
        return camera!=null&&camera.flying;
    }
    Foot anchor(UUID id){
        var cell=occupied.get(match.index(id));
        return cell==null?null:new Foot(cell.x()+.5,cell.y(),cell.z()+.5,true);
    }
    boolean inside(double x,double y,double z){
        return SearchCamera.inside(x-center.getX()-.5,y-center.getY(),z-center.getZ()-.5,match.town.edge);
    }
    void pin(ServerPlayer p){
        int i=match.index(p.getUUID());
        if(match.freeLook&&round.hiding(i)&&player(i)==p&&!cameras.containsKey(i)&&p.level()==world
            &&!p.isSpectator()&&p.containerMenu==p.inventoryMenu)pins.add(i);
    }
    final Set<Integer> clicks=new LinkedHashSet<>();
    final Map<Integer,BlockPos> picks=new LinkedHashMap<>();
    final Map<Integer,Integer> uses=new LinkedHashMap<>();
    final ServerLevel world;
    SearchDisplay(Room r,Effects field){
        room=r;match=r.game.search;round=match.round;world=r.matchLevel;
        center=r.mapOrigin();
        this.field=field;
    }
    ServerPlayer player(int i){
        UUID id=match.ids.get(i);
        return room.members.containsKey(id)&&!room.offline.containsKey(id)?world.getServer().getPlayerList().getPlayer(id):null;
    }
    boolean locked(UUID id){
        Role role=roles.get(id);
        return role==Role.WAIT||role==Role.WATCH;
    }
    void input(ServerPlayer p,boolean attack){
        int i=match.index(p.getUUID());
        if(i<0||p.level()!=world||p.isSpectator()||p.containerMenu!=p.inventoryMenu||locked(p.getUUID()))return;
        if(attack&&p.getInventory().getSelectedSlot()==0)clicks.add(i);
        else if(!attack)uses.putIfAbsent(i,p.getInventory().getSelectedSlot());
    }
    static boolean usesItem(Shape s){
        return switch(s.block()){
            case "chest","trapped_chest","ender_chest","shulker_box"->true;
            default->false;
        };
    }
    static BlockState block(Shape s){
        var state=BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(s.block())).defaultBlockState();
        if(s.facing().isEmpty())return state;
        if(s.block().equals("spruce_log"))return state.setValue(BlockStateProperties.AXIS,Direction.Axis.valueOf(s.facing().toUpperCase(Locale.ROOT)));
        var dir=Direction.valueOf(s.facing().toUpperCase(Locale.ROOT));
        return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)?state.setValue(BlockStateProperties.HORIZONTAL_FACING,dir):
            state.setValue(BlockStateProperties.FACING,dir);
    }
    BlockPos pos(Cell cell){return center.offset(cell.x(),cell.y(),cell.z());}
    Vec3 corner(int i,boolean echo){
        Seat seat=round.seats[i];
        Cell c=echo?seat.echo.cell():seat.fixed;
        return c==null?player(i).position().add(-.5,0,-.5):Vec3.atLowerCornerOf(pos(c));
    }
    record Attempt(int seat,ServerPlayer player,int target,boolean decoy,double distance){}
    Attempt aim(int i,ServerPlayer p){
        Vec3 eye=p.getEyePosition(),end=eye.add(p.getLookAngle().scale(3));
        var collision=world.clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        double best=eye.distanceTo(collision.getLocation());
        int target=-1;
        boolean decoy=false;
        for(int j=0;j<round.seats.length;j++){
            if(!round.hiding(j)||player(j)==null)continue;
            for(int pass=0;pass<2;pass++){
                if(pass==1&&round.seats[j].echo==null)continue;
                Vec3 v=corner(j,pass==1);
                var box=new AABB(v,v.add(1,1,1));
                var hit=box.clip(eye,end);
                if(hit.isEmpty()&&!box.contains(eye))continue;
                double distance=box.contains(eye)?0:eye.distanceTo(hit.get());
                if(distance>best+1e-7||target>=0&&distance>=best)continue;
                best=distance;target=j;decoy=pass==1;
            }
        }
        if(target<0&&collision.getType()==HitResult.Type.MISS)return null;
        return new Attempt(i,p,target,decoy,best);
    }
    void inspect(Attempt action){
        int i=action.seat,target=action.target;
        var p=action.player;
        Hit result=round.inspect(i,target,action.decoy,action.distance,true);
        if(result==Hit.FOUND){
            release(target);
            if(round.infection)for(int j=0;j<round.seats.length;j++)
                if(round.hiding(j)&&player(j)!=null)note(player(j),"队友已转队，请换位");
        }
        if(result!=Hit.REJECT&&round.scored){
            var seat=round.seats[i];
            note(p,(result==Hit.FOUND?"捕捉 +5":"误查 −2")+" · 总分 "+seat.points+" · 冷却 "+(seat.nextCheck-round.tick)+" 刻");
        }else if(result!=Hit.REJECT)note(p,result==Hit.FOUND?"发现目标":"误查 · 能量 "+round.seats[i].energy);
    }
    void note(ServerPlayer p,String text){p.connection.send(new ClientboundSetActionBarTextPacket(Component.literal(text)));}
    void ring(ServerPlayer p){
        var at=corner(match.index(p.getUUID()),false).add(.5,0,.5);
        for(int j=0;j<round.seats.length;j++)if(round.seeking(j)&&player(j)!=null)
            player(j).connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_CHIME,SoundSource.PLAYERS,
                at.x,at.y,at.z,1,1,round.tick));
    }
    boolean clear(Cell c,ServerPlayer p){
        BlockPos b=pos(c);
        return match.town.roads.contains(new Pos(c.x(),0,c.z()))&&world.getBlockState(b).isAir()
            &&world.getBlockState(b.below()).isCollisionShapeFullBlock(world,b.below())
            &&world.getEntities(p,new AABB(b)).isEmpty();
    }
    boolean pick(ServerPlayer p,BlockPos requested){
        int i=match.index(p.getUUID());
        if(!round.hiding(i)||p.level()!=world||p.isSpectator()||p.containerMenu!=p.inventoryMenu)return false;
        picks.putIfAbsent(i,requested.immutable());
        return true;
    }
    void copy(int i,ServerPlayer p,BlockPos requested){
        Vec3 eye=p.getEyePosition();
        var ray=world.clip(new ClipContext(eye,eye.add(p.getLookAngle().scale(4.5)),
            ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        if(match.extendedShapes){
            // Decor appears on an existing obstacle. Use the same whole-cell hit domain as the server.
            var end=eye.add(p.getLookAngle().scale(4.5));
            double nearest=ray.getType()==HitResult.Type.MISS?4.500001:eye.distanceTo(ray.getLocation())+1.e-6;
            for(var e:match.decor.entrySet()){
                var key=e.getKey();
                var at=center.offset(key.x(),key.y(),key.z());
                var hit=new AABB(at).clip(eye,end);
                if(hit.isEmpty()||eye.distanceTo(hit.get())>=nearest)continue;
                var original=room.game.board().cells().get(key);
                if(!BuiltInRegistries.BLOCK.getKey(world.getBlockState(at).getBlock()).toString().equals(original))continue;
                nearest=eye.distanceTo(hit.get());
                ray=new BlockHitResult(hit.get(),Direction.UP,at,false);
            }
        }
        if(ray.getType()!=HitResult.Type.BLOCK){note(p,"请瞄准 4.5 格内的方块");return;}
        var hit=ray.getBlockPos();
        if(requested!=null&&!requested.equals(hit)){note(p,"目标被遮挡或准星已移开");return;}
        var b=hit.subtract(center);
        Pos local=new Pos(b.getX(),b.getY(),b.getZ());
        Shape source=null;
        var state=world.getBlockState(hit);
        String original=room.game.board().cells().get(local);
        if(original!=null&&original.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString())){
            source=match.decor.get(local);
            if(source==null)for(var shape:match.pool)if(block(shape).equals(state)){source=shape;break;}
        }
        if(!round.copy(i,source)){note(p,round.copyError(i,source));return;}
        p.connection.send(new ClientboundSetActionBarTextPacket(Component.literal("已复制 ")
            .append(block(source).getBlock().getName()).append(round.tick<700?" · 躲藏阶段不限次数":" · 剩余 0 次")));
    }
    void use(int i,ServerPlayer p){
        int slot=p.getInventory().getSelectedSlot();
        if(round.extra&&(round.hiding(i)&&(slot==4||slot==5)||round.seeking(i)&&(slot==3||slot==4))){
            String direction=null;
            if(round.seeking(i)&&slot==4){
                double best=Double.POSITIVE_INFINITY;
                for(int j=0;j<round.seats.length;j++)if(round.hiding(j)&&player(j)!=null){
                    Vec3 delta=corner(j,false).add(.5,0,.5).subtract(p.position());
                    if(delta.horizontalDistanceSqr()<best){
                        best=delta.horizontalDistanceSqr();
                        direction=SearchRound.bearing(delta.x,delta.z);
                    }
                }
            }
            boolean ok=round.activate(i,slot,direction!=null);
            if(ok&&round.hiding(i)&&slot==5)smoke.put(i,p.position());
            note(p,ok?(direction==null?"已使用":("最近目标 · "+direction))+" · 剩余 0":"已用完或当前不可用");
            return;
        }
        if(round.hiding(i)){
            if(slot==0){
                copy(i,p,null);
            }else if(slot==1){
                var b=p.blockPosition().relative(p.getDirection()).subtract(center);
                Cell c=new Cell(b.getX(),1,b.getZ());
                if(p.onGround()&&b.getY()==1)round.decoy(i,c,clear(c,p));
            }else if(slot==2)round.boost(i);
            else if(slot==3&&round.ring(i))ring(p);
        }else if(round.seeking(i)&&(slot==1||slot==2)){
            double nearest=Double.POSITIVE_INFINITY;
            for(int j=0;j<round.seats.length;j++)if(round.hiding(j)&&player(j)!=null)
                nearest=Math.min(nearest,p.distanceToSqr(corner(j,false).add(.5,0,.5)));
            int band=round.probe(i,slot==2,nearest);
            if(band>=0)note(p,slot==2?(band==1?"8 格内有目标":"8 格内无目标"):List.of("8 格内","8–16 格","16 格外").get(band));
        }
    }
    void release(int i){
        Cell old=occupied.get(i);
        pins.remove(i);landings.remove(i);feedback.remove(i);
        if(old==null){cameras.remove(i);return;}
        if(!field.support(new Pos(old.x(),1,old.z()),false))
            throw new IllegalStateException("固定支撑未能撤除");
        occupied.remove(i);
        round.seats[i].fixed=null;
        var camera=cameras.remove(i);
        var owner=player(i);
        if(camera!=null&&owner!=null&&!owner.hasDisconnected()){
            if(owner.getCamera()!=owner)owner.setCamera(owner);
            var base=pos(old);
            var feet=Vec3.atBottomCenterOf(base);
            if(!Arenas.safe(world,base.below())||
                    !world.noCollision(owner,owner.getBoundingBox().move(feet.subtract(owner.position()))))
                feet=Vec3.atBottomCenterOf(base.above());
            Arenas.teleport(owner,world,feet.x,feet.y,feet.z,owner.getYRot(),owner.getXRot());
            owner.setGameMode(GameType.ADVENTURE);
        }
        var box=new AABB(pos(old).above());
        for(int j=0;j<round.seats.length;j++){
            var p=player(j);
            if(p!=null&&p.getBoundingBox().intersects(box))p.resetFallDistance();
        }
    }
    void cameraPose(int i,ServerPlayer p){
        var seat=round.seats[i];
        boolean down=p.getLastClientInput().shift();
        boolean press=Wire.pinKey(p)?pins.remove(i):down&&!seat.sneaking;
        seat.sneaking=down;
        var camera=cameras.get(i);
        if(camera==null){
            if(p.level()!=world||p.isSpectator()||p.containerMenu!=p.inventoryMenu){
                landings.remove(i);return;
            }
            var b=p.blockPosition().subtract(center);
            boolean landed=p.onGround()&&b.getY()==1;
            var landing=landings.get(i);
            if(landing!=null){
                press=landing.consume(press,landed);
                if(landing.done())landings.remove(i);
            }
            if(!press||!landed)return;
            var c=new Cell(b.getX(),1,b.getZ());
            var top=Vec3.atBottomCenterOf(pos(c).above());
            if(!round.free(c)||!clear(c,p)||
                !world.noCollision(p,p.getBoundingBox().expandTowards(top.subtract(p.position())))||
                !field.support(new Pos(c.x(),1,c.z()),true)){
                note(p,"固定位置需要空位和完整支撑");return;
            }
            feedback.remove(i);
            occupied.put(i,c);seat.fixed=c;
            cameras.put(i,new SearchCamera(down));
            p.setGameMode(GameType.SPECTATOR);
            if(!p.isSpectator()){release(i);return;}
            Arenas.teleport(p,world,top.x,top.y,top.z,p.getYRot(),p.getXRot());
            feedback.put(i,new Feedback(round.tick+40,"自由观察 · 再按 Shift 返回 · 持续 5 秒解除固定"));
            return;
        }
        if(p.getCamera()!=p)p.setCamera(p);
        int previous=camera.held();
        if(camera.update(down)){
            release(i);
            landings.put(i,new SearchCamera.Landing());
            feedback.put(i,new Feedback(round.tick+30,"§a100% · 已解除固定"));
            return;
        }
        if(!down&&previous>0)feedback.put(i,new Feedback(round.tick+20,"§e已取消解除 · 保持固定"));
        var feet=Vec3.atBottomCenterOf(pos(seat.fixed).above());
        if(p.level()!=world||!inside(p.getX(),p.getY(),p.getZ()))camera.flying=false;
        if(!camera.flying){
            if(p.level()!=world||p.isSpectator()||p.position().distanceToSqr(feet)>.001)
                Arenas.teleport(p,world,feet.x,feet.y,feet.z,p.getYRot(),p.getXRot());
            if(p.isSpectator())p.setGameMode(GameType.ADVENTURE);
        }
    }
    void pose(int i,ServerPlayer p){
        if(match.freeLook){
            cameraPose(i,p);
            if(!round.seats[i].muted&&round.scheduled(i,true))note(p,"3 秒后自动响铃");
            if(round.autoBell(i))ring(p);
            return;
        }
        Seat s=round.seats[i];
        Cell old=s.fixed;
        BlockPos b=p.blockPosition().subtract(center);
        Cell c=new Cell(b.getX(),1,b.getZ());
        boolean moved=old!=null&&p.distanceToSqr(Vec3.atBottomCenterOf(pos(old).above()))>.001;
        boolean legal=p.isShiftKeyDown()&&!s.sneaking&&old==null&&b.getY()==1&&p.onGround()&&clear(c,p)
            &&world.noCollision(p,p.getBoundingBox().expandTowards(Vec3.atBottomCenterOf(pos(c)).subtract(p.position())).expandTowards(0,1,0));
        round.pose(i,p.isShiftKeyDown(),moved,c,legal);
        if(old!=null&&s.fixed==null)release(i);
        if(old==null&&s.fixed!=null){
            var above=pos(c).above();
            Arenas.teleport(p,world,above.getX()+.5,above.getY(),above.getZ()+.5,p.getYRot(),p.getXRot());
            if(field.support(new Pos(c.x(),1,c.z()),true))occupied.put(i,c);
            else s.fixed=null;
        }
        if(!s.muted&&round.scheduled(i,true))note(p,"3 秒后自动响铃");
        if(round.autoBell(i))ring(p);
    }
    void transition(int i,ServerPlayer p){
        Role role=round.seats[i].role;
        Role prev=roles.put(p.getUUID(),role);
        if(prev==null){
            for(var e:match.decor.entrySet()){
                var q=e.getKey();
                p.connection.send(new ClientboundBlockUpdatePacket(center.offset(q.x(),q.y(),q.z()),block(e.getValue())));
            }
        }
        if(prev!=role){
            if(role==Role.HIDE||role==Role.WAIT)for(int j=0;j<round.seats.length;j++){
                var viewer=player(j);
                if(viewer!=null&&viewer!=p)viewer.connection.send(new ClientboundRemoveEntitiesPacket(p.getId()));
            }
            if(role==Role.HIDE)note(p,"中键或第一格右键复制 · "+(match.freeLook&&Wire.pinKey(p)?"Caps Lock":"Shift")+" 固定");
            if(role==Role.WAIT){
                Arenas.teleport(p,world,center.getX()+.5,center.getY()+7,center.getZ()-39.5,180,0);
                note(p,"等待放行");
            }else if(role==Role.SEEK){
                var q=match.town.spawns.get(i);
                Arenas.teleport(p,world,center.getX()+q.x()+.5,center.getY()+1,center.getZ()+q.z()+.5,0,0);
            }else if(role==Role.WATCH)p.setGameMode(GameType.SPECTATOR);
        }
        if(role==Role.WATCH&&!room.spectators.containsKey(p.getUUID()))for(int j=0;j<round.seats.length;j++)if(round.seeking(j)&&player(j)!=null){
            if(p.getCamera()!=player(j))p.setCamera(player(j));
            break;
        }
    }
    void render(int i,ServerPlayer viewer){
        var slots=models.computeIfAbsent(viewer.getUUID(),k->new HashMap<>());
        var keep=new HashSet<Integer>();
        for(int j=0;j<round.seats.length;j++){
            var v=i<0?round.publicView(j):round.view(i,j);
            if(v==null||player(j)==null)continue;
            for(int pass=0;pass<2;pass++){
                Echo echo=round.seats[j].echo;
                if(pass==1&&echo==null)continue;
                int key=j+16*pass;
                keep.add(key);
                Shape shape=pass==0?v.shape():echo.shape();
                Vec3 at=corner(j,pass==1);
                var e=slots.get(key);
                boolean item=usesItem(shape);
                if(item)at=at.add(.5,.5,.5);
                if(e!=null&&item!=(e instanceof Display.ItemDisplay)){
                    viewer.connection.send(new ClientboundRemoveEntitiesPacket(e.getId()));
                    e=null;
                }
                if(e==null){
                    e=item?Objects.requireNonNull(EntityType.ITEM_DISPLAY.create(world,EntitySpawnReason.COMMAND)):
                        Objects.requireNonNull(EntityType.BLOCK_DISPLAY.create(world,EntitySpawnReason.COMMAND));
                    e.snapTo(at.x,at.y,at.z,0,0);
                    e.setPosRotInterpolationDuration(2);
                    slots.put(key,e);
                    viewer.connection.send(new ClientboundAddEntityPacket(e.getId(),e.getUUID(),at.x,at.y,at.z,0,0,e.getType(),0,Vec3.ZERO,0));
                }
                if(!e.position().equals(at)){
                    e.snapTo(at.x,at.y,at.z,e.getYRot(),0);
                    viewer.connection.send(ClientboundEntityPositionSyncPacket.of(e));
                }
                if(e instanceof Display.ItemDisplay model){
                    var type=block(shape).getBlock().asItem();
                    if(!model.getItemStack().is(type)){
                        model.setItemStack(new net.minecraft.world.item.ItemStack(type));
                        model.setItemTransform(net.minecraft.world.item.ItemDisplayContext.NONE);
                    }
                    float yaw=switch(shape.facing()){case "west"->90;case "north"->180;case "east"->-90;default->0;};
                    if(e.getYRot()!=yaw){
                        e.setYRot(yaw);
                        viewer.connection.send(ClientboundEntityPositionSyncPacket.of(e));
                    }
                }else ((Display.BlockDisplay)e).setBlockState(block(shape));
                e.setGlowingTag(i!=j&&v.marked()&&pass==0);
                var data=e.getEntityData().packDirty();
                if(data!=null)viewer.connection.send(new ClientboundSetEntityDataPacket(e.getId(),data));
            }
        }
        slots.entrySet().removeIf(entry->{
            if(keep.contains(entry.getKey()))return false;
            viewer.connection.send(new ClientboundRemoveEntitiesPacket(entry.getValue().getId()));
            return true;
        });
    }
    private final Map<Integer,Vec3> smoke=new HashMap<>();
    private void clouds(){
        smoke.entrySet().removeIf(entry->{
            int i=entry.getKey();
            int left=round.seats[i].smokeUntil-round.tick;
            if(left<=0||!round.hiding(i)||player(i)==null)return true;
            if(left%5==0){
                var at=entry.getValue();
                for(int j=0;j<round.seats.length;j++){
                    var viewer=player(j);
                    if(viewer==null||viewer.level()!=world||viewer.distanceToSqr(at)>16*16||round.seats[j].role==Role.WAIT)continue;
                    world.sendParticles(viewer,net.minecraft.core.particles.ParticleTypes.SMOKE,false,false,
                        at.x,at.y+1,at.z,12,1,.35,1,.01);
                }
            }
            return false;
        });
    }
    void tick(){
        for(int i=0;i<round.seats.length;i++){
            var p=player(i);
            if(p==null){release(i);continue;}
            transition(i,p);
            if(round.hiding(i))pose(i,p);
        }
        pins.clear();
        for(var entry:picks.entrySet()){
            int i=entry.getKey();
            var p=player(i);
            if(p!=null&&round.hiding(i)&&p.level()==world&&!p.isSpectator()&&p.containerMenu==p.inventoryMenu)
                copy(i,p,entry.getValue());
        }
        for(int i:uses.keySet()){
            var p=player(i);
            if(p!=null&&!picks.containsKey(i)&&p.level()==world&&!p.isSpectator()&&p.containerMenu==p.inventoryMenu
                &&p.getInventory().getSelectedSlot()==uses.get(i))use(i,p);
        }
        picks.clear();
        // Resolve every ray before removing a disguise. Two seekers can hit the same target.
        var attempts=new ArrayList<Attempt>();
        for(int i:clicks)if(!uses.containsKey(i)&&player(i)!=null&&round.seeking(i)){
            var p=player(i);
            if(p.getInventory().getSelectedSlot()!=0||p.isSpectator()||p.level()!=world||p.containerMenu!=p.inventoryMenu)continue;
            var attempt=aim(i,p);
            if(attempt==null)continue;
            if(round.scored)attempts.add(attempt);else inspect(attempt);
        }
        attempts.forEach(this::inspect);
        if(!smoke.isEmpty())clouds();
        uses.clear();clicks.clear();
        if(round.tick==5500){
            var positions=new StringJoiner("、");
            for(int j=0;j<round.seats.length;j++)if(round.hiding(j)&&player(j)!=null){
                var pos=BlockPos.containing(corner(j,false).add(.5,0,.5)).subtract(center);
                positions.add(room.members.get(match.ids.get(j))+" ("+pos.getX()+", "+pos.getZ()+")");
            }
            match.reveal=positions.toString();
        }
        for(int i=0;i<round.seats.length;i++)if(player(i)!=null){
            transition(i,player(i));
            render(i,player(i));
        }
        for(var id:room.guests){
            var p=world.getServer().getPlayerList().getPlayer(id);
            if(p==null||p.level()!=world||p.isChangingDimension()||!p.connection.hasClientLoaded())continue;
            if(!models.containsKey(id))for(var e:match.decor.entrySet()){
                var q=e.getKey();
                p.connection.send(new ClientboundBlockUpdatePacket(center.offset(q.x(),q.y(),q.z()),block(e.getValue())));
            }
            render(-1,p);
        }
    }
    void detach(ServerPlayer p){
        var id=p.getUUID();
        int i=match.index(id);
        if(i>=0&&!room.guests.contains(id)){
            release(i);
            smoke.remove(i);
            roles.remove(id);
            uses.remove(i);clicks.remove(i);picks.remove(i);
        }
        var slots=models.remove(id);
        if(slots!=null&&!slots.isEmpty())p.connection.send(new ClientboundRemoveEntitiesPacket(slots.values().stream().mapToInt(Entity::getId).toArray()));
        if(p.hasDisconnected())return;
        if(p.getCamera()!=p)p.setCamera(p);
        for(var q:match.decor.keySet())p.connection.send(new ClientboundBlockUpdatePacket(world,center.offset(q.x(),q.y(),q.z())));
    }
    void close(){
        for(int i=0;i<round.seats.length;i++)if(player(i)!=null)detach(player(i));
        for(int i:List.copyOf(occupied.keySet()))release(i);
    }
}

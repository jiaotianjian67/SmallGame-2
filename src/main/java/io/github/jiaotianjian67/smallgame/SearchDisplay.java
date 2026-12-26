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

    final Map<Integer,SearchCamera.Landing> landings=new HashMap<>();
    record Feedback(int until,String text){}
    final Map<Integer,Feedback> feedback=new HashMap<>();
    String pinNotice(UUID id){
        int i=match.index(id);
        if(i<0)return "";
        if(round.seeking(i)){
            var msg=feedback.get(i);
            return msg!=null&&round.tick<msg.until()?msg.text():round.seats[i].hunterHud(round.tick,round.extra);
        }
        if(!round.hiding(i))return "";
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
        if(room.copy!=null)return Double.isFinite(x)&&Double.isFinite(y)&&Double.isFinite(z)
            &&room.copy.allowsFoot(BlockPos.containing(x,y,z).subtract(center).below());
        return SearchCamera.inside(x-center.getX()-.5,y-center.getY(),z-center.getZ()-.5,match.town.edge);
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
    boolean waiting(UUID id){return roles.get(id)==Role.WAIT;}
    boolean locked(UUID id){
        Role role=roles.get(id);
        return role==Role.WAIT||role==Role.WATCH;
    }
    void input(ServerPlayer p,boolean attack){
        int i=match.index(p.getUUID());
        if(i<0||p.level()!=world||p.isSpectator()&&(attack||!flying(p.getUUID()))||p.containerMenu!=p.inventoryMenu||locked(p.getUUID()))return;
        if(attack&&p.getInventory().getSelectedSlot()==0)clicks.add(i);
        else if(!attack)uses.putIfAbsent(i,p.getInventory().getSelectedSlot());
    }
    static boolean usesItem(Shape s){
        if(s.appearance()!=null)return s.appearance().getRenderShape()!=net.minecraft.world.level.block.RenderShape.MODEL;
        return switch(s.block()){
            case "chest","trapped_chest","ender_chest","shulker_box"->true;
            default->false;
        };
    }
    static BlockState block(Shape s){
        if(s.appearance()!=null)return s.appearance();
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
                if(pass==0&&round.seats[j].fixed==null)box=box.inflate(.16,0,.16).expandTowards(0,.8,0);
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
        // 斧头是快捷栏投影，真实手持物未必有斧头的 1.0 攻速属性。
        var seatState=round.seats[i];
        float strength=Math.min(1f,(round.tick-seatState.lastSwing+.5f)/20f);
        seatState.lastSwing=round.tick;
        boolean critical=p.fallDistance>0&&!p.onGround()&&!p.isSprinting()&&!p.onClimbable()&&!p.isInWater()
            &&!p.isPassenger()&&!p.hasEffect(net.minecraft.world.effect.MobEffects.BLINDNESS);
        p.resetAttackStrengthTicker();
        Vec3 impact=target>=0&&!action.decoy&&round.hiding(target)&&player(target)!=null
            ?corner(target,false).add(.5,.55,.5):null;
        Hit result=round.strike(i,target,action.decoy,action.distance,strength,critical);
        if(impact!=null&&(result==Hit.DAMAGED||result==Hit.FOUND)){
            world.sendParticles(p,new net.minecraft.core.particles.DustParticleOptions(0xff2525,1.3f),true,true,
                impact.x,impact.y,impact.z,18,.42,.36,.42,0);
            world.sendParticles(p,net.minecraft.core.particles.ParticleTypes.DAMAGE_INDICATOR,true,true,
                impact.x,impact.y+.5,impact.z,4,.2,.12,.2,.05);
        }
        if(result==Hit.DAMAGED){
            int hp=(int)Math.ceil(round.seats[target].health);
            note(p,"命中 · 剩余 "+hp+" / 20");
            var victim=player(target);
            if(victim!=null){
                if(round.seats[target].fixed!=null)release(target);
                victim.knockback(p.isSprinting()?.8:.4,p.getX()-victim.getX(),p.getZ()-victim.getZ());
                victim.hurtMarked=true;
                victim.connection.send(new ClientboundDamageEventPacket(victim,victim.damageSources().playerAttack(p)));
                victim.connection.send(new ClientboundHurtAnimationPacket(victim));
                hearts(victim,round.seats[target].health);note(victim,"受到攻击 · 生命 "+hp+" / 20");}
            return;
        }
        if(result==Hit.FOUND){
            release(target);
            if(round.infection)for(int j=0;j<round.seats.length;j++)
                if(round.hiding(j)&&player(j)!=null)note(player(j),"队友已转队，请换位");
        }
        if(result!=Hit.REJECT&&round.scored){
            var seat=round.seats[i];
            note(p,(result==Hit.FOUND?"捕捉 +5":"误查 · 不扣分")+" · 总分 "+seat.points+" · 冷却 "+(seat.nextCheck-round.tick)+" 刻");
        }else if(result!=Hit.REJECT)note(p,result==Hit.FOUND?"发现目标":"误查 · 能量 "+round.seats[i].energy);
    }
    void note(ServerPlayer p,String text){
        int i=match.index(p.getUUID());
        if(i>=0&&round.seeking(i))feedback.put(i,new Feedback(round.tick+24,text));
        p.connection.send(new ClientboundSetActionBarTextPacket(Component.literal(text)));}
    void ring(ServerPlayer p){
        var at=corner(match.index(p.getUUID()),false).add(.5,0,.5);
        for(int j=0;j<round.seats.length;j++)if(round.seeking(j)&&player(j)!=null)
            player(j).connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_CHIME,SoundSource.PLAYERS,
                at.x,at.y,at.z,1,1,round.tick));
    }
    boolean clear(Cell c,ServerPlayer p){
        BlockPos b=pos(c);
        return (room.copy!=null?room.copy.allowsFoot(b.subtract(center).below())
            &&room.copy.blocks().get(b.subtract(center).below())==world.getBlockState(b.below())
            &&world.getBlockState(b.above()).isAir():match.town.roads.contains(new Pos(c.x(),0,c.z())))&&world.getBlockState(b).isAir()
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
        if(room.copy!=null?room.copy.blocks().get(b)==state&&room.copy.allowsFoot(b):
            original!=null&&original.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString())){
            source=match.decor.get(local);
            if(source==null)for(var shape:match.pool)if(block(shape).equals(state)){source=shape;break;}
            if(source==null&&room.copy!=null&&!state.isAir()&&!state.is(net.minecraft.world.level.block.Blocks.BARRIER)
                &&(state.getRenderShape()==net.minecraft.world.level.block.RenderShape.MODEL||state.getBlock().asItem()!=net.minecraft.world.item.Items.AIR)){
                String facing=state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)?state.getValue(BlockStateProperties.HORIZONTAL_FACING).getName():"";
                source=new Shape(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(),facing,state);
            }
        }
        if(!round.copy(i,source)){note(p,round.copyError(i,source));return;}
        p.connection.send(new ClientboundSetActionBarTextPacket(Component.literal("已复制 ")
            .append(block(source).getBlock().getName()).append(round.tick<RELEASE?" · 躲藏阶段不限次数":" · 剩余 0 次")));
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
            if(ok&&round.hiding(i)&&slot==5)smoke.put(i,corner(i,false).add(.5,0,.5));
            if(round.seeking(i)){
                if(ok)note(p,direction==null?"冲刺已启用":"最近目标 · "+direction);
                else if(slot==4&&direction==null)note(p,"暂时没有目标");
                return;
            }
            note(p,ok?(direction==null?"已使用":("最近目标 · "+direction))+" · 剩余 0":"已用完或当前不可用");
            return;
        }
        if(round.hiding(i)){
            if(slot==0){
                if(occupied.containsKey(i))note(p,"解除固定后才能复制");else copy(i,p,null);
            }else if(slot==1){
                var fixed=occupied.get(i);
                var b=(fixed==null?p.blockPosition():pos(fixed)).relative(p.getDirection()).subtract(center);
                Cell c=new Cell(b.getX(),b.getY(),b.getZ());
                if((fixed!=null||p.onGround())&&(room.copy!=null||b.getY()==1)&&round.decoy(i,c,clear(c,p)))note(p,"已放置诱饵");
                else note(p,"无法放置诱饵 · 检查本体前方空位、阶段和次数");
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
        landings.remove(i);feedback.remove(i);
        if(old==null){cameras.remove(i);return;}
        if(!field.support(new Pos(old.x(),old.y(),old.z()),false))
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
        boolean eye=uses.getOrDefault(i,-1)==7&&p.getInventory().getSelectedSlot()==7;
        boolean press=down&&!seat.sneaking||eye;
        seat.sneaking=down;
        var camera=cameras.get(i);
        if(camera==null){
            if(p.level()!=world||p.isSpectator()||p.containerMenu!=p.inventoryMenu){
                landings.remove(i);return;
            }
            var b=p.blockPosition().subtract(center);
            boolean landed=p.onGround()&&(room.copy!=null||b.getY()==1);
            var landing=landings.get(i);
            if(landing!=null){
                press=landing.consume(press,landed);
                if(landing.done())landings.remove(i);
            }
            if(!press||!landed)return;
            var c=new Cell(b.getX(),b.getY(),b.getZ());
            var top=Vec3.atBottomCenterOf(pos(c).above());
            if(!round.free(c)||!clear(c,p)||
                !world.noCollision(p,p.getBoundingBox().expandTowards(top.subtract(p.position())))||
                !field.support(new Pos(c.x(),c.y(),c.z()),true)){
                note(p,"固定位置需要空位和完整支撑");return;
            }
            feedback.remove(i);
            occupied.put(i,c);seat.fixed=c;
            cameras.put(i,new SearchCamera(down));
            p.setGameMode(GameType.SPECTATOR);
            if(!p.isSpectator()){release(i);return;}
            FollowRail.controls(p);
            Arenas.teleport(p,world,top.x,top.y,top.z,p.getYRot(),p.getXRot());
            feedback.put(i,new Feedback(round.tick+40,"自由观察 · 再按 Shift 返回 · 持续 3 秒解除固定"));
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
        if(eye&&!down&&previous==0)camera.flying=true;
        if(!down&&previous>0)feedback.put(i,new Feedback(round.tick+20,camera.flying?"§a自由观察":"§e保持固定 · 再按 Shift 自由观察"));
        var feet=Vec3.atBottomCenterOf(pos(seat.fixed).above());
        if(p.level()!=world||!inside(p.getX(),p.getY(),p.getZ()))camera.flying=false;
        if(camera.flying&&!p.isSpectator()){
            p.setGameMode(GameType.SPECTATOR);
            if(p.isSpectator())FollowRail.controls(p);else camera.flying=false;
        }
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
        Cell c=new Cell(b.getX(),b.getY(),b.getZ());
        boolean moved=old!=null&&p.distanceToSqr(Vec3.atBottomCenterOf(pos(old).above()))>.001;
        boolean legal=p.isShiftKeyDown()&&!s.sneaking&&old==null&&(room.copy!=null||b.getY()==1)&&p.onGround()&&clear(c,p)
            &&world.noCollision(p,p.getBoundingBox().expandTowards(Vec3.atBottomCenterOf(pos(c)).subtract(p.position())).expandTowards(0,1,0));
        round.pose(i,p.isShiftKeyDown(),moved,c,legal);
        if(old!=null&&s.fixed==null)release(i);
        if(old==null&&s.fixed!=null){
            var above=pos(c).above();
            Arenas.teleport(p,world,above.getX()+.5,above.getY(),above.getZ()+.5,p.getYRot(),p.getXRot());
            if(field.support(new Pos(c.x(),c.y(),c.z()),true))occupied.put(i,c);
            else s.fixed=null;
        }
        if(!s.muted&&round.scheduled(i,true))note(p,"3 秒后自动响铃");
        if(round.autoBell(i))ring(p);
    }
    private static void hearts(ServerPlayer p,float hp){
        var food=p.getFoodData();
        p.connection.send(new ClientboundSetHealthPacket(hp,food.getFoodLevel(),food.getSaturationLevel()));
    }
    private List<BlockPos> hunterPads;
    private BlockPos hunterPad(int i){
        if(hunterPads==null){
            var pads=new ArrayList<BlockPos>();
            var cells=room.copy.blocks();
            for(var e:cells.entrySet())if(e.getValue().is(net.minecraft.world.level.block.Blocks.BONE_BLOCK)
                &&!cells.containsKey(e.getKey().above())&&!cells.containsKey(e.getKey().above(2))&&room.copy.allowsFoot(e.getKey()))
                pads.add(e.getKey());
            hunterPads=List.copyOf(pads);
        }
        return hunterPads.isEmpty()?room.copy.spectator():hunterPads.get(i%hunterPads.size());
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
            if(role==Role.HIDE||role==Role.WAIT||role==Role.SEEK&&prev!=Role.WAIT){
                boolean hide=role==Role.HIDE;
                p.connection.send(new ClientboundSetTitlesAnimationPacket(5,50,10));
                p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(hide?"复制方块并藏好，坚持到最后":"放行后找出并击败躲藏者")));
                p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(hide?"你是躲藏者":"你是捕捉者").withColor(hide?0x5599ff:0xff5555)));
            }
            if(role==Role.HIDE)hearts(p,round.seats[i].health);else if(prev==Role.HIDE)hearts(p,p.getHealth());
            if(role==Role.HIDE||role==Role.WAIT)for(int j=0;j<round.seats.length;j++){
                var viewer=player(j);
                if(viewer!=null&&viewer!=p)viewer.connection.send(new ClientboundRemoveEntitiesPacket(p.getId()));
            }
            if(role==Role.HIDE)note(p,"中键或第一格右键复制 · Shift 或第 8 格固定");
            if(role==Role.WAIT){
                if(room.copy!=null)moveTo(p,hunterPad(i));
                else Arenas.teleport(p,world,center.getX()+.5,center.getY()+7,center.getZ()-39.5,180,0);
                note(p,"等待放行");
            }else if(role==Role.SEEK){
                if(round.infection)for(int j=0;j<round.seats.length;j++)if(i!=j&&round.seeking(j)&&player(j)!=null){
                    var mate=player(j);
                    p.connection.send(new ClientboundRemoveEntitiesPacket(mate.getId()));
                    mate.connection.send(new ClientboundRemoveEntitiesPacket(p.getId()));
                }
                if(room.copy!=null&&prev==Role.WAIT)moveTo(p,hunterPad(i));else spawn(i,p);
            }else if(role==Role.WATCH)p.setGameMode(GameType.SPECTATOR);
        }
    }
    long revealUntil;
    private final Map<Integer,Vec3> finalPositions=new HashMap<>();
    void overview(long now){
        revealUntil=now+120;
        for(var e:round.finalHides.entrySet()){
            var cell=e.getValue().fixed();
            var p=player(e.getKey());
            if(cell!=null)finalPositions.put(e.getKey(),Vec3.atLowerCornerOf(pos(cell)));
            else if(p!=null)finalPositions.put(e.getKey(),p.position().add(-.5,0,-.5));
        }
        for(int i:List.copyOf(occupied.keySet()))release(i);
        var batch=new Visual[2*round.seats.length];
        for(var id:room.viewers()){
            var p=world.getServer().getPlayerList().getPlayer(id);
            if(p==null||p.level()!=world)continue;
            var view=room.spectators.remove(id);
            if(view!=null)view.detach(p);
            p.closeContainer();p.setCamera(p);p.setGameMode(GameType.SPECTATOR);
            p.setDeltaMovement(Vec3.ZERO);p.resetFallDistance();
            RoleRuntime.title(p,"§b全图观战",finalPositions.isEmpty()?"所有躲藏者均已被找到":"金色高亮标记最后的藏点");
            render(-1,p,batch);
        }
    }
    // One snapshot per target per render pass. Visibility and glow remain viewer-specific.
    private record Visual(Vec3 at,BlockState state,boolean item,float yaw){}
    private Visual visual(int j,boolean echo,Shape shape,boolean finale){
        Vec3 at=finale?finalPositions.get(j):corner(j,echo);
        boolean item=usesItem(shape);
        float yaw=item?switch(shape.facing()){case "west"->90;case "north"->180;case "east"->-90;default->0;}:0;
        return new Visual(item?at.add(.5,.5,.5):at,block(shape),item,yaw);
    }
    private void render(int i,ServerPlayer viewer,Visual[] batch){
        var slots=models.computeIfAbsent(viewer.getUUID(),k->new HashMap<>());
        long visible=0;
        for(int j=0;j<round.seats.length;j++){
            boolean finale=revealUntil!=0;
            var v=finale?round.finalHides.get(j):i<0?round.publicView(j):round.view(i,j);
            if(finale&&!finalPositions.containsKey(j))continue;
            if(v==null||batch[j]==null&&player(j)==null)continue;
            for(int pass=0;pass<2;pass++){
                Echo echo=round.seats[j].echo;
                if(pass==1&&echo==null)continue;
                int key=j+round.seats.length*pass;
                visible|=1L<<key;
                var image=batch[key];
                if(image==null)batch[key]=image=visual(j,pass==1,pass==0?v.shape():echo.shape(),finale);
                var at=image.at;
                var e=slots.get(key);
                boolean item=image.item;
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
                if(!e.position().equals(at)||e.getYRot()!=image.yaw){
                    e.snapTo(at.x,at.y,at.z,image.yaw,0);
                    viewer.connection.send(ClientboundEntityPositionSyncPacket.of(e));
                }
                if(e instanceof Display.ItemDisplay model){
                    var type=image.state.getBlock().asItem();
                    if(!model.getItemStack().is(type)){
                        model.setItemStack(new net.minecraft.world.item.ItemStack(type));
                        model.setItemTransform(net.minecraft.world.item.ItemDisplayContext.NONE);
                    }
                }else ((Display.BlockDisplay)e).setBlockState(image.state);
                boolean hit=pass==0&&round.flashing(i,j);
                int glow=finale?0xffcc22:hit?0xff2525:-1;
                if(e.getGlowColorOverride()!=glow)e.setGlowColorOverride(glow);
                e.setGlowingTag(finale||hit||i!=j&&v.marked()&&pass==0);
                var data=e.getEntityData().packDirty();
                if(data!=null)viewer.connection.send(new ClientboundSetEntityDataPacket(e.getId(),data));
            }
        }
        long mask=visible;
        slots.entrySet().removeIf(entry->{
            if((mask&(1L<<entry.getKey()))!=0)return false;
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
    private void moveTo(ServerPlayer p,BlockPos floor){
        var q=center.offset(floor);
        Arenas.teleport(p,world,q.getX()+.5,q.getY()+1,q.getZ()+.5,0,0);
    }
    private void spawn(int i,ServerPlayer p){
        var q=room.copy==null?match.town.spawns.get(i):ArenaGeometry.spawn(room.game.board(),i,match.ids.size());
        moveTo(p,new BlockPos(q.x(),q.y(),q.z()));
    }
    private void announceRelease(ServerPlayer p,int seconds){
        if(seconds<0)return;
        p.connection.send(new ClientboundSetTitlesAnimationPacket(1,seconds==0?30:15,4));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(seconds==0?"":"猎人即将放行")));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal(seconds==0?"猎人已出动":Integer.toString(seconds))
            .withColor(seconds<=3?0xff5555:0xffcc55)));
    }
    private int lastCueTick=-1;
    void tick(){
        int cue=lastCueTick==round.tick?-1:round.releaseCue();
        lastCueTick=round.tick;
        for(int i=0;i<round.seats.length;i++){
            var p=player(i);
            if(p==null){release(i);continue;}
            transition(i,p);
            if(round.tick==SearchRound.RAGE&&(round.hiding(i)||round.seeking(i)||waiting(p.getUUID()))){
                p.connection.send(new ClientboundSetTitlesAnimationPacket(4,40,8));
                p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("最后 30 秒 · 道具冷却缩至 3 秒")));
                p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("狂暴时刻").withColor(0xff5522)));
            }
            if(room.copy!=null&&waiting(p.getUUID())){
                var wait=center.offset(hunterPad(i)).above();
                if(p.level()!=world||p.position().distanceToSqr(Vec3.atBottomCenterOf(wait))>.04)moveTo(p,hunterPad(i));
            }else if(room.copy!=null&&!cameras.containsKey(i)&&(round.hiding(i)||round.seeking(i))
                    &&(p.level()!=world||!inside(p.getX(),p.getY(),p.getZ())))spawn(i,p);
            if(round.hiding(i))pose(i,p);
        }

        for(var entry:picks.entrySet()){
            int i=entry.getKey();
            var p=player(i);
            if(p!=null&&round.hiding(i)&&p.level()==world&&!p.isSpectator()&&p.containerMenu==p.inventoryMenu)
                copy(i,p,entry.getValue());
        }
        for(int i:uses.keySet()){
            var p=player(i);
            if(p!=null&&!picks.containsKey(i)&&p.level()==world&&(!p.isSpectator()||flying(p.getUUID()))&&p.containerMenu==p.inventoryMenu
                &&p.getInventory().getSelectedSlot()==uses.get(i))use(i,p);
        }
        picks.clear();
        // Resolve every ray before removing a disguise. Two seekers can hit the same target.
        var attempts=new ArrayList<Attempt>();
        for(int i:clicks)if(!uses.containsKey(i)&&player(i)!=null&&round.seeking(i)){
            var p=player(i);
            if(p.getInventory().getSelectedSlot()!=0||p.isSpectator()||p.level()!=world||p.containerMenu!=p.inventoryMenu)continue;
            var attempt=aim(i,p);
            if(attempt==null){round.seats[i].lastSwing=round.tick;continue;}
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
        var batch=new Visual[2*round.seats.length];
        for(int i=0;i<round.seats.length;i++){
            var viewer=player(i);
            if(viewer==null)continue;
            transition(i,viewer);
            announceRelease(viewer,cue);
            render(i,viewer,batch);
        }
        for(var id:room.guests){
            var p=world.getServer().getPlayerList().getPlayer(id);
            if(p==null||p.level()!=world||p.isChangingDimension()||!p.connection.hasClientLoaded())continue;
            if(!models.containsKey(id))for(var e:match.decor.entrySet()){
                var q=e.getKey();
                p.connection.send(new ClientboundBlockUpdatePacket(center.offset(q.x(),q.y(),q.z()),block(e.getValue())));
            }
            announceRelease(p,cue);
            render(-1,p,batch);
        }
    }
    void detach(ServerPlayer p){
        var id=p.getUUID();
        int i=match.index(id);
        if(i>=0&&!room.guests.contains(id)){
            release(i);
            smoke.remove(i);
            if(roles.remove(id)==Role.HIDE&&!p.hasDisconnected())hearts(p,p.getHealth());
            uses.remove(i);clicks.remove(i);picks.remove(i);
        }
        var slots=models.remove(id);
        if(slots!=null&&!slots.isEmpty())p.connection.send(new ClientboundRemoveEntitiesPacket(slots.values().stream().mapToInt(Entity::getId).toArray()));
        if(p.hasDisconnected())return;
        if(p.getCamera()!=p)p.setCamera(p);
        for(var q:match.decor.keySet())p.connection.send(new ClientboundBlockUpdatePacket(world,center.offset(q.x(),q.y(),q.z())));
    }
    void close(){
        for(var id:List.copyOf(models.keySet())){
            var viewer=world.getServer().getPlayerList().getPlayer(id);
            if(viewer!=null&&!match.ids.contains(id))detach(viewer);
        }
        for(int i=0;i<round.seats.length;i++)if(player(i)!=null)detach(player(i));
        for(int i:List.copyOf(occupied.keySet()))release(i);
    }
}

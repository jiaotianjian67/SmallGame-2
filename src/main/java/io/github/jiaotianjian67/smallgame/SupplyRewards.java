package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import io.github.jiaotianjian67.smallgame.MatchStorage.Stack;
import io.github.jiaotianjian67.smallgame.Api.Pos;

/** Reward RNG and per-seat actions never consume the room's shared base stream. */
final class SupplyRewards {
    final SupplyRuntime run;
    final SupplyPlan plan;
    final Random rng;
    final Map<UUID,TreeMap<Long,Vec3>> history=new HashMap<>();
    final Map<UUID,Vec3> safe=new HashMap<>();
    final Map<UUID,Long> used=new HashMap<>();
    final Set<UUID> rescued=new HashSet<>(),claimed=new HashSet<>();
    record Prize(Vec3 point,List<Stack> items,long until,boolean center){}
    final List<Prize> prizes=new ArrayList<>();
    final int start,stop;
    long next;
    SupplyRewards(SupplyRuntime run){
        this.run=run;plan=run.room.game.supply;
        rng=new Random(run.room.game.supplySeed^0xBC1FA321L);
        start=plan.survival.duration()/8;stop=run.room.game.board().pillars()?0:plan.survival.duration()*7/8;
        next=start;
    }
    boolean valid(ServerPlayer p,Vec3 point,long now){
        if(point==null||p.level()!=run.room.matchLevel)return false;
        var b=BlockPos.containing(point.x,point.y-.01,point.z);
        if(!p.level().hasChunkAt(b)||!p.level().getBlockState(b).isCollisionShapeFullBlock(p.level(),b))return false;
        if(!p.level().noCollision(p,p.getBoundingBox().move(point.subtract(p.position()))))return false;
        var f=new Api.Foot(point.x-run.room.centerX(),point.y-160,point.z-run.room.shiftZ,true);
        return plan.survival.danger(now-run.room.start,f,run.room.game.board().islandBoundary()).isEmpty()
            &&f.y()-1>=plan.survival.bottom(now-run.room.start);
    }
    void warp(ServerPlayer p,Vec3 to){
        Arenas.teleport(p,p.level(),to.x,to.y,to.z,p.getYRot(),p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);p.resetFallDistance();
        run.peaks.remove(p.getUUID());
    }
    void remember(ServerPlayer p,long tick){
        if(!p.onGround()||!valid(p,p.position(),tick))return;
        var points=history.computeIfAbsent(p.getUUID(),id->new TreeMap<>());
        points.put(tick,p.position());points.headMap(tick-100).clear();
        safe.put(p.getUUID(),p.position());
    }
    boolean rescue(ServerPlayer p,long now){
        var id=p.getUUID();var last=safe.get(id);
        if(now-run.room.start>=plan.survival.duration()||rescued.contains(id)||!valid(p,last,now)||used.getOrDefault(id,-1L)>=now)return false;
        for(int i=0;i<=36;i++){
            var s=run.token(p,i);
            if(s==null||!s.key().equals("rescue"))continue;
            if(!run.spend(p,i,s,()->{warp(p,last);return true;}))return false;
            used.put(id,now);rescued.add(id);run.count(id,10);return true;
        }
        return false;
    }
    void relic(UUID id,long now){
        var pos=safe.remove(id);
        if(pos==null||pos.y-161<run.build.bottom||prizes.stream().filter(x->!x.center).count()>=16)return;
        var loot=relicLoot(run.room.game,run.bags,id,rng);
        if(!loot.isEmpty())prizes.add(new Prize(pos,loot,now+300,false));
    }
    static List<Stack> relicLoot(Game game,MatchStorage bags,UUID id,Random rng){
        if(game.done()||game.alive(id)||!bags.active(id)
            ||!Set.of("对抗","跌落","虚空","远程命中").contains(game.reason(id)))return List.of();
        var groups=new ArrayList<Stack>();
        for(int i=0;i<=MatchStorage.CURSOR;i++)if(bags.get(id,i)!=null)groups.add(bags.get(id,i));
        Collections.shuffle(groups,rng);
        return List.copyOf(groups.subList(0,Math.min(3,groups.size())));
    }
    void tick(long now){
        long time=now-run.room.start;
        prizes.removeIf(p->p.until<=now||p.point.y-161<run.build.bottom);
        if(time==next&&time<stop){
            claimed.clear();next+=400;

            var center=run.room.game.board().cells().keySet().stream()
                .filter(b->b.y()==0&&Math.abs(b.x())<=4&&Math.abs(b.z())<=4)
                .sorted(Comparator.comparingInt(Pos::x).thenComparingInt(Pos::z)).collect(java.util.stream.Collectors.toList());
            Collections.shuffle(center,rng);
            int n=center.size()>=81?3:center.size()>=49?2:1;
            for(var b:center.subList(0,Math.min(n,center.size()))){
                int roll=rng.nextInt(100),tier=roll<65?2:roll<95?3:4;
                var a=plan.extra(rng,time,tier,false,"");
                var second=plan.extra(rng,time,-1,tier==2,"");
                if(a!=null&&second!=null)prizes.add(new Prize(new Vec3(b.x()+.5+512*run.room.slot,161,b.z()+.5),
                    List.of(a,second),Math.min(now+400,run.room.start+stop),true));
            }
        }
        for(var it=prizes.iterator();it.hasNext();){
            var prize=it.next();
            ServerPlayer best=null;double nearest=1.6;
            for(var p:run.present.values()){
                double d=p.position().distanceToSqr(prize.point);
                if(now%5==0&&d<=256&&run.particle()){
                    p.level().sendParticles(p,net.minecraft.core.particles.ParticleTypes.END_ROD,false,false,
                        prize.point.x,prize.point.y+.55,prize.point.z,1,0,0,0,0);
                }
                if(d<nearest&&(!prize.center||!claimed.contains(p.getUUID()))){best=p;nearest=d;}
            }
            if(best!=null){
                var id=best.getUUID();
                run.issue(id,prize.items,-2);run.count(id,prize.center?8:9);
                if(prize.center)claimed.add(id);
                it.remove();
            }
        }
    }
    boolean use(ServerPlayer p,long now){
        var id=p.getUUID();long time=now-run.room.start;
        int slot=p.getInventory().getSelectedSlot();var token=run.token(p,slot);
        if(token==null||slot==8&&run.pillars==null||p.containerMenu!=p.inventoryMenu||used.getOrDefault(id,-1L)>=now)return false;
        String key=token.key();
        if(!SupplyPlan.powers.contains(key)&&!SupplyPlan.effects.contains(key)){
            if(!run.actions.use(p,slot,token,now))return false;
            used.put(id,now);run.count(id,7);return true;
        }
        var groups=new ArrayList<Stack>();
        switch(key){
            case "coin" -> groups.add(plan.extra(rng,time,rng.nextInt(2),false,""));
            case "kit" -> groups.add(plan.extra(rng,time,-1,true,""));
            case "box" -> {for(int i=0;i<3;i++)groups.add(plan.extra(rng,time,-1,false,""));}
            case "dice" -> {
                var old=run.token(p,36);
                if(old==null||SupplyPlan.chain.contains(old.key()))return false;
                groups.add(plan.extra(rng,time,-1,false,old.key()));
                if(groups.contains(null))return false;
                if(run.pillars==null)run.bags.take(id,36);else p.getInventory().setItem(40,net.minecraft.world.item.ItemStack.EMPTY);
            }
            case "star" -> {if(!run.clock(id).boost(id))return false;}
            case "hourglass" -> {
                if(!run.clock(id).advance(time,plan.survival.duration()+(run.room.game.soloGoal()?0:plan.survival.overtime())))return false;
            }
            case "guard" -> {
                if(run.protectedAt(id,now))return false;
                run.guard.put(id,now+60);
            }
            case "rewind" -> {
                if(!history.containsKey(id))return false;
                var old=history.get(id).get(now-100);
                if(!valid(p,old,now))return false;
                warp(p,old);
            }
            case "swap" -> {
                if(!valid(p,p.position(),now)||run.protectedAt(id,now))return false;
                var others=run.present.values().stream().filter(q->q!=p&&!run.room.allied(id,q.getUUID())&&!run.protectedAt(q.getUUID(),now)
                    &&run.room.game.alive(q.getUUID())&&valid(q,q.position(),now)).toList();
                if(others.isEmpty())return false;
                var other=others.get(rng.nextInt(others.size()));
                var old=p.position();warp(p,other.position());warp(other,old);
            }
            case "feather","air_step","spring","dash","sprint","glide","drift" -> {
                if((key.equals("feather")||key.equals("air_step"))&&p.onGround())return false;
                Vec3 v=p.getLookAngle().horizontal().normalize();
                p.setDeltaMovement(switch(key){
                    case "dash","sprint" -> v.scale(.85).add(0,.2,0);
                    case "glide","drift" -> v.scale(.45).add(0,-.04,0);
                    default -> v.scale(.33).add(0,.64,0);
                });
                p.hurtMarked=true;
            }
            case "slow","repel" -> {
                if(run.protectedAt(id,now))return false;
                var other=run.present.values().stream().filter(q->q!=p&&!run.room.allied(id,q.getUUID())&&run.room.game.alive(q.getUUID())&&p.distanceToSqr(q)<36
                    &&p.hasLineOfSight(q)&&!run.protectedAt(q.getUUID(),now)).min(Comparator.comparingDouble(q->p.distanceToSqr(q))).orElse(null);
                if(other==null)return false;
                other.setDeltaMovement(key.equals("slow")?other.getDeltaMovement().multiply(.1,1,.1):
                    other.position().subtract(p.position()).horizontal().normalize().scale(.7).add(0,.3,0));
                other.hurtMarked=true;
            }
            case "cloud","miracle","wand" -> {
                int radius=key.equals("miracle")?2:1;
                var cells=new LinkedHashMap<Pos,String>();var base=p.blockPosition().below();
                var dir=p.getDirection();
                for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++){
                    var b=key.equals("wand")?base.relative(dir,(x+1)*3+z+2):base.offset(x,0,z);
                    var pos=run.local(b);
                    if(run.build.legal(pos))cells.put(pos,"glass");
                }
                if(!run.build.place(id,cells,now,100))return false;
            }
            case "magnet" -> {if(!run.attract(p,now))return false;}
            default -> {return false;}
        }
        if(groups.contains(null))return false;
        if(!run.spend(p,slot,token,()->true))throw new IllegalStateException("能力扣除失败");
        used.put(id,now);run.count(id,7);
        if(!groups.isEmpty())run.issue(id,groups,-2);
        return true;
    }
}

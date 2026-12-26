package io.github.jiaotianjian67.smallgame;

import java.util.*;

/** 单房单局。由服务端提供已校验的世界碰撞和眼点射线，席位索引不接受客户端输入。 */
final class SearchRound {
    SpecialEvents randomEvents;
    enum Role { WAIT, SEEK, HIDE, WATCH, LEFT }
    enum Hit { REJECT, MISS, DECOY, FOUND, DAMAGED }
    record Cell(int x,int y,int z){}
    static final Set<String> EXTRA=Set.of(
        "spruce_slab","spruce_stairs","stone_slab","stone_brick_stairs","spruce_fence","cobblestone_wall","glass_pane","lantern","trapped_chest","ender_chest","shulker_box","hopper","smoker","blast_furnace","crafting_table","anvil","spruce_leaves","oak_leaves","spruce_sapling","short_grass","fern","poppy","dandelion","red_mushroom");
    record Shape(String block,String facing,net.minecraft.world.level.block.state.BlockState appearance){
        Shape(String block,String facing){this(block,facing,null);}
        Shape {
            if(appearance==null){
                if(!EXTRA.contains(block)&&!Set.of("snow_block","spruce_planks","spruce_log","cobblestone","red_wool","green_wool",
                    "white_wool","pumpkin","bookshelf","chest","barrel","furnace").contains(block)
                    ||!switch(block){
                        case "spruce_log" -> Set.of("x","y","z").contains(facing);
                        case "spruce_stairs","stone_brick_stairs","trapped_chest","ender_chest","smoker","blast_furnace","anvil" ->
                            facing.isEmpty()||Set.of("north","east","south","west").contains(facing);
                        case "chest","barrel","furnace" -> Set.of("north","east","south","west").contains(facing);
                        default -> facing.equals("");
                    })throw new IllegalArgumentException("外观材质或朝向非法");
            }
        }
    }
    record View(Shape shape,Cell fixed,boolean marked){}
    record Echo(Cell cell,Shape shape,int expires){}
    record Stats(int found,int misses,int bells,int survived){}
    static final class Seat {
        final boolean initialSeeker;
        Role role;
        Shape shape;
        Cell fixed;
        Echo echo;
        boolean copied,boosted,placed,sneaking;
        int points,smokeUntil;
        boolean muted,silenced,smoked;
        int nextSprint,nextDetect,nextScan;
        String cooldown(int due,int now){return due<=now?"§a就绪":"§e"+((due-now+19)/20)+"秒";}
        private int hudKey=-1;
        private String hud;
        private static int seconds(int deadline,int now){return Math.max(0,(deadline-now+19)/20);}
        String hunterHud(int now,boolean extra){
            int key=seconds(nextCompass,now)|(seconds(nextSprint,now)<<8)|(seconds(nextDetect,now)<<16)
                |(seconds(nextScan,now)<<24)|(now>=RAGE?1<<30:0)|(extra?1<<29:0);
            if(key==hudKey)return hud;
            hudKey=key;
            return hud="§f罗盘 "+cooldown(nextCompass,now)+(extra?" §f冲刺 "+cooldown(nextSprint,now)+" §f定向 "+cooldown(nextDetect,now):"")
                +(now>=RAGE?" §f探测 "+cooldown(nextScan,now):"");
        }
        float health=20,lastDamage;
        int protectedUntil,lastSwing=-20,striker=-1,flashUntil;
        int release,nextCheck,energy=5,found,misses,bells,nextBell,nextCompass,boostUntil,caught=-1;
        Seat(boolean seeker,Shape initial){
            initialSeeker=seeker;
            role=seeker?Role.WAIT:Role.HIDE;
            release=RELEASE;
            shape=seeker?null:initial;
        }
        void clear(){
            fixed=null;
            shape=null;
            echo=null;
            boostUntil=smokeUntil=0;
            muted=false;
        }
    }
    final Seat[] seats;
    final boolean infection,scored,extra;
    static final int RELEASE=35*20;
    int releaseCue(){
        int left=RELEASE-tick;
        return finish<0&&left>=0&&left<=100&&left%20==0?left/20:-1;
    }
    boolean flashing(int viewer,int target){
        return seeking(viewer)&&hiding(target)&&tick<seats[target].flashUntil&&seats[target].striker==viewer;
    }
    static final int RAGE=5500-30*20;
    private int due(int normal){return tick+(tick>=RAGE?60:normal);}
    int tick;
    int finish=-1;
    boolean seekersWon;
    SearchRound(int count,boolean infection,long seed,List<Shape> pool){
        this(count,infection,seed,pool,false,false);
    }
    SearchRound(int count,boolean infection,long seed,List<Shape> pool,boolean scored,boolean extra){
        this.scored=scored;
        this.extra=extra;
        if(count<2||count>32||pool.isEmpty()||pool.size()>64||new HashSet<>(pool).size()!=pool.size())
            throw new IllegalArgumentException("阵营人数或外观池无效");
        pool=List.copyOf(pool);
        this.infection=infection;
        seats=new Seat[count];
        var ids=new ArrayList<Integer>();
        for(int i=0;i<count;i++)ids.add(i);
        var rng=new Random(seed);
        Collections.shuffle(ids,rng);
        for(int i=0;i<count;i++)seats[ids.get(i)]=new Seat(i<Math.min(3,1+(count-1)/5),pool.get(rng.nextInt(pool.size())));
    }
    boolean hiding(int id){return id>=0&&id<seats.length&&seats[id].role==Role.HIDE;}
    boolean seeking(int id){return id>=0&&id<seats.length&&seats[id].role==Role.SEEK;}
    void begin(int now){
        if(now!=tick+1||finish>=0||now>5500)throw new IllegalStateException("阵营时钟不连续或已结算");
        tick=now;
        for(Seat s:seats){
            if(tick==RAGE){
                s.nextCompass=Math.min(tick+60,s.nextCompass);
                s.nextSprint=Math.min(tick+60,s.nextSprint);
                s.nextDetect=Math.min(tick+60,s.nextDetect);
                s.nextBell=Math.min(tick+60,s.nextBell);
            }
            if(s.role==Role.WAIT&&tick>=s.release)s.role=Role.SEEK;
            if(s.role==Role.SEEK&&tick>s.release&&(tick-s.release)%60==0)s.energy=Math.min(5,s.energy+1);
            if(s.echo!=null&&tick>=s.echo.expires)s.echo=null;
        }
    }
    void leave(int i){
        if(finish>=0)return;
        seats[i].clear();
        seats[i].role=Role.LEFT;
    }
    final Map<Integer,View> finalHides=new LinkedHashMap<>();
    void settle(){
        if(finish>=0)return;
        boolean hidden=false,pursuit=false;
        for(Seat s:seats){
            hidden|=s.role==Role.HIDE;
            pursuit|=s.role==Role.WAIT||s.role==Role.SEEK;
        }
        if(hidden&&pursuit&&tick<5500)return;
        for(int i=0;i<seats.length;i++)if(hiding(i))finalHides.put(i,new View(seats[i].shape,seats[i].fixed,true));
        finish=tick;
        seekersWon=!hidden;
        for(Seat s:seats)s.clear();
    }
    boolean won(int i){
        return finish>=0&&seats[i].role!=Role.LEFT&&seats[i].initialSeeker==seekersWon
            &&(!scored||infection||seats[i].caught<0);
    }
    Stats stats(int i){
        Seat s=seats[i];
        return new Stats(s.found,s.misses,s.bells,s.initialSeeker?0:s.caught<0?tick:s.caught);
    }
    View publicView(int target){
        if(finish>=0||!hiding(target))return null;
        var seat=seats[target];
        return new View(seat.shape,seat.fixed,false);
    }
    View view(int viewer,int target){
        if(finish>=0||!hiding(target)||viewer<0||viewer>=seats.length||
                seats[viewer].role==Role.WAIT||seats[viewer].role==Role.LEFT)return null;
        if(infection&&viewer!=target&&hiding(viewer))return null;
        Seat s=seats[target];
        return new View(s.shape,s.fixed,hiding(viewer));
    }
    String copyError(int i,Shape source){
        if(!hiding(i)||finish>=0)return "当前不能复制";
        Seat s=seats[i];
        if(s.fixed!=null)return "请先解除固定";
        if(source==null)return "只能复制场内允许的方块";
        if(source.equals(s.shape))return "已是相同外观和朝向";
        return s.copied?"本次寻找阶段的复制次数已用完":"";
    }
    boolean copy(int i,Shape source){
        if(!copyError(i,source).isEmpty())return false;
        Seat s=seats[i];
        s.shape=source;
        s.copied=tick>=RELEASE;
        return true;
    }
    boolean free(Cell p){
        if(p==null)return false;
        for(Seat s:seats)if(p.equals(s.fixed)||s.echo!=null&&p.equals(s.echo.cell))return false;
        return true;
    }
    // 每刻一次，legal 由场地判定净空、支撑、可达及安全吸附路径。
    void pose(int i,boolean down,boolean moved,Cell p,boolean legal){
        if(!hiding(i)||finish>=0)return;
        Seat s=seats[i];
        boolean edge=down&&!s.sneaking;
        s.sneaking=down;
        if(moved||edge&&s.fixed!=null)s.fixed=null;
        else if(edge&&legal&&free(p))s.fixed=p;
    }
    Hit strike(int i,int target,boolean echo,double distance,float strength,boolean critical){
        if(randomEvents!=null&&randomEvents.is(SpecialEvents.Kind.PAUSE))return Hit.REJECT;
        if(target<0||echo)return inspect(i,target,echo,distance,true);
        if(finish>=0||!seeking(i)||!hiding(target)||!(distance>=0&&distance<=3)||!(strength>=0&&strength<=1))return Hit.REJECT;
        Seat victim=seats[target];
        float raw=10f*(.2f+.8f*strength*strength)*(critical&&strength>.9f?1.5f:1f);
        float damage=raw;
        if(tick<victim.protectedUntil){
            damage-=victim.lastDamage;
            if(damage<=0)return Hit.REJECT;
        }else victim.protectedUntil=tick+10;
        victim.lastDamage=raw;
        victim.health=Math.max(0,victim.health-damage);
        if(victim.health>0){
            victim.striker=i;
            victim.flashUntil=tick+6;
            return Hit.DAMAGED;
        }
        var hunter=seats[i];
        hunter.nextCheck=tick+(scored?20:10);
        if(scored)hunter.points+=5;
        return capture(hunter,victim);
    }
    Hit inspect(int i,int target,boolean echo,double distance,boolean clear){
        if(randomEvents!=null&&randomEvents.is(SpecialEvents.Kind.PAUSE))return Hit.REJECT;
        if(finish>=0||!seeking(i)||!clear||!(distance>=0&&distance<=3))return Hit.REJECT;
        Seat s=seats[i];
        if(s.energy==0||s.nextCheck>tick)return Hit.REJECT;
        if(echo&&target==-1)return Hit.REJECT;
        if(target!=-1&&(!hiding(target)||echo&&seats[target].echo==null))return Hit.REJECT;
        if(target!=-1&&!echo)return strike(i,target,false,distance,1,false);
        s.nextCheck=tick+(scored?60:10);
        // A miss still costs energy and recovery time.
        s.energy--;
        s.misses++;
        if(target!=-1)seats[target].echo=null;
        return target==-1?Hit.MISS:Hit.DECOY;
    }
    private Hit capture(Seat s,Seat victim){
        victim.clear();
        victim.caught=tick;
        victim.role=infection?Role.WAIT:Role.WATCH;
        victim.release=tick+160;
        s.found++;
        s.energy=Math.min(5,s.energy+2);
        return Hit.FOUND;
    }
    boolean tools(int i){return hiding(i)&&finish<0&&tick>=RELEASE;}
    boolean decoy(int i,Cell neighbor,boolean legal){
        if(!tools(i)||seats[i].placed||!legal||!free(neighbor))return false;
        Seat s=seats[i];
        s.placed=true;
        s.echo=new Echo(neighbor,s.shape,tick+240);
        return true;
    }
    boolean boost(int i){
        if(!tools(i)||seats[i].boosted)return false;
        seats[i].boosted=true;
        seats[i].boostUntil=tick+80;
        return true;
    }
    boolean ring(int i){
        if(!tools(i)||tick<seats[i].nextBell)return false;
        seats[i].nextBell=due(600);
        seats[i].bells++;
        return true;
    }
    boolean scheduled(int i,boolean reminder){
        int elapsed=tick-RELEASE+(reminder?60:0);
        return tools(i)&&elapsed>0&&elapsed<=3600&&elapsed%1200==0;
    }
    boolean autoBell(int i){
        if(!scheduled(i,false))return false;
        if(!seats[i].muted)return true;
        seats[i].muted=false;
        return false;
    }
    boolean activate(int i,int slot,boolean target){
        if(!extra||finish>=0||tick<RELEASE||(!hiding(i)&&!seeking(i)))return false;
        var s=seats[i];
        if(seeking(i)){
            if(slot==3&&tick>=s.nextSprint){s.nextSprint=due(240);s.boostUntil=tick+60;return true;}
            if(slot==4&&tick>=s.nextDetect&&target){s.nextDetect=due(240);return true;}
        }else{
            if(slot==4&&!s.silenced&&tick<4300){s.silenced=s.muted=true;return true;}
            if(slot==5&&!s.smoked){s.smoked=true;s.smokeUntil=tick+40;return true;}
        }
        return false;
    }
    static String bearing(double x,double z){
        if(x==0&&z==0)return "同位置";
        int d=Math.floorMod((int)Math.round(Math.atan2(z,x)*4/Math.PI),8);
        return List.of("东","东南","南","西南","西","西北","北","东北").get(d);
    }
    int probe(int i,boolean finalScan,double nearestSquared){
        if(finish>=0||!seeking(i)||!(nearestSquared>=0))return -1;
        Seat s=seats[i];
        if(finalScan){
            if(tick<RAGE||tick<s.nextScan)return -1;
            s.nextScan=due(60);
            return nearestSquared<=64?1:0;
        }
        if(tick<s.nextCompass)return -1;
        s.nextCompass=due(200);
        return nearestSquared<=64?0:nearestSquared<=256?1:2;
    }
}

package io.github.jiaotianjian67.smallgame;

import com.google.gson.*;
import java.util.*;
import java.util.random.RandomGenerator;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** One server-thread ballot per room. Expose only cards and the winning card to clients. */
final class MapVote {
    record Policy(String pool,int voteTicks,int choices,boolean avoidRepeat,List<String> order){
        Policy(String pool,int ticks,int choices,boolean avoidRepeat){this(pool,ticks,choices,avoidRepeat,null);}
        boolean all(){return order!=null;}
        static Policy full(String pool,int ticks,List<String> order){
            return new Policy(pool,ticks,32,false,List.copyOf(order));
        }
        Policy {
            check(pool.matches("[a-z0-9_-]{1,40}"),"地图池名无效");
            check(voteTicks>=20&&voteTicks<=1200&&choices>=1&&choices<=(order==null?3:32),"投票参数越界");
            if(order!=null)check(order.size()<=32&&new HashSet<>(order).size()==order.size()
                &&order.stream().allMatch(s->s.matches("[a-z0-9_-]{1,40}")),"地图顺序无效");
        }
        static Policy parse(JsonObject o){
            if(o.has("order")){
                keys(o,"pool voteTicks order");
                check(o.get("order").isJsonArray(),"地图顺序须为数组");
                var ids=new ArrayList<String>();
                for(var value:o.getAsJsonArray("order")){
                    check(value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString(),"地图 ID 无效");
                    ids.add(value.getAsString());
                }
                return full(str(o,"pool"),exact(o,"voteTicks",20,1200),ids);
            }
            keys(o,"pool voteTicks choices avoidRepeat");
            check(o.get("avoidRepeat") instanceof JsonPrimitive p&&p.isBoolean(),"avoidRepeat 须为布尔值");
            return new Policy(str(o,"pool"),exact(o,"voteTicks",20,1200),exact(o,"choices",1,3),
                o.get("avoidRepeat").getAsBoolean());
        }
    }
    record Card(String id,String title,String author,String description){
        Card {
            check(id.matches("[a-z0-9_-]{1,40}"),"地图名无效");
            for(String s:List.of(title,author,description))
                check(!s.isBlank()&&s.length()<=96&&s.chars().noneMatch(Character::isISOControl),"地图简介无效");
        }
    }
    record Entry(String pool,Card card,int min,int max,String revision,boolean enabled){
        Entry {
            check(min>=1&&min<=max&&max<=128,"地图人数无效");
            check(revision.matches("[a-f0-9]{64}"),"地图修订无效");
        }
        boolean accepts(int count){return enabled&&min<=count&&count<=max;}
    }
    private final Set<UUID> seats;
    private final boolean full;
    private final List<Entry> options;
    private final Map<UUID,Integer> votes=new HashMap<>();
    private final RandomGenerator random;
    private final long opened;
    final long deadline;
    private Entry winner;

    MapVote(Policy policy,List<Entry> catalog,Set<UUID> members,String previous,String locked,
            long now,RandomGenerator random){
        opened=now;full=policy.all();
        this.random=Objects.requireNonNull(random);
        seats=new HashSet<>(members);
        check(!seats.isEmpty()&&seats.size()<=128,"投票人数无效");
        var pool=new ArrayList<Entry>();
        var seen=new HashSet<String>();
        for(var e:catalog){
            if(!policy.pool.equals(e.pool))continue;
            check(seen.add(e.card.id),"地图 ID 重复");
            if((policy.all()?e.enabled:e.accepts(seats.size()))&&(locked==null||locked.equals(e.card.id)))pool.add(e);
        }
        check(pool.stream().anyMatch(e->e.accepts(seats.size())),locked==null?"没有符合人数的地图":"锁定地图不可用");
        if(policy.avoidRepeat&&pool.size()>1)pool.removeIf(e->e.card.id.equals(previous));
        int count=Math.min(pool.size(),policy.choices);
        if(policy.all()){
            check(pool.size()<=32,"地图数量超过 32");
            pool.sort(Comparator.<Entry>comparingInt(e->{
                int at=policy.order.indexOf(e.card.id);return at<0?32:at;
            }).thenComparing(e->e.card.id));
        }else for(int i=0;i<count;i++)Collections.swap(pool,i,random.nextInt(i,pool.size()));
        options=List.copyOf(pool.subList(0,count));
        deadline=count==1?now:Math.addExact(now,policy.voteTicks);
    }

    List<Card> cards(){return options.stream().map(Entry::card).toList();}

    boolean eligible(String id){return options.stream().anyMatch(e->e.card.id.equals(id)&&e.accepts(seats.size()));}
    String status(UUID seat,String id){
        var entry=options.stream().filter(e->e.card.id.equals(id)).findFirst().orElseThrow();
        return (!entry.accepts(seats.size())?"人数不符":Objects.equals(votes.get(seat),options.indexOf(entry))?"已选择":"可投票")
            +" · "+entry.min+"–"+entry.max+" 人";
    }
    boolean cast(UUID seat,String id,long now){
        if(winner!=null||now<opened||now>=deadline||!seats.contains(seat))return false;
        for(int i=0;i<options.size();i++)if(options.get(i).card.id.equals(id)&&options.get(i).accepts(seats.size())){
            votes.put(seat,i);
            return true;
        }
        return false;
    }

    // Preserve other votes and the deadline only if all displayed maps are still eligible.
    boolean withdraw(UUID seat){
        if(winner!=null||!seats.contains(seat)||seats.size()<=1
                ||!full&&options.stream().anyMatch(option->!option.accepts(seats.size()-1)))return false;
        if(full){
            if(options.stream().noneMatch(e->e.accepts(seats.size()-1)))return false;
            votes.values().removeIf(i->!options.get(i).accepts(seats.size()-1));
        }
        seats.remove(seat);votes.remove(seat);
        return true;
    }
    Entry finish(Set<UUID> current,long now){
        check(current.equals(seats),"席位变化，请重新投票");
        check(now>=deadline,"投票尚未结束");
        if(winner!=null)return winner;
        int[] totals=new int[options.size()];
        for(int choice:votes.values())totals[choice]++;
        int best=Arrays.stream(totals).max().orElseThrow();
        var tied=new ArrayList<Entry>();
        for(int i=0;i<totals.length;i++)if(totals[i]==best&&options.get(i).accepts(seats.size()))tied.add(options.get(i));
        winner=tied.get(random.nextInt(tied.size()));
        return winner;
    }
}

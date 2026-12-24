package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.file.*;
import java.util.*;

final class CharmSet {
    static final int LIMIT=5;
    static final List<String> choices=buildChoices();
    private static List<String> buildChoices(){
        var all=new LinkedHashSet<>(List.of("小雪人","猪","牛","绵羊","鸡","蜜蜂","熊猫","狐狸","猫","狼","兔子","美西螈","青蛙","海龟","悦灵","末影人","僵尸","骷髅","苦力怕","史莱姆","村民","小黑猫","北极熊","蝙蝠","鱿鱼"));
        all.addAll(MobCharm.names());
        all.addAll(PlayerPresets.names);
        return List.copyOf(all);
    }
    record Entry(String name,boolean body){
        Entry{
            if(!choices.contains(name)&&!valid(name))throw new IllegalArgumentException();
        }
        boolean player(){return name.charAt(0)<128;}
        Entry toggle(){return new Entry(name,!body);}
    }
    private static final java.util.regex.Pattern ID=java.util.regex.Pattern.compile("[a-zA-Z0-9_]{1,16}");
    static boolean valid(String name){return ID.matcher(name).matches();}
    static final List<Entry> catalog=choices.stream().map(name->new Entry(name,!valid(name))).toList();
    static char initial(Entry item){
        char c=Character.toUpperCase(item.name.charAt(0));
        if(c<128)return c>='A'&&c<='Z'?c:'#';
        return switch(c){
            case '北','蝙','豹'->'B';case '村','炽'->'C';case '凋','洞','蠹'->'D';
            case '恶'->'E';case '发'->'F';case '嘎','鲑'->'G';case '唤','幻','河','海','狐'->'H';
            case '僵','劫','巨','焦','监','鸡'->'J';case '快','苦','蝌','骷'->'K';
            case '掠','流','烈','狼','驴','骆','骡'->'L';case '哞','末','猫','绵','美','蜜','马'->'M';
            case '女','恼','溺','牛'->'N';case '潜','犰','青'->'Q';case '热'->'R';
            case '史','守','尸','山'->'S';case '兔','铁','铜'->'T';case '卫'->'W';
            case '嗅','小','旋','熊','行','雪','鳕'->'X';case '岩','悦','疣','羊','远','鱿','鹦'->'Y';
            case '沼','猪','蜘'->'Z';default->'#';
        };
    }
    private static final Comparator<Entry> ORDER=Comparator.comparingInt(CharmSet::initial).thenComparing(Entry::name,String.CASE_INSENSITIVE_ORDER);
    private static final List<Entry> builtin=catalog.stream().filter(Entry::player).sorted(ORDER).toList();
    static List<Entry> players=builtin;
    private static final Map<String,Entry> discovered=new LinkedHashMap<>();
    private static int received;
    static void disconnect(){
        received=0;discovered.clear();players=builtin;
    }
    static boolean receive(int offset,boolean more,List<String> names){
        if(offset!=received||names.isEmpty()||names.size()>PlayerRoster.BATCH)return false;
        for(String name:names){
            if(!valid(name)||PlayerRoster.fixture(name)||PlayerPresets.find(name)!=null)continue;
            discovered.computeIfAbsent(name.toLowerCase(Locale.ROOT),key->new Entry(name,false));
        }
        received+=names.size();
        if(more||players.size()==builtin.size()+discovered.size())return false;
        var list=new ArrayList<>(builtin);list.addAll(discovered.values());list.sort(ORDER);players=List.copyOf(list);
        return true;
    }
    static final List<Entry> mobs=catalog.stream().filter(e->!e.player()).sorted(ORDER).toList();
    private static final Map<String,Entry> byName=catalog.stream().collect(java.util.stream.Collectors.toUnmodifiableMap(Entry::name,e->e));
    static Entry choice(String name){
        var fixed=byName.get(name);
        return fixed!=null?fixed:discovered.get(name.toLowerCase(Locale.ROOT));
    }
    private static final List<Entry> defaults=List.of(new Entry("小雪人",true),new Entry("NCHacKer",false),new Entry("BobRoy",false));
    private static Path path;
    private static List<Entry> current=defaults;
    static List<Entry> items(){return current;}
    static boolean temporary;
    static void load(Path directory){
        path=directory.resolve("smallgame-charms.txt");current=defaults;temporary=false;
        try{
            if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>1024)return;
            var lines=Files.readAllLines(path);
            if(lines.size()>LIMIT)return;
            var list=new ArrayList<Entry>();
            for(String line:lines){
                if(!line.startsWith("body ")&&!line.startsWith("head "))return;
                if(!PlayerRoster.fixture(line.substring(5)))list.add(new Entry(line.substring(5),line.startsWith("body ")));
            }
            current=List.copyOf(list);
        }catch(IOException|SecurityException|IllegalArgumentException ignored){}
    }
    static void reset(){save(defaults);}
    static void add(Entry e){
        if(current.size()>=LIMIT)return;
        var list=new ArrayList<>(current);list.add(e);save(list);
    }
    static void move(int from,int to){
        if(from==to)return;
        var list=new ArrayList<>(current);
        list.add(to,list.remove(from));save(list);
    }
    static void insert(int at,Entry entry){
        if(current.size()>=LIMIT)return;
        var list=new ArrayList<>(current);list.add(Math.min(at,list.size()),entry);save(list);
    }
    static void replace(int slot,String name){
        var list=new ArrayList<>(current);
        list.set(slot,new Entry(name,list.get(slot).body()));save(list);
    }
    static void change(int i,int to){
        var list=new ArrayList<>(current);
        if(to==-1)list.remove(i);
        else if(to==i)list.set(i,list.get(i).toggle());
        else Collections.swap(list,i,to);
        save(list);
    }
    private static void save(List<Entry> list){
        current=List.copyOf(list);temporary=true;
        try{
            Files.createDirectories(path.getParent());
            var tmp=Files.createTempFile(path.getParent(),"charms-",".tmp");
            try{
                Files.write(tmp,list.stream().map(e->(e.body?"body ":"head ")+e.name).toList());
                Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
                temporary=false;
            }finally{Files.deleteIfExists(tmp);}
        }catch(IOException|SecurityException ignored){}
    }
}

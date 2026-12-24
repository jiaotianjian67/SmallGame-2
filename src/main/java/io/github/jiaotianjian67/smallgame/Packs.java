package io.github.jiaotianjian67.smallgame;

import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import com.google.gson.*;
import static io.github.jiaotianjian67.smallgame.Api.*;
import static io.github.jiaotianjian67.smallgame.Schema.*;

/** Atomic catalogue publication with independent rollback per connected component. */
public final class Packs {
    private final Path dir;
    private final Map<String,Draft> drafts = new HashMap<>();
    private record Draft(String base,JsonObject content) {}
    private Map<Path,Pack> files=Map.of();
    private volatile Map<String,Pack> catalog=Map.of();
    private static final int MAX_BYTES=131072;

    private final boolean contestHost;
    public Packs(Path root) {this(root,false);}
    private final boolean guessHost;
    public Packs(Path root,boolean contestHost) {this(root,contestHost,false);}
    public Packs(Path root,boolean contestHost,boolean guessHost) {
        dir=root.resolve("packs");this.contestHost=contestHost;this.guessHost=guessHost;
    }
    public Map<String,Pack> all() {return catalog;}

    private static String hash(byte[] bytes) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static byte[] bytes(Path file) throws IOException {
        check(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS),"须为独立 ZIP 文件");
        try(InputStream in=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)) {
            byte[] content=in.readNBytes(MAX_BYTES+1);
            check(content.length<=MAX_BYTES,"ZIP 超过 128 KiB");
            return content;
        }
    }

    // ZipInputStream checks local headers and CRC but does not validate the central directory.
    private static void checkDirectory(byte[] content, Map<String,ZipEntry> entries) {
        ByteBuffer buf=ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN);
        int end=content.length-22;
        check(buf.getInt(end+4)==0 && buf.getShort(end+8)==entries.size()
            && buf.getShort(end+10)==entries.size() && buf.getShort(end+20)==0,"ZIP 目录计数错误");
        int cursor=buf.getInt(end+16);
        check(cursor>0 && cursor<end && buf.getInt(end+12)==end-cursor,"ZIP 目录偏移无效");
        var remaining=new HashMap<>(entries);
        while(cursor<end) {
            check(cursor<=end-46 && buf.getInt(cursor)==0x02014b50,"ZIP 中央目录无效");
            int length=Short.toUnsignedInt(buf.getShort(cursor+28));
            int local=buf.getInt(cursor+42);
            String name=new String(content,cursor+46,length,StandardCharsets.UTF_8);
            var e=remaining.remove(name);
            check(e!=null && e.getMethod()==buf.getShort(cursor+10)
                && e.getCrc()==Integer.toUnsignedLong(buf.getInt(cursor+16))
                && e.getCompressedSize()==buf.getInt(cursor+20) && e.getSize()==buf.getInt(cursor+24)
                && local>=0 && local<cursor && buf.getInt(local)==0x04034b50
                && length==buf.getShort(local+26)
                && name.equals(new String(content,local+30,length,StandardCharsets.UTF_8)),"ZIP 目录和内容不匹配");
            cursor+=46+length+Short.toUnsignedInt(buf.getShort(cursor+30))+Short.toUnsignedInt(buf.getShort(cursor+32));
        }
        check(cursor==end && remaining.isEmpty(),"ZIP 目录未完整解析");
    }

    private Pack decode(byte[] content) throws Exception {
        int end=content.length-22;
        check(end>=0 && ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN).getInt(end)==0x06054b50,
            "ZIP 目录损坏或含注释");
        JsonObject data=new JsonObject();
        var entries=new HashMap<String,ZipEntry>();
        try(var zip=new ZipInputStream(new ByteArrayInputStream(content))) {
            ZipEntry entry;
            while((entry=zip.getNextEntry())!=null) {
                String path=entry.getName();
                check(path.matches("(manifest|arena|rules|views)\\.json"),"非法条目 "+path);
                String key=path.substring(0,path.length()-5);
                check(!data.has(key),"重复 "+path);
                int limit=key.equals("rules")?262144:32768;
                byte[] text=zip.readNBytes(limit+1);
                check(text.length<=limit,path+" 超过 "+limit/1024+" KiB");
                entries.put(path,entry);
                data.add(key,parse(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(text)).toString()).getAsJsonObject());
            }
        }
        check(PARTS.equals(data.keySet()),"需包含 manifest、arena、rules、views 四个 JSON");
        checkDirectory(content,entries);
        boolean plots=data.getAsJsonObject("arena").has("plots");
        check(!plots||!data.getAsJsonObject("rules").has("guess")||guessHost,"宿主未启用轮换猜题");
        check(!plots||contestHost,"宿主未启用建筑赛");
        check(plots||entries.get("rules.json").getSize()<=32768,"rules.json 超过 32 KiB");
        return validate(data,hash(content));
    }

    private static byte[] encode(JsonObject data) throws IOException {
        var out=new ByteArrayOutputStream();
        try(var zip=new ZipOutputStream(out)) {
            for(String key:List.of("manifest","arena","rules","views")) {
                ZipEntry entry=new ZipEntry(key+".json");
                entry.setTime(946684800000L);
                zip.putNextEntry(entry);
                zip.write(data.get(key).toString().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        check(out.size()<=MAX_BYTES,"编辑结果超限");
        return out.toByteArray();
    }

    private static Set<String> links(Pack pack) {
        Set<String> keys=new HashSet<>();
        if(pack!=null) {
            keys.add(pack.id());
            keys.add("alias:"+pack.alias());
            for(var dep:pack.data().getAsJsonObject("manifest").getAsJsonArray("depends")) keys.add(dep.getAsString());
        }
        return keys;
    }

    private static void verify(Collection<Pack> entries) {
        Set<String> aliases=new HashSet<>(),ids=new HashSet<>();
        for(Pack p:entries) {
            check(ids.add(p.id()),"重复 ID "+p.id());
            check(aliases.add(p.alias()),"重复别名 "+p.alias());
        }
        for(Pack p:entries)if(p.arenaHas("plots")&&p.data().getAsJsonObject("rules").has("guess"))
            GuessPlan.read(p,entries);
        for(Pack p:entries)
            for(var dep:p.data().getAsJsonObject("manifest").getAsJsonArray("depends"))
                check(ids.contains(dep.getAsString()),"缺依赖 "+dep.getAsString());
    }

    private void publish(Map<Path,Pack> accepted) {
        var byId=new TreeMap<String,Pack>();
        verify(accepted.values());
        for(Pack p:accepted.values()) byId.put(p.id(),p);
        files=Map.copyOf(accepted);
        catalog=Collections.unmodifiableMap(byId);
    }

    private static String reason(Exception ex) {
        String msg=Objects.toString(ex.getMessage(),ex.getClass().getSimpleName());
        return msg.substring(0,Math.min(msg.length(),120)).replaceAll("\\p{Cntrl}","?");
    }

    public synchronized String reload() {
        try {
            Files.createDirectories(dir);
            var candidates=new LinkedHashMap<Path,Pack>();
            var failed=new LinkedHashMap<Path,String>();
            try(var entries=Files.list(dir)) {
                for(Path file:entries.filter(p->p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".zip"))
                        .limit(65).sorted().toList()) {
                    check(candidates.size()+failed.size()<64,"超过 64 个包");
                    try {candidates.put(file,decode(bytes(file)));}
                    catch(Exception e) {failed.put(file,file.getFileName()+" "+reason(e));}
                }
            }
            // A new consumer has no published dependency group to roll back.
            // Reject invalid references before linking it to a healthy provider.
            if(guessHost){
                var snapshot=List.copyOf(candidates.values());
                candidates.entrySet().removeIf(entry->{
                    var p=entry.getValue();
                    if(files.containsKey(entry.getKey())||!p.arenaHas("plots")||!p.data().getAsJsonObject("rules").has("guess"))return false;
                    try{GuessPlan.read(p,snapshot);return false;}
                    catch(RuntimeException invalid){
                        failed.put(entry.getKey(),entry.getKey().getFileName()+" "+reason(invalid));
                        return true;
                    }
                });
            }
            var pending=new TreeMap<Path,Set<String>>();
            files.forEach((path,p)->pending.put(path,links(p)));
            failed.keySet().forEach(path->pending.putIfAbsent(path,new HashSet<>()));
            candidates.forEach((path,p)->pending.computeIfAbsent(path,k->new HashSet<>()).addAll(links(p)));
            var accepted=new LinkedHashMap<Path,Pack>();
            var errors=new ArrayList<String>();
            while(!pending.isEmpty()) {
                var first=pending.pollFirstEntry();
                var group=new HashSet<Path>();
                group.add(first.getKey());
                Set<String> touches=first.getValue();
                while(pending.entrySet().removeIf(e->{
                    if(Collections.disjoint(touches,e.getValue())) return false;
                    touches.addAll(e.getValue());
                    group.add(e.getKey());
                    return true;
                })) { /* transitive dependency and alias closure */ }
                try {
                    for(Path path:group) check(!failed.containsKey(path),failed.get(path));
                    verify(group.stream().map(candidates::get).filter(Objects::nonNull).toList());
                    for(Path path:group) if(candidates.containsKey(path)) accepted.put(path,candidates.get(path));
                } catch(Exception e) {
                    for(Path path:group) if(files.containsKey(path)) accepted.put(path,files.get(path));
                    errors.add(first.getKey().getFileName()+" 组回退 "+reason(e));
                }
            }
            publish(accepted);
            return "目录 "+catalog.size()+" 个游戏"+(errors.isEmpty()?"，加载成功":"，失败 "+errors.size()+" 组 "+String.join(" / ",errors.stream().limit(4).toList()));
        } catch(Exception e) {return "加载失败，保留原目录 "+reason(e);}
    }

    private static void set(JsonObject data,String args) throws IOException {
        check(args.length()<=8192,"参数过长");
        String[] pair=args.trim().split("\\s+",2);
        check(pair.length==2,"用法 set 字段路径 JSON值");
        String[] parts=pair[0].split("\\.",-1);
        check(parts.length>=2 && parts.length<=12,"需要指定具体字段");
        JsonElement parent=data;
        for(int i=0;i<parts.length-1;i++) {
            parent=parent.isJsonArray()?parent.getAsJsonArray().get(Integer.parseInt(parts[i])):parent.getAsJsonObject().get(parts[i]);
            check(parent!=null,"路径不存在");
        }
        String key=parts[parts.length-1];
        JsonElement value=parse(pair[1]);
        if(parent.isJsonArray()) parent.getAsJsonArray().set(Integer.parseInt(key),value);
        else {
            check(parent.getAsJsonObject().has(key),"字段不存在");
            parent.getAsJsonObject().add(key,value);
        }
    }

    private static String shape(JsonObject data,String args) {
        check(args.length()<=96,"场地参数过长");
        String[] parts=args.trim().split("\\s+");
        JsonObject arena=data.getAsJsonObject("arena");
        arena.remove("radiusSteps");
        for(int i=1;i<parts.length;i++)check(parts[i].matches("[0-9]{1,2}"),"场地参数须为一至两位整数");
        if(parts[0].equals("square")){
            check(parts.length==2,"用法 shape square 边长");
            boolean circle=arena.has("shape");
            for(String key:List.of("shape","radius","outerMargin","maxLayers"))arena.remove(key);
            arena.addProperty("size",Integer.parseInt(parts[1]));
            return "方形 边长 "+arena.get("size")+(circle?"，移除圆形参数，保留能力声明":"");
        }
        check(parts[0].equals("circle")&&parts.length>=2&&parts.length<=4,
            "用法 shape circle 半径 [外扩] [层数上限]");
        arena.remove("size");
        arena.addProperty("shape","circle");
        arena.addProperty("radius",Integer.parseInt(parts[1]));
        arena.addProperty("outerMargin",parts.length>=3?Integer.parseInt(parts[2]):3);
        arena.addProperty("maxLayers",parts.length==4?Integer.parseInt(parts[3]):20);
        var requires=data.getAsJsonObject("manifest").getAsJsonArray("requires");
        if(!requires.contains(new JsonPrimitive("arena:circle")))requires.add("arena:circle");
        return "圆形 半径 "+arena.get("radius")+" 外扩 "+arena.get("outerMargin")+" 上限 "+arena.get("maxLayers");
    }

    synchronized boolean editing(){return !drafts.isEmpty();}
    public synchronized String edit(String id,String op,String args) {
        try {
            if(op.equals("discard")) {drafts.remove(id);return "已放弃草稿";}
            if(op.equals("reload")) return reload();
            Pack p=catalog.get(id);
            check(p!=null,"游戏不存在");
            Draft draft=drafts.getOrDefault(id,new Draft(p.hash(),p.data()));
            check(draft.base.equals(p.hash()),"草稿已过期，先 discard");
            JsonObject data=draft.content.deepCopy();
            boolean reshape=op.equals("shape");
            if(op.equals("set")||reshape)
                check(drafts.size()<64||drafts.containsKey(id),"草稿已满");
            if(op.equals("set")) {
                set(data,args);
                check(data.toString().length()<=MAX_BYTES,"草稿超限");
                drafts.put(id,new Draft(p.hash(),data));
                return "已修改草稿，使用 validate 校验，save 生效";
            }
            check(reshape||op.equals("validate")||op.equals("save"),"未知编辑操作");
            String preview=reshape?shape(data,args):"";
            byte[] output=encode(data);
            Pack updated=decode(output);
            check(updated.id().equals(id),"编辑不能更改 ID");
            Path path=files.entrySet().stream().filter(e->e.getValue().id().equals(id)).findFirst().orElseThrow().getKey();
            var changed=new HashMap<>(files);
            changed.put(path,updated);
            verify(changed.values());
            check(hash(bytes(path)).equals(p.hash()),"磁盘内容变化，请 reload");
            if(reshape){
                var layers=new StringJoiner(" ");
                for(int n=updated.min();n<=updated.max();n++){
                    String before;
                    try{before=Integer.toString(effectiveLayers(draft.content.getAsJsonObject("arena"),n));}
                    catch(IllegalArgumentException e){before="未通过";}
                    int after=effectiveLayers(data.getAsJsonObject("arena"),n);
                    layers.add(n+"人:"+before+"→"+after);
                }
                drafts.put(id,new Draft(p.hash(),data));
                return "已修改草稿，"+preview+"，层数 "+layers+"，save 生效";
            }
            if(op.equals("validate")) return "校验通过";
            Path temp=Files.createTempFile(dir,"draft-",".tmp");
            try {
                Files.write(temp,output);
                Files.copy(path,path.resolveSibling(path.getFileName()+".bak"),StandardCopyOption.REPLACE_EXISTING);
                Files.move(temp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } finally {Files.deleteIfExists(temp);}
            publish(changed);
            drafts.remove(id);
            return "已保存并重载 "+id+" "+updated.hash().substring(0,12);
        } catch(Exception e) {return "编辑失败 "+reason(e);}
    }
}

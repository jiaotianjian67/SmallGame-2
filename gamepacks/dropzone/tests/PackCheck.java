package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;
import java.security.MessageDigest;
import static io.github.jiaotianjian67.smallgame.Api.*;

public final class PackCheck {
    static final class Sink implements Effects {
        final Set<Pos> cells=new HashSet<>();
        public void block(Pos p,String material){
            assert material.equals("minecraft:orange_wool") && cells.add(p);
        }
        public void particle(Pos p){}
    }

    static void pool(Pack pack,Room.Mode mode,int n){
        var ids=new ArrayList<UUID>();
        for(int i=0;i<n;i++) ids.add(new UUID(0,i+1));
        var g=new Game(pack,ids,0,1,mode);
        var l=g.landing;
        var b=g.board();
        ArenaGeometry.validate(b);
        assert b.cells().size()==121+8*Math.max(3,(n+1)/2) && new HashSet<>(b.starts()).size()==n;
        int lives=switch(mode.id()){case "classic"->3; case "one"->1; case "race"->-1; default->throw new AssertionError();};
        var sink=new Sink();
        var feet=new HashMap<UUID,Foot>();
        for(UUID id:ids){
            assert l.player(id).lives==lives && l.player(id).due==100;
            l.turn(id,2);
            feet.put(id,new Foot(.5,41,-5.5,true));
        }
        g.tick(1,feet,sink);
        assert l.spawn(0).z()==6 && l.player(ids.getFirst()).due==100;
        var hud=new HashMap<String,String>();
        g.fields(ids.getFirst()).forEach(f->hud.put(f.id(),f.value()));
        assert hud.size()==8 && hud.get("side").equals("南") && hud.get("remaining").equals("121");
        for(int i=0;i<121;i++){
            double x=i%11-4.5,z=i/11-4.5;
            feet.replaceAll((id,old)->new Foot(x,2,z,false));
            g.tick(2+2*i,feet,sink);
            feet.replaceAll((id,old)->new Foot(x,1,z,true));
            g.tick(3+2*i,feet,sink);
            assert sink.cells.contains(new Pos(i%11-5,0,i/11-5));
            assert sink.cells.size()==i+1 && l.round.remaining()==120-i;
            assert g.done()==(i==120);
            for(UUID id:ids) assert l.player(id).points==i+1;
        }
        assert g.champions.size()==(n==1?0:n);
    }

    static void sides(Pack pack,Room.Mode mode,int n){
        var ids=new ArrayList<UUID>();
        for(int i=0;i<n;i++) ids.add(new UUID(0,i+1));
        var g=new Game(pack,ids,0,1,mode);
        var l=g.landing;
        var feet=new HashMap<UUID,Foot>();
        var sink=new Sink();
        for(int side=0;side<4;side++){
            for(int i=0;i<n;i++){
                Pos p=l.spawn(i);
                feet.put(ids.get(i),new Foot(p.x()+.5,41,p.z()+.5,true));
                l.turn(ids.get(i),side);
            }
            g.tick(side+1,feet,sink);
            var seen=new HashSet<Pos>();
            for(int i=0;i<n;i++){
                Pos p=l.spawn(i);
                int depth=switch(side){case 0 -> -p.z();case 1 -> p.x();case 2 -> p.z();default -> -p.x();};
                assert (depth==6 || depth==7) && p.y()==40 && seen.add(p);
                assert g.board().cells().containsKey(p) && l.player(ids.get(i)).due==100;
            }
        }
    }

    // Exercise optional fields in a separate temporary ZIP, preserving the candidate's eight fields.
    static void alternate(Path file,Packs loader,Pack original)throws Exception{
        var json=original.data().deepCopy();
        var fields=json.getAsJsonObject("views").getAsJsonArray("fields");
        String[] extra={"rank","streak","sequence"};
        for(int i=0;i<3;i++) fields.get(i+1).getAsJsonObject().addProperty("id",extra[i]);
        try(var zip=new java.util.zip.ZipOutputStream(Files.newOutputStream(file))){
            for(String part:List.of("manifest","arena","rules","views")){
                zip.putNextEntry(new java.util.zip.ZipEntry(part+".json"));
                zip.write(json.get(part).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        var status=loader.reload();
        var alt=loader.all().get("dropzone");
        assert alt!=null && !alt.hash().equals(original.hash()):status;
        UUID a=new UUID(0,1),b=new UUID(0,2);
        for(var mode:Room.modes(alt)){
            var g=new Game(alt,List.of(a,b),0,1,mode);
            var sink=new Sink();
            var idle=new Foot(.5,41,-5.5,true);
            g.tick(1,Map.of(a,new Foot(.5,2,.5,false),b,idle),sink);
            g.tick(2,Map.of(a,new Foot(.5,1,.5,true),b,idle),sink);
            for(UUID id:List.of(a,b)){
                var hud=new HashMap<String,String>();
                g.fields(id).forEach(f->hud.put(f.id(),f.value()));
                assert hud.get("rank").equals(id.equals(a)?"1":"2");
                assert hud.get("streak").equals(id.equals(a)?"1":"0");
                assert hud.get("sequence").equals(id.equals(a)?"2":"1");
            }
        }
    }

    static void timeout(Pack pack,Room.Mode mode){
        UUID id=new UUID(0,1);
        var g=new Game(pack,List.of(id),0,1,mode);
        var sink=new Sink();
        int end=switch(mode.id()){case "classic"->300;case "one"->100;default->1800;};
        for(int t=1;t<=end;t++){
            g.tick(t,Map.of(id,new Foot(.5,41,-5.5,true)),sink);
            assert g.done()==(t==end);
        }
        assert g.landing.player(id).points==0;
    }

    static void copy(Path source,Path dest) throws Exception {
        var data=Files.readAllBytes(source);
        var sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        assert Files.readAllLines(source.resolveSibling("SHA256SUMS.txt")).contains(sha+"  "+source.getFileName());
        Files.write(dest.resolve(source.getFileName()),data,StandardOpenOption.CREATE_NEW);
    }

    public static void main(String[] args)throws Exception{
        if(!PackCheck.class.desiredAssertionStatus()) throw new IllegalStateException("-ea");
        Path root=Path.of(args[0]),dir=Files.createDirectory(root.resolve("packs"));
        try(var entries=Files.newDirectoryStream(Path.of(args[1]),"*.zip")){
            for(Path file:entries) copy(file,dir);
        }
        var loader=new Packs(root);
        String msg=loader.reload();
        var originals=new HashMap<>(loader.all());
        assert originals.size()==7:msg;
        copy(Path.of(args[2]),dir);
        msg=loader.reload();
        if(args.length==4 && args[3].equals("reject")){
            assert loader.all().equals(originals) && msg.contains("缺少必需能力"):msg;
            System.out.println("PASS unsupported core rejects; original 7 preserved");
            return;
        }
        var pack=loader.all().get("dropzone");
        assert pack!=null && loader.all().size()==8:msg;
        assert pack.min()==1 && pack.max()==16;
        var modes=Room.modes(pack);
        assert modes.stream().map(Room.Mode::id).toList().equals(List.of("classic","one","race"));
        for(var mode:modes){
            for(int n=1;n<=16;n++){ pool(pack,mode,n); sides(pack,mode,n); }
            timeout(pack,mode);
        }
        Files.writeString(dir.resolve("dropzone.zip"),"invalid");
        loader.reload();
        assert loader.all().get("dropzone").hash().equals(pack.hash());
        alternate(dir.resolve("dropzone.zip"),loader,pack);
        Files.delete(dir.resolve("dropzone.zip"));
        loader.reload();
        assert loader.all().equals(originals);
        System.out.println("PASS 7+1 packs; 48 pools; 192 side changes; optional HUD; 3 deadlines; reload fallback + removal");
    }
}

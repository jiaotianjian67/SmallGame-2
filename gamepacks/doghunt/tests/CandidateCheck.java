package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;

final class CandidateCheck {
    static void motion(){
        int changes=0;
        for(int seed=0;seed<64;seed++){
            var pace=new TargetRules.Pace(seed);
            double previous=1;
            for(int tick=0;tick<1800;tick++){
                double value=pace.scale(tick);
                assert value>=.85 && value<=1.20;
                if(tick==pace.started){
                    assert pace.next-tick>=15 && pace.next-tick<=35;
                    assert Math.abs(value-previous)<1e-9;
                    if(pace.from!=pace.target)changes++;
                }
                if(tick-pace.started>=6)assert Math.abs(value-pace.target)<1e-9;
                previous=value;
            }
        }
        assert changes>3000;
        for(int age=0;age<=6;age++){
            double y=TargetRules.Pace.height(age);
            assert Math.abs(y-TargetRules.Pace.height(6-age))<1e-9;
            assert Math.abs(y-new double[]{0,1./3,8./15,.6,8./15,1./3,0}[age])<1e-9;
        }
        System.out.println("OFFLINE pace changes="+changes+" jump curve PASS");
    }
    static void start(Api.Pack pack,String mode,int n){
        Room room=new Room(pack,1);
        UUID lead=new UUID(113,1);
        room.add(lead,"T1",pack);
        assert !room.pvp() && room.selectedMode().id().equals("classic");
        room.selectMode(lead,mode);
        boolean team=mode.equals("team"), solo=mode.equals("solo");
        assert room.minimum()==(team?2:1) && room.maximum()==(solo?1:16);
        for(int i=2;i<=n;i++)room.add(new UUID(113,i),"T"+i,pack);
        for(var id:room.members.keySet())room.ready(id,true,1);
        assert room.countdown==101;
        room.begin(room.countdown);
        var m=room.game.targets;
        var spec=m.settings;
        assert spec.reachTenths()==40 && spec.pickPercent()==300 && spec.wander() && spec.terrainWalk();
        assert m.seats.size()==n && room.game.board().cells().size()==1193;
        assert spec.perSeat()==4 && spec.duration()==1800 && spec.cooldown()==6;
        assert spec.interval()==20 && spec.rushTicks()==300 && spec.rushInterval()==10;
        assert spec.grouping().equals(team?"pairs":solo?"solo":"individual");
        boolean party=mode.equals("party"), gold=mode.equals("gold");
        assert spec.events().size()==(party?7:0);
        var names=spec.templates().stream().map(TargetMatch.Template::name).toList();
        assert names.equals(gold?List.of("黄金 NChacker"):EffectsCheck.labels.subList(0,party?9:4));
        int[] points=party?new int[]{1,2,3,10,5,0,-2,-3,2}:gold?new int[]{10}:new int[]{1,2,3,10};
        for(int i=0;i<points.length;i++)assert spec.templates().get(i).points()==points[i];
        assert room.game.fields(lead).stream().anyMatch(f->f.id().equals("points"));
        room.finish();
    }
    public static void main(String[] args)throws Exception{
        if(!CandidateCheck.class.desiredAssertionStatus())throw new AssertionError();
        if(args[0].equals("EffectsCheck")){
            motion();
            int[] colors={-1,0xFF99BA,0x00C8BE,0xFFD020,0xFF28DC,0x50DB38,0x99DAFF,0xE32A22,0x783CC5};
            int[] babies=new int[2];
            DogModesCheck.inspect=s->{
                assert !s.nativeBaby();
                assert s.entityScale()==(s.baby()?.5:s.scalePercent()/100.0);
                if(s.baby())babies[0]++;
                assert s.agile() && s.armorColor()==colors[EffectsCheck.labels.indexOf(s.name())]:s;
            };
            EffectsCheck.main(args);
            var restored=new Packs(Path.of("."));
            restored.reload();
            var legacy=restored.all().get("doghunt");
            assert legacy.version().equals("1.0.1");
            DogModesCheck.inspect=s->{
                assert !s.agile() && s.armorColor()==-1;
                assert s.nativeBaby()==s.baby() && s.entityScale()==1;
                if(s.baby())babies[1]++;
            };
            DogModesCheck.play(legacy,Room.modes(legacy).getFirst(),4);
            assert babies[0]>0 && babies[1]>0;
            System.out.println("OFFLINE armored half-scale="+babies[0]+" restored native babies="+babies[1]);
            return;
        }
        var loader=new Packs(Path.of("."));
        String report=loader.reload();
        var old=Map.copyOf(loader.all());
        assert old.size()==5 && !old.containsKey("doghunt"):report;
        var dest=Path.of("packs/doghunt.zip");
        if(args[0].equals("rc14")||args[0].equals("rc8")||args[0].equals("rc43")||args[0].equals("rc47")){
            Files.copy(Path.of("legacy.zip"),dest);
            loader.reload();
            var previous=loader.all().get("doghunt");
            assert previous.version().equals(args[0].equals("rc14")?"1.3.0":args[0].equals("rc8")?"1.2.0":args[0].equals("rc47")?"1.1.0":"1.0.1");
            Files.copy(Path.of("town.zip"),dest,StandardCopyOption.REPLACE_EXISTING);
            report=loader.reload();
            assert report.contains("失败 1") && loader.all().get("doghunt").hash().equals(previous.hash()):report;
            System.out.println("OFFLINE "+args[0]+" retains "+previous.version());
            return;
        }
        Files.copy(Path.of("town.zip"),dest);
        report=loader.reload();
        if(args[0].equals("rc40")){
            assert report.contains("arena:enclosure") && loader.all().equals(old):report;
            System.out.println("OFFLINE rc.40 refuses candidate, five retained");
            return;
        }
        var pack=loader.all().get("doghunt");
        assert pack!=null && loader.all().size()==6:report;
        assert pack.hash().equalsIgnoreCase(args[1]) && pack.version().equals(args[2]);
        assert pack.alias().equals("doghunt") && pack.min()==1 && pack.max()==16;
        int runs=0;
        for(String mode:List.of("classic","party","team","gold","solo")){
            for(int n=1;n<=16;n++){
                if(mode.equals("team") && n==1 || mode.equals("solo") && n>1) continue;
                start(pack,mode,n);
                runs++;
            }
        }
        assert runs==64;
        Files.writeString(dest,"invalid");
        report=loader.reload();
        assert report.contains("失败 1") && loader.all().get("doghunt").hash().equals(pack.hash());
        Files.copy(Path.of("prior.zip"),dest,StandardCopyOption.REPLACE_EXISTING);
        loader.reload();
        var restoredPack=loader.all().get("doghunt");
        assert restoredPack.version().equals("1.1.0");
        var classic=Room.modes(restoredPack).getFirst();
        assert PickingBaseline.capture(restoredPack,classic,CaptureRound.Button.ATTACK,2,true);
        assert !PickingBaseline.capture(restoredPack,classic,CaptureRound.Button.ATTACK,2.001,true);
        Files.delete(dest);
        loader.reload();
        assert old.equals(loader.all());
        System.out.println("OFFLINE 64 Room activations, hash lock and rollback PASS");
    }
}

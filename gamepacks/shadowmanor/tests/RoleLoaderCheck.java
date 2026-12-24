package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import java.util.*;

public class RoleLoaderCheck {
    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
    static Map<String,String> hashes(Packs packs) {
        var result = new TreeMap<String,String>();
        packs.all().forEach((key,pack)->result.put(key,pack.hash()));
        return result;
    }
    public static void main(String[] args) throws Exception {
        Path base = Path.of(args[0]);
        String id = "shadowmanor";
        Path dest = base.resolve("packs/shadowmanor.zip");
        var packs = new Packs(base);
        String status = packs.reload();
        var original = hashes(packs);
        check(original.size()==10 && !original.containsKey(id),status);
        Files.copy(base.resolve("previous.zip"),dest);
        status=packs.reload();
        var previous=hashes(packs);
        check(previous.size()==11&&previous.containsKey(id),status);
        Files.copy(base.resolve("valid.zip"),dest,StandardCopyOption.REPLACE_EXISTING);
        status = packs.reload();
        var accepted = hashes(packs);
        check(accepted.size()==11 && accepted.containsKey(id),status);
        check(!status.contains("失败"),status);
        boolean legacy=args.length==2&&args[1].equals("party.zip");
        check(previous.equals(accepted)==legacy,"unexpected release hash");
        previous.forEach((key,value)->{if(!key.equals(id))check(value.equals(accepted.get(key)),key);});
        var cold = new Packs(base);
        status = cold.reload();
        check(hashes(cold).equals(accepted),status);
        var plan = RolePlan.read(cold.all().get(id));
        check(plan.modes().containsKey("party")!=legacy,"party mode registration");
        check(plan.modes().get("classic").minimum()==4 && plan.modes().get("double").minimum()==8,"min");
        check(!plan.blockUse() && "你被神秘黑魔法杀死".equals(plan.waterDeath()),"environment");
        check(plan.clock().equals(new RolePlan.Clock(200,100,100,8200,200)),"time");
        check(plan.pursuit().swordDelay()==200 && plan.pursuit().compassTicks()==1200 && plan.pursuit().bladeCost()==10,"pursuit");
        check(plan.maps().pool().equals("manor_full") && plan.maps().voteTicks()==200 && plan.maps().choices()==3,"pool");
        check(plan.field().equals(new RolePlan.Field(600,50,true)),"field");
        int[][] tiers = {{1,6,1,12},{5,10,2,20},{9,14,3,28},{13,18,4,36},{17,24,5,48}};
        for(int n=1;n<=24;n++){
            var band = plan.drops().forCount(n);
            int[] v = tiers[Math.min(4,(n-1)/4)];
            check(band.equals(new RolePlan.Band(v[0],v[1],v[2],v[3])),"tier "+n);
        }
        for(int i=1;i<args.length;i++){
            Files.copy(base.resolve(args[i]),dest,StandardCopyOption.REPLACE_EXISTING);
            status = packs.reload();
            check(status.contains("失败") && hashes(packs).equals(accepted),args[i]+" hot "+status);
            var fresh = new Packs(base);
            status = fresh.reload();
            check(status.contains("失败") && hashes(fresh).equals(original),args[i]+" cold "+status);
        }
        Files.copy(base.resolve("previous.zip"),dest,StandardCopyOption.REPLACE_EXISTING);
        status=packs.reload();
        check(!status.contains("失败") && hashes(packs).equals(previous),status);
        Files.delete(dest);
        status = packs.reload();
        check(hashes(packs).equals(original),status);
        Files.copy(base.resolve("valid.zip"),dest);
        status = packs.reload();
        check(hashes(packs).equals(accepted),status);
        System.out.println("PASS 11 packs, 4/8 minima, 24 counts, "+(args.length-1)+" cold/hot negatives, rollback");
    }
}

package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import static io.github.jiaotianjian67.smallgame.RoleRound.Role.*;

/** Actual plan, eligibility and geometry checks. No player connection or live level. */
public class RejoinCoreCheck {
    private static RolePlan policies(Path src) throws Exception {
        var packs = new Packs(Path.of("."));
        var log = packs.reload();
        var original = packs.all().get("shadowmanor");
        assert original != null && original.grace() == 15 : log;
        var legacy = RolePlan.read(original);
        assert !legacy.retainFigure() && legacy.disconnectUntil(200, 15, true) == 500;
        var data = new JsonObject();
        for (String key : List.of("manifest","arena","rules","views"))
            data.add(key, Schema.parse(Files.readString(src.resolve(key + ".json"))));
        var pack = Schema.validate(data, "0".repeat(64));
        var plan = RolePlan.read(pack);
        assert plan.retainFigure() && pack.grace() == 15;
        assert plan.disconnectUntil(200, pack.grace(), false) == 500;
        assert plan.disconnectUntil(200, pack.grace(), true) == Long.MAX_VALUE;
        var edited = data.deepCopy();
        var rules = edited.getAsJsonObject("rules");
        rules.addProperty("retainFigure", false);
        assert !RolePlan.read(Schema.validate(edited, "1".repeat(64))).retainFigure();
        for (String invalid : List.of("1", "\"true\"", "null", "{}", "[]")) {
            rules.add("retainFigure", com.google.gson.JsonParser.parseString(invalid));
            try {
                Schema.validate(edited, "2".repeat(64));
                throw new AssertionError(invalid);
            } catch (IllegalArgumentException rejected) {
                assert rejected.getMessage().contains("retainFigure") : rejected;
            }
        }
        assert !legacy.retainFigure();
        return plan;
    }

    private static int rounds(RolePlan plan) {
        int count = 0;
        for (String mode : List.of("classic", "double", "party")) {
            for (int n = mode.equals("double") ? 8 : 4; n <= 24; n++) {
                var ids = IntStream.range(0,n).mapToObj(i -> new UUID(211,i)).toList();
                for (int seed = 0; seed < 64; seed++) {
                    var r = new RoleRound(plan, mode, ids, new Random(seed), Map.of());
                    var k = ids.stream().filter(i -> r.role(i) == ATTACKER).findFirst().orElseThrow();
                    var d = ids.stream().filter(i -> r.role(i) == INVESTIGATOR).findFirst().orElseThrow();
                    var c = ids.stream().filter(i -> r.role(i) == CIVILIAN).toList();
                    r.begin(200);
                    for (int i=0; i<19; i++) assert r.collect(d);
                    long until = plan.disconnectUntil(r.tick, 15, r.alive(d));
                    for (long t : List.of(500L, 1401L, r.end()-1)) {
                        r.begin(t);
                        assert t < until && r.settle().isEmpty() && r.alive(d);
                        assert r.gold(d) == 9 && r.arrows(d) == 2;
                    }
                    assert r.melee(k,d,2) && !r.melee(k,d,2);
                    assert r.settle().equals(List.of(d)) && !r.alive(d);
                    assert !r.visible(d,k) && !r.collect(d) && !r.launch(d);
                    assert r.inherit(c.getFirst(),d) && r.arrows(c.getFirst()) == 2;
                    assert !r.inherit(c.getLast(),d);
                    r.begin(r.end());
                    r.settle();
                    assert r.outcome == RoleRound.Outcome.DEFENDERS;
                    count++;
                }
            }
        }
        return count;
    }

    public static void main(String[] args) throws Exception {
        if (!RejoinCoreCheck.class.desiredAssertionStatus()) throw new IllegalStateException("需要 -ea");
        var plan = policies(Path.of(args[0]));
        int runs = rounds(plan);
        assert runs == 3776;
        System.out.println("old/default/false, retained, invalid=5, rounds=" + runs);
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var root = Path.of(args[1]);
        int total = 0, outside = 0;
        for (String id : List.of("sm_frost","sm_gull","sm_homes","sm_market","sm_surf","sm_wave")) {
            var maps = root.resolve("maps");
            var copy = MapLibrary.compile(id, Files.readString(maps.resolve(id+".properties")),
                Projection.read(root.resolve("templates/"+id+".litematic")), MapWater.read(maps,id));
            assert copy.large() && !copy.starts().isEmpty();
            for (var p : copy.starts()) {
                var floor = BlockPos.containing(p.getX()+.5, p.getY()+1, p.getZ()+.5).below();
                assert copy.allowsFoot(floor) : id;
                if (Math.max(Math.abs(p.getX()+.5), Math.abs(p.getZ()+.5)) >= 64) outside++;
                total++;
            }
            var b = copy.wet().bounds;
            assert !copy.allowsFoot(b.low().west(2)) && !copy.allowsFoot(b.high().east(2));
            assert !copy.allowsFoot(b.low().north(2)) && !copy.allowsFoot(b.high().south(2));
            assert !copy.allowsFoot(b.low().below(3)) && !copy.allowsFoot(b.high().above(9));
            var at = copy.starts().getFirst();
            var exclude = new MapMarkers.Zone(MapMarkers.Area.EXCLUDE,at,at);
            var blocked = new MapLibrary.Copy(copy.entry(),copy.blocks(),new MapMarkers(List.of(),List.of(exclude)),
                copy.starts(),copy.pickups(),copy.spectator(),copy.locked(),copy.devices(),copy.wet(),true,copy.geometry());
            assert !blocked.allowsFoot(at) && copy.allowsFoot(at);
            System.out.println(id+" starts="+copy.starts().size());
        }
        System.out.println("eligible="+total+", outside old limit="+outside+", rejected=42");
    }
}

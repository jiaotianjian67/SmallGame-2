package io.github.jiaotianjian67.smallgame;

import java.nio.file.*;
import com.google.gson.JsonObject;
import java.util.*;
import java.util.stream.IntStream;
import static io.github.jiaotianjian67.smallgame.RoleRound.Role.*;

/** Compare the archived ZIP with new JSON through actual RolePlan and RoleRound. */
public class InteractionCheck {
    private static void collect(RoleRound round, UUID player, int n) {
        for (int i = 0; i < n; i++) assert round.collect(player);
    }

    public static void main(String[] args) throws Exception {
        if (!InteractionCheck.class.desiredAssertionStatus()) throw new IllegalStateException("需要 -ea");
        var packs = new Packs(Path.of("."));
        var log = packs.reload();
        assert packs.all().containsKey("shadowmanor") : log;
        var legacy = RolePlan.read(packs.all().get("shadowmanor"));
        var data = new JsonObject();
        for (String name : List.of("manifest", "arena", "rules", "views"))
            data.add(name, Schema.parse(Files.readString(Path.of(args[0], name + ".json"))));
        var plan = RolePlan.read(Schema.validate(data, "0".repeat(64)));
        assert !legacy.pursuit().bladeUnlock() && plan.pursuit().bladeUnlock() && plan.retainFigure();
        ManorRoundCheck.verify(plan);
        PartyCheck.verify(plan);
        for (var invalid : List.of("false", "1", "\"true\"", "null", "{}", "[]")) {
            var bad = data.deepCopy();
            bad.getAsJsonObject("rules").getAsJsonObject("pursuit").add("bladeUnlock",
                com.google.gson.JsonParser.parseString(invalid));
            try {
                Schema.validate(bad, "1".repeat(64));
                throw new AssertionError(invalid);
            } catch (IllegalArgumentException rejected) {
                assert rejected.getMessage().contains("bladeUnlock") : rejected;
            }
        }
        var missing = data.deepCopy();
        assert missing.getAsJsonObject("manifest").getAsJsonArray("requires")
            .remove(new com.google.gson.JsonPrimitive("rules:blade_unlock"));
        try {
            Schema.validate(missing, "2".repeat(64));
            throw new AssertionError("missing rules:blade_unlock");
        } catch (IllegalArgumentException rejected) {
            assert rejected.getMessage().contains("能力") : rejected;
        }
        for (String field : List.of("bladeCost", "swordDelay")) {
            var bad = data.deepCopy();
            var pursuit = bad.getAsJsonObject("rules").getAsJsonObject("pursuit");
            pursuit.addProperty(field, pursuit.get(field).getAsInt() - 1);
            try {
                Schema.validate(bad, "3".repeat(64));
                throw new AssertionError(field);
            } catch (IllegalArgumentException rejected) {
                assert rejected.getMessage().contains("bladeUnlock") : rejected;
            }
        }
        var cooldowns = new TreeMap<Integer, Integer>();
        int runs = 0;
        for (var mode : List.of("classic", "double", "party")) {
            for (int n = mode.equals("double") ? 8 : 4; n <= 24; n++) {
                var seats = IntStream.range(0, n).mapToObj(i -> new UUID(207, i)).toList();
                var names = new HashMap<UUID, String>();
                seats.forEach(id -> names.put(id, "[" + id.getLeastSignificantBits() + "]"));
                for (int seed = 0; seed < 64; seed++) {
                    var r = new RoleRound(plan, mode, seats, new Random(seed), Map.of());
                    var k = seats.stream().filter(id -> r.role(id) == ATTACKER).findFirst().orElseThrow();
                    var d = seats.stream().filter(id -> r.role(id) == INVESTIGATOR).findFirst().orElseThrow();
                    var people = seats.stream().filter(id -> r.role(id) == CIVILIAN).toList();
                    var victim = people.getFirst();
                    var heir = people.getLast();
                    var old = new RoleRound(legacy, mode, seats, new Random(seed), Map.of());
                    old.begin(200);
                    collect(old, k, 20);
                    assert old.gold(k) == 20 && old.charge(k);
                    old.begin(220);
                    assert old.launch(k) && old.gold(k) == 10;
                    old.impact(k, null);
                    old.begin(379);
                    assert !old.charge(k);
                    old.begin(380);
                    assert old.charge(k);

                    r.begin(200);
                    collect(r, k, 9);
                    assert r.gold(k) == 9 && !r.unlocked(k) && !r.charge(k);
                    if (mode.equals("party")) {
                        assert r.buy(k, RoleShop.Good.SPEED) && r.gold(k) == 7;
                        collect(r, k, 2);
                        assert !r.unlocked(k) && !r.charge(k);
                    }
                    assert r.collect(k) && r.gold(k) == 0 && r.unlocked(k);
                    for (var other : seats) if (!other.equals(k)) assert !r.unlocked(other);
                    assert r.charge(k);
                    r.begin(219);
                    assert !r.launch(k);
                    r.cancelCharge(k);
                    r.begin(220);
                    assert !r.launch(k) && r.gold(k) == 0 && r.bladeRemaining(k) == 0;
                    assert r.charge(k) && !r.charge(k);
                    r.begin(239);
                    assert !r.launch(k);
                    r.begin(240);
                    assert r.launch(k) && !r.launch(k) && r.gold(k) == 0 && r.bladeRemaining(k) == 300;
                    for (var other : seats) if (!other.equals(k) && r.role(other) == ATTACKER) {
                        collect(r, other, 10);
                        assert r.unlocked(other) && r.charge(other) && r.bladeRemaining(other) == 0;
                        r.cancelCharge(other);
                    }
                    r.impact(k, victim);
                    assert r.settle().equals(List.of(victim));
                    assert !r.visible(victim, k) && r.reveal(names).isEmpty();
                    int elapsed = 0;
                    do {
                        r.begin(240 + ++elapsed);
                        assert elapsed <= 300 : "十五秒后仍无法蓄力";
                        assert r.bladeRemaining(k) == 300 - elapsed;
                    } while (!r.charge(k));
                    cooldowns.merge(elapsed, 1, Integer::sum);
                    r.begin(560);
                    assert r.launch(k) && r.gold(k) == 0;
                    r.impact(k, null);
                    collect(r, k, 10);
                    assert r.gold(k) == 10 && r.unlocked(k);

                    // In alternate rounds the detective drops either an empty bow or two arrows.
                    if (seed % 2 == 0) {
                        assert r.launch(d);
                        r.impact(d, null);
                    } else collect(r, d, 10);
                    collect(r, heir, 19);
                    assert r.arrows(heir) == 1 && r.gold(heir) == 9;
                    r.begin(661);
                    assert r.bladeRemaining(k) == 199 && !r.charge(k);
                    assert r.arrows(d) == 2 * (seed % 2);
                    assert r.melee(k, d, 1, 13) && r.settle().equals(List.of(d));
                    assert !r.visible(d, k) && !r.visible(victim, k) && r.reveal(names).isEmpty();
                    assert !r.inherit(k, d) && !r.inherit(victim, d) && r.inherit(heir, d);
                    assert r.arrows(d) == 0 && r.arrows(heir) == 1 + 2 * (seed % 2);
                    assert r.gold(heir) == 9 && r.collect(heir) && r.gold(heir) == 0;
                    assert r.arrows(heir) == 2 + 2 * (seed % 2);
                    for (var other : people) assert !r.inherit(other, d);
                    r.begin(r.end());
                    assert r.reveal(names).isEmpty();
                    r.settle();
                    assert r.reveal(names).contains(names.get(k));
                    var next = new RoleRound(plan, mode, seats, new Random(seed), Map.of());
                    next.begin(199);
                    assert !next.unlocked(k) && next.bladeRemaining(k) == 0;
                    collect(next, k, 10);
                    assert !next.charge(k);
                    next.begin(200);
                    assert next.charge(k);
                    next.begin(220);
                    assert next.launch(k) && next.bladeRemaining(k) == 300;
                    if (seed % 2 == 0) next.leave(k); else next.drown(k);
                    next.settle();
                    assert !next.alive(k) && !next.unlocked(k) && next.bladeRemaining(k) == 0;
                    runs++;
                }
            }
        }
        System.out.println("rounds=" + runs + " cooldownTicks=" + cooldowns);
        assert runs == 3776 && cooldowns.equals(Map.of(300, runs)) : "飞刀应在第 300 刻可再次蓄力";
    }
}

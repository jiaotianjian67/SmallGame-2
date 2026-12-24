package io.github.jiaotianjian67.smallgame;

import com.google.gson.JsonObject;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;
import net.minecraft.ChatFormatting;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import static io.github.jiaotianjian67.smallgame.RoleRound.Role.*;

/** Server rules and component values only. Does not spawn an arrow or connect a player. */
public class ArcheryCheck {
    private static void titlesAndLocator() {
        for (var role : RoleRound.Role.values()) {
            String label = switch (role) {
                case ATTACKER -> "杀手";
                case INVESTIGATOR -> "侦探";
                case CIVILIAN -> "平民";
            };
            var text = RoleRuntime.roleTitle(label, role);
            assert text.getString().equals(label);
            var color = text.getStyle().getColor();
            if (role == CIVILIAN) assert color == null;
            else assert color.getValue() == (role == ATTACKER ? ChatFormatting.RED : ChatFormatting.BLUE).getColor();
        }
        for (var kind : List.of(Attributes.WAYPOINT_TRANSMIT_RANGE, Attributes.WAYPOINT_RECEIVE_RANGE)) {
            var player = new AttributeInstance(kind, ignored -> {});
            var other = new AttributeInstance(kind, ignored -> {});
            other.setBaseValue(48);
            for (double value : new double[]{0, 12.5, 256}) {
                player.setBaseValue(value);
                RoleRuntime.range(player, true);
                RoleRuntime.range(player, true);
                assert player.getValue() == 0 && player.getBaseValue() == value;
                assert player.getPermanentModifiers().isEmpty() && other.getValue() == 48;
                RoleRuntime.range(player, false);
                RoleRuntime.range(player, false);
                assert player.getValue() == value && player.getModifiers().isEmpty();
            }
        }
    }

    private static void collect(RoleRound r, UUID id, int amount) {
        for (int i = 0; i < amount; i++) assert r.collect(id);
    }

    public static void main(String[] args) throws Exception {
        if (!ArcheryCheck.class.desiredAssertionStatus()) throw new IllegalStateException("需要 -ea");
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        assert Arrays.stream(RoleRuntime.class.getDeclaredClasses()).anyMatch(Arrow.class::isAssignableFrom);
        titlesAndLocator();
        var fields = new JsonObject();
        for (String key : List.of("manifest", "arena", "rules", "views"))
            fields.add(key, Schema.parse(Files.readString(Path.of(args[0], key + ".json"))));
        var plan = RolePlan.read(Schema.validate(fields, "1".repeat(64)));
        assert plan.retainFigure();
        int runs = 0, shielded = 0;
        for (String mode : List.of("classic", "double", "party")) {
            for (int n = mode.equals("double") ? 8 : 4; n <= 24; n++) {
                var ids = IntStream.range(0, n).mapToObj(i -> new UUID(207, i)).toList();
                for (int seed = 0; seed < 64; seed++) {
                    var r = new RoleRound(plan, mode, ids, new Random(seed), Map.of());
                    var killer = ids.stream().filter(i -> r.role(i) == ATTACKER).findFirst().orElseThrow();
                    var detective = ids.stream().filter(i -> r.role(i) == INVESTIGATOR).findFirst().orElseThrow();
                    var civilians = ids.stream().filter(i -> r.role(i) == CIVILIAN).toList();
                    var heir = civilians.getFirst();
                    r.begin(200);
                    assert !r.visible(heir, killer) && !r.visible(heir, detective);
                    assert r.launch(detective) && !r.launch(detective);
                    r.failedArrow(detective);
                    r.failedArrow(detective);
                    assert r.arrows(detective) == 1 && r.launch(detective);
                    r.impact(detective, null);
                    r.failedArrow(detective);
                    assert r.bow(detective) && r.arrows(detective) == 0 && !r.launch(detective);
                    collect(r, detective, 10);
                    collect(r, heir, 20);
                    assert r.gold(heir) == 0 && r.arrows(heir) == 2 && r.launch(heir);
                    r.impact(heir, null);
                    assert r.melee(killer, detective, 2) && r.settle().equals(List.of(detective));
                    assert r.inherit(heir, detective) && r.arrows(heir) == 2;
                    if (mode.equals("party")) {
                        collect(r, killer, 8);
                        assert r.buy(killer, RoleShop.Good.CHARM);
                        assert r.launch(heir);
                        r.impact(heir, killer);
                        r.impact(heir, killer);
                        assert r.settle().isEmpty() && r.bag(killer).isEmpty() && r.alive(killer);
                        shielded++;
                    }
                    var target = seed % 2 == 0 ? killer : civilians.getLast();
                    int before = r.arrows(heir);
                    assert r.launch(heir) && r.arrows(heir) == before - 1;
                    r.impact(heir, target);
                    r.impact(heir, heir);
                    r.settle();
                    assert !r.alive(target) && r.alive(heir) == target.equals(killer);
                    runs++;
                }
            }
        }
        assert runs == 3776 && shielded == 1344;
        System.out.println("ArcheryCheck PASS titles=3 ranges=6 rounds=" + runs + " charms=" + shielded);
    }
}

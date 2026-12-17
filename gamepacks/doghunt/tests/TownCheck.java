package io.github.jiaotianjian67.smallgame;

import io.github.jiaotianjian67.smallgame.Api.Pos;
import io.github.jiaotianjian67.smallgame.EnclosedLayout.Rect;
import java.util.*;

final class TownCheck {
    private static final List<Rect> HOUSES = List.of(
        new Rect(-7,-7,-3,-3,4), new Rect(-7,3,-3,7,4),
        new Rect(3,-7,7,-3,4), new Rect(3,3,7,7,4));

    // Sample the 80-cell loop one block inside the outer road edge.
    static Pos point(int i) {
        int u = i % 20 - 10;
        return switch (i / 20) {
            case 0 -> new Pos(u,0,-10);
            case 1 -> new Pos(10,0,u);
            case 2 -> new Pos(-u,0,10);
            default -> new Pos(-10,0,-u);
        };
    }

    static void reject(List<Rect> houses, Pos... starts) {
        try {
            new EnclosedLayout(11,3,houses,List.of(starts));
            throw new AssertionError("Accepted invalid layout " + houses);
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("arena.enclosure")) throw expected;
        }
    }

    public static void main(String[] args) {
        if (!TownCheck.class.desiredAssertionStatus()) throw new AssertionError("use -ea");
        Set<Pos> roads = new HashSet<>(), wide = new HashSet<>(), blocks = new HashSet<>();
        for (int x=-12; x<=12; x++) for (int z=-12; z<=12; z++) {
            int a=Math.abs(x), b=Math.abs(z);
            boolean wall = Math.max(a,b)==12;
            boolean house = a>=3 && a<=7 && b>=3 && b<=7;
            int top = wall ? 3 : house ? 4 : 0;
            for (int y=0; y<=top; y++) blocks.add(new Pos(x,y,z));
            if (top==0) roads.add(new Pos(x,0,z));
            if (a<=10 && b<=10 && (a<=1 || b<=1 || a>=9 || b>=9)) wide.add(new Pos(x,0,z));
        }
        assert roads.size()==429 && wide.size()==245 && blocks.size()==1313;
        for (int n=1; n<=16; n++) {
            List<Pos> starts = new ArrayList<>();
            for (int i=0; i<n; i++) starts.add(point((10 + (80*i)/n) % 80));
            EnclosedLayout town = new EnclosedLayout(11,3,HOUSES,starts);
            assert town.roads.equals(roads) && town.wide.equals(wide);
            assert town.blocks.size()==blocks.size() && blocks.equals(new HashSet<>(town.blocks));
            assert town.spawns.equals(starts) && wide.containsAll(starts);
            for (int i=0; i<n; i++) for (int j=0; j<i; j++) {
                Pos p=starts.get(i), q=starts.get(j);
                int dx=p.x()-q.x(), dz=p.z()-q.z();
                assert dx*dx+dz*dz >= 13;
            }
        }
        Pos origin = new Pos(0,0,0);
        reject(HOUSES, new Pos(3,0,3));
        reject(HOUSES, new Pos(12,0,0));
        reject(HOUSES, origin, origin);
        reject(List.of(HOUSES.getFirst(),HOUSES.getFirst()),origin);
        reject(List.of(new Rect(3,3,9,7,4)),origin);
        System.out.println("OFFLINE town positions PASS 16 layouts, 136 starts, 5 rejections");
    }
}

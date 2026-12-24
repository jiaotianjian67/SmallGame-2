package io.github.jiaotianjian67.smallgame;

import java.util.*;
import java.util.function.Predicate;

/** Stable v1 bit assignments for recognised conflicts only. Append IDs, never reorder. */
final class FairPlay {
    private record Rule(String name,List<String> ids) {
        Rule(String name,String... ids){this(name,List.of(ids));}
    }
    private static final List<Rule> RULES=List.of(
        new Rule("Xaero 世界地图","xaeroworldmap","xaeroplus"),
        new Rule("JourneyMap","journeymap"),
        new Rule("地图与雷达","mapwriter","ftbchunks","antiqueatlas","antique_atlas","bettermap","betterminimap","simpleminimap","minimap","voxelmapupdated","voxelmap_updated","rei_minimap","mapsync"),
        new Rule("投影","litematica","litematica_container_filler","schematica","forgematica"),
        new Rule("打印机","litematica_printer","litematica-printer","litematicaprinter","pwt-litematica-printer-wrapper","pwt-litematica-printer","pwt_litematica_printer","easyplace"),
        new Rule("灵魂出窍","freecam","freecam-mod","free_camera","freecammod","camerautils","tweakeroo","tweakermore"),
        new Rule("辅助显示与实体描边","minihud","entityglow","entity_glow","entityoutliner","entity_highlighter","entityhighlighter","entityesp","entity_esp","espmod")
    );
    static final List<String> IDS=RULES.stream().flatMap(r->r.ids.stream()).toList();
    static final long VALID=(1L<<IDS.size())-1;
    static long mask(Predicate<String> loaded){
        long result=0;
        for(int i=0;i<IDS.size();i++)if(loaded.test(IDS.get(i)))result|=1L<<i;
        return result;
    }
    static String categories(long flags){
        var names=new StringJoiner("、");
        for(var rule:RULES)if((flags&mask(rule.ids::contains))!=0)names.add(rule.name);
        return names.toString();
    }
    static String conflict(Predicate<String> loaded){
        var found=new ArrayList<String>();
        for(var rule:RULES)for(var id:rule.ids)if(loaded.test(id))found.add(rule.name+" ("+id+")");
        return String.join("、",found);
    }
    static boolean blockedChannel(String namespace){
        return namespace.equals("xaeroworldmap")||namespace.equals("journeymap");
    }
    static String warning(String conflict){
        return "PWT · 公平游戏提醒\n本服禁止地图、雷达、自由视角、投影打印及实体描边。\n检测到以下冲突模组，建议停用。默认允许参赛，个别玩法另有限制。\n"+conflict;
    }
    // These flags are parsed from the raw system message by Xaero 26.1.4.
    static final String XAERO="§n§o§m§i§n§i§m§a§p§f§a§i§r§x§a§e§r§o";
    static final String VOXEL="""
        {"minimapAllowed":false,"worldmapAllowed":false,"radarAllowed":false,
         "radarMobsAllowed":false,"radarPlayersAllowed":false,"cavesAllowed":false,
         "waypointsAllowed":false,"deathWaypointAllowed":false,"regionsAllowed":false,
         "markersAllowed":false,"livePlayers":false,"minimapCacheAllowed":false,
         "caveViewAllowed":false,"map3dAllowed":false}
        """;
}

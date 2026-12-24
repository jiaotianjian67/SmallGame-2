package io.github.jiaotianjian67.smallgame;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Original front-view sprites, with colors based on the 26.1.2 entity palettes.
 * Each row is centered. L/M/D are three material tones, A/B accents, K/W ink and light.
 * The upper rows also form the standalone portrait. */
final class MobCharm {
    private static final Identifier ATLAS=Identifier.parse("smallgame:charms/mobs");
    private static final int WHITE=0xfffff8eb,DARK=0xff211f30;
    // Half rows run from the outside edge to the center. Reflect on an even pixel grid.
    private record Sprite(String type,String name,int mid,int a,String head,String body){
        private int mix(int from,int to,int weight){
            int value=0xff000000;
            for(int i=0;i<24;i+=8)value|=((((from>>i)&255)*(100-weight)+((to>>i)&255)*weight)/100)<<i;
            return value;
        }
        int color(char p){
            return switch(p){
                case 'E'->0xff319456;case 'O'->0xffd77718;case 'S'->0xffb9a6a1;
                case '.'->0;case 'M'->mid;case 'L'->mix(mid,WHITE,22);case 'D'->mix(mid,DARK,32);
                case 'A'->a;case 'B'->0xff454376;case 'G'->0xffffbc42;case 'R'->mix(mid,0xffff859b,63);
                case 'W'->WHITE;case 'K'->0xff12101b;
                default->throw new IllegalArgumentException(name+" "+p);
            };
        }
    }
    private static final List<Sprite> sprites=List.of(
        new Sprite("ALLAY","悦灵",0xff28b3e8,0xff78f8ff,"LLLL LMML MLMA WWMM WWMM MRMM MMML DMMD","LL.MML .LAMML .LLDMM ..A.DL ....DD"),
        new Sprite("ARMADILLO","犰狳",0xffb37062,0xff66352e,".DLLL ADMLM AADLL AMDMM AMDMM .WKMD .MRAA .DDKA","..MMLL .MDLML .DMMLM ..DD.D"),
        new Sprite("AXOLOTL","美西螈",0xfff5abcd,0xffd45289,"A...... .AMLLLL AAMLLML .AMMMML .AMKMMM AAMRMLK .ADMMMM ..DDMML","A..LML AAMMML .ADMLL ...DDM ....DA"),
        new Sprite("BAT","蝙蝠",0xff604438,0xffca8b77,"MM.... MRA... MRA... MMLLMM .MMLML .MWKMM .DDMMD .DDWKK","LL.MML .LAMML .LLDMM ..A.DL ....DD"),
        new Sprite("BEE","蜜蜂",0xfff7ca46,0xff54301b,".A.... ..A... .MLLLL .LLLLM .KWMML .KKMLM .MRRMD .DDDDD",".WLAMA WWMLMA ..AAMM ..DKDK"),
        new Sprite("BLAZE","烈焰人",0xfff6b12a,0xfffff481,"LLAM MLML MMML WKKM MMLA MLKK AMMM DMLD",".G.ML M.MAD .A.GM G.M.A ..D.."),
        new Sprite("BOGGED","沼骸",0xff7c9984,0xff994137,".A... AALML MLMDA MAMML MKKMM DKKMK DMMKK DKKKK DMDDM",".D.LLM .M.DDM .D.LLM .D.DMD ..D.. ..M.."),
        new Sprite("BREEZE","旋风人",0xff7188be,0xffbbe7ff,"..LML LLLMM MAAAM DMMMD MGAAM MMLMM DDMMM .MAAM",".MLLMM ..DDDA .AAMML ..DLML ....DA"),
        new Sprite("CAMEL","骆驼",0xffdba65d,0xff73452e,".M.... .AMLLL .MMLLM .MWKMM .MMLLD ..MLLL ..DAKD ..DDMM",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("CAMEL_HUSK","尸壳骆驼",0xff967755,0xff493d2d,".M.... .AALLL .AMLMM .MKKMM .MMLLD ..MLLL ..DAKD ..DDMM",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("CAT","猫",0xffeda232,0xffffead1,".M.... .MR... .MRMLD .MLMMD .MKKLM .MWKAA DMRWWS .DAAAD",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("CAVE_SPIDER","洞穴蜘蛛",0xff32626b,0xfff55355,"..MLMM .MMLLM .AMMMA AAMMMA .MAAAM .MAAAM .DDMDK ..WDWD","DM.MDL .DMMML DM.DML .D.MMD D....D"),
        new Sprite("CHICKEN","鸡",0xffe9ebed,0xffe63d36,"..A. ..AA .LLL .MLM .KMM .MGG .MGO ..AA",".LAA .LLM .DMM ..G. ..G."),
        new Sprite("COD","鳕鱼",0xffad926a,0xffead1aa,"...M.. ..LMLL .AMLMM AMWKML .AMMML ..DAAA","A..LML AAMMML .ADMLL ...DDM ....DA"),
        new Sprite("COPPER_GOLEM","铜傀儡",0xffcd704b,0xff83c4a2,"...GG ...DD .LMLA .LMLM ADKKK .WEMM .MMLD .DDLD",".MLLML .DMLAA .MMLML .D.DMD ..M.D. ..D..."),
        new Sprite("COW","牛",0xff624534,0xffe4e0d5,"AD.... .MLAAL .MLAAM .WKMMA .KMMMA .MMSSS .MAKDS .DDSSS",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("CREAKING","嘎枝",0xff77706c,0xffff922d,".D.... .L.D.. .MLLMD .MMLMD .DAAMA .MADAD .DMMMD .DLDAD",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("CREEPER","苦力怕",0xff6dbe52,0xff337738,"MLMD MDML MKKM LKKM LMMK DMKK MMKK LDKM",".MLDM .MMDM .DMLM .MLMD MLDM. DMMK. KKKK."),
        new Sprite("DOLPHIN","海豚",0xff809bb6,0xffe2edf7,"...LMM ..LMLM ..MLML .MWKMM MDMMLL ..DAAA ...DAA","A..LML AAMMML .ADMLL ...DDM ....DA"),
        new Sprite("DONKEY","驴",0xff86796e,0xffc2b5a8,"MM... MA... MA... MDLLD .MMMD .WKMM .MMLM .DAKD .DAAA",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("DROWNED","溺尸",0xff4c837c,0xff94efdc,"MLMW LMMD DLML MWWM MDML MLDD DLWD DDMM","MMMAA DDMAA ..AAA ..BBB ..BBB ..D.."),
        new Sprite("ELDER_GUARDIAN","远古守卫者",0xffc6bd9e,0xff76688a,"..A... .ALLLA .LMALM AAMWWW .MWWRK AAMWWW .DAMML .A.DDA","A..LML AAMMML .ADMLL ...DDM ....DA"),
        new Sprite("ENDERMAN","末影人",0xff302736,0xffdb7dfa,"MMML MMMD DMMM MMMD AWAM MDMM MMMD DDDM",".ADMMD .M.MMD .M.DMD .D.DDD .D.D.. .D.D.. ...K.."),
        new Sprite("ENDERMITE","末影螨",0xff553f65,0xffe98aff,".A... ..MLM .MMLD AMAAM .DMMM .DDDK","DM.MDL .DMMML DM.DML .D.MMD D....D"),
        new Sprite("ENDER_DRAGON","末影龙",0xff393640,0xffd68cfc,".L..... .M..L.. .DMLLMM ..MLMLM ..AWAAM .DDMMMM ..MMDMM ..DLDKM ..DKKKK","LL.MML .LAMML .LLDMM ..A.DL ....DD"),
        new Sprite("EVOKER","唤魔者",0xff9a9b8f,0xffe3b556,"LMLL MMMM MLMM DKKK WEKM MMMD DMLD DDLD ..DD",".AAMAA .MMLMM .DDDDD .AAAAA .DAAAA ..D.D."),
        new Sprite("FOX","狐狸",0xffe57929,0xfffff4e5,"KK.... KM.... .MRLLL .MLMLM .MKKMM .MAAAA .ARAAK .DAAAD",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("FROG","青蛙",0xffdc7941,0xffffcc76,"LLL... LWK... MKKLLL MMLLML LMMMMM DKKKKK DARAAA .DAAAA","..MMLL .MDLML .DMMLM ..DD.D"),
        new Sprite("GHAST","恶魂",0xffe1dedd,0xffb56367,"LLML LMLM MMML MMMM MKKM MSMM MSMK DMKD",".MLDLM .MDMDM .D.M.D D..D.M ...D.."),
        new Sprite("HAPPY_GHAST","快乐恶魂",0xfff5f5ef,0xff9cd3db,"LLLM MLLM LMML MMML MKKM MMRM MKMM DMKK",".MLDLM .MDMDM .D.M.D D..D.M ...D.."),
        new Sprite("GIANT","巨人",0xff698a42,0xff19a4ac,"MDML DDLM LMMD MKKM DLMM MDDK DMDD DMDM","MMMAA DDMAA ..AAA ..BBB ..BBB ..D.."),
        new Sprite("GLOW_SQUID","发光鱿鱼",0xff188687,0xff8bfff3,"LAML LMLA MLML LAMM MLMA WAAM MKKM DADA",".MLDLM .MDMDM .D.M.D D..D.M ...D.."),
        new Sprite("GOAT","山羊",0xffe9e6d7,0xff594f46,"..A.... ..A.... ..ALLML MMMLMLM .AMMLLM ..MWKMM ..MMRMD ..DDLLD ....DML",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("GUARDIAN","守卫者",0xff55958d,0xffff8b39,"..A... .ALLLA .LMMLM AAMWWW .MWWRK AAMWWW .DMMML .A.DDA","A..LML AAMMML .ADMLL ...DDM ....DA"),
        new Sprite("HOGLIN","疣猪兽",0xffd38980,0xffffe5c8,".M.... .MMLLD MDLMLM .MKMML WMMMLD WMRAAA .DAKAD .DDDAA",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("HORSE","马",0xff925931,0xfff4d8ac,"M.... MAD.. MMLLA .MLMA .MLMA .WKMA .MMLA .DAKD .DAAA",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("HUSK","尸壳",0xffae9b75,0xff5c4931,"AAAD AMLM MMMD DKKM MLMD MDDK DMDD DMDM",".AALAA .MAAAA .MDAAA ..DBDD ..D.B. ..K.B."),
        new Sprite("ILLUSIONER","幻术师",0xff929f96,0xff465aa1,".AGAA AAAAG AMLMM AMKKK AWBMM AMMMD ADMMD ADDLD ..DDD",".AAMAA .MMLMM .DDDDD .AAAAA .DAAAA ..D.D."),
        new Sprite("IRON_GOLEM","铁傀儡",0xffd3c6ad,0xff719447,"MLLAL LLMLM MLMML MDKKK MWRMM MLLMD MDMLD DDDLD ...DD",".MLLML .DMLAA .MMLML .D.DMD ..M.D. ..D..."),
        new Sprite("LLAMA","羊驼",0xfffce7c2,0xffb48968,"MM... MD... MLLLL .MLLM .WKMM .MLAA .DAKA .DAAA .DDMM",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("MAGMA_CUBE","岩浆怪",0xff5a2623,0xffff9322,"DMMM MMMM DAMM AGGA DMMM MMMM DAAD MMDM","..MMLL .MDLML .DMMLM ..DD.D"),
        new Sprite("MOOSHROOM","哞菇",0xffc03d35,0xfff8ebde,"..MM.. ..WM.. AD.A.. .MLAAM .WKMMA .KMMMA .MMSSS .MAKDS .DDSSS",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("MULE","骡",0xff73513a,0xff211d1a,"MM... MA... MA... MDLLA .MLMD .WKMM .MMLM .DLKD .DLLL",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("NAUTILUS","鹦鹉螺",0xffe28650,0xfffbe2bb,"..LLL .LAMA .MALA .MALL .AMMM .AWKM ..AAM ..ADK","..MMLL .MDLML .DMMLM ..DD.D"),
        new Sprite("OCELOT","豹猫",0xffe7b55a,0xff5b3b23,".D.... .MR... .MMADL .MADLM .MKKLM .MWKWW DMRWWK .DWWWD",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("PANDA","熊猫",0xfff3f3ee,0xff28252e,"KK.... KKMLLL .LLLLL .MKKLL .WKKLL .MMLLK .MRLLD .DMMML",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("PARCHED","焦骸",0xffb99e79,0xff806344,"AAAD AMLA DMLD MKKM MKKM MDDK DKKK DMDM",".D.LLM .M.DDM .D.LLM .D.DMD ..D.. ..M.."),
        new Sprite("PARROT","鹦鹉",0xffd94846,0xff3998e1,"...M ..MM .LLM .WWM .WKG .MKK .DDK",".MLML .AMML .DMLM ..DDM ..G.. .GG.."),
        new Sprite("PHANTOM","幻翼",0xff46547f,0xff86ff62,"....LLL .A.LMLM ..MMLML .DDAAAA DDDAMMM ..DDKKK ...DDDD","LL.MML .LAMML .LLDMM ..A.DL ....DD"),
        new Sprite("PIG","猪",0xffe9958d,0xffcc666b,"LLLM LMLM MMMM WKMM KMLL RMAA DMKA DDAA",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("PIGLIN","猪灵",0xffd48d7a,0xff6b4236,"..LMLM MMLMLM DMMLMM .DMKMM ..MMDD ..WMAA ..WDKA ..DDMM",".AALAA .MAAAA .MDAAA ..DBDD ..D.B. ..K.B."),
        new Sprite("PIGLIN_BRUTE","猪灵蛮兵",0xffc68168,0xfff5bd36,"..AGGG MMAAAG DMMLMM .DMKMM ..MMDD ..WMLL ..WDKD ..DDMM",".AALAA .MAAAA .MDAAA ..DBDD ..D.B. ..K.B."),
        new Sprite("PILLAGER","掠夺者",0xff92998b,0xff833641,"LMLM MLMM MMML MKKK WEMM MDMD DMLD DDLD ..DD",".AAMAA .MMLMM .DDDDD .AAAAA .DAAAA ..D.D."),
        new Sprite("POLAR_BEAR","北极熊",0xffecebe4,0xffbbb6ad,".MM... .MALLL .LLLLM .MMLLL .MKMML .MRWWK .DMWWS .DDMMM",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("PUFFERFISH","河豚",0xfff5b734,0xff6ca69f,".G.G.. ..LLML .MLMLL AMWKMM .MMRMM .MAKKK ..DAAA .G.DG.","A..LML AAMMML .ADMLL ...DDM ....DA"),
        new Sprite("RABBIT","兔子",0xffb88c69,0xfff7b8ac,".MM.. .MR.. .MR.. .MDLL .MLLL .MKLM .MRWA .DWWD","..MMLL .MDLML .DMMLM ..DD.D"),
        new Sprite("RAVAGER","劫掠兽",0xff736f6b,0xff373431,"A..... AA.... .DMLML .MMKKK .MWEMD .MMLMD .DMLDD .DKKMD .DDDDD",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("SALMON","鲑鱼",0xffc0584b,0xff658575,"...A.. ..AALL .AMMML AMWKMM .AMMLL ..DADA","A..LML AAMMML .ADMLL ...DDM ....DA"),
        new Sprite("SHEEP","绵羊",0xfff5f3ee,0xffc69f82,"LLLLL LMLML LMAAA MWKAA MKAAA MRRSS DAKDS DMMML","LLLLL LMLML DMLMM .AAD. .KK.."),
        new Sprite("SHULKER","潜影贝",0xff92629a,0xffefdf97,"LMLLM LMMLL DMMMD DDDDD .AWKA .AKKA MMLMM DDDMM","..MMLL .MDLML .DMMLM ..DD.D"),
        new Sprite("SILVERFISH","蠹虫",0xff888a89,0xff414247,".A... ..LLM .MMLM AMWKM .DMMM .DDDK","DM.MDL .DMMML DM.DML .D.MMD D....D"),
        new Sprite("SKELETON","骷髅",0xffc8c7ca,0xff747276,"LMLM MMLL MMMM MKKM MKKM MMMK DKKK DMDM",".D.LLM .M.DDM .D.LLM .D.DMD ..D.. ..M.."),
        new Sprite("SKELETON_HORSE","骷髅马",0xffd0c9b8,0xff777268,"M.... MAD.. MDLLM .MLMD .KKMD .KKMA .MMLA .DAKK .DMDM",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("SLIME","史莱姆",0xff78cb63,0xff449b4b,"LLLL LMML MKKM MKKM LMRM MMMD MDMM DMMM","..MMLL .MDLML .DMMLM ..DD.D"),
        new Sprite("SNIFFER","嗅探兽",0xffa14034,0xff668d37,".AAAAA AALAMA AAMMAM .LMLMM .MKKMM .MGGGG .DGKDG .DGGGG",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("SNOW_GOLEM","雪傀儡",0xffe58226,0xfff5fbfc,"MMDM LMLM LDLM MKKM MMMD MKMM MDKK DKKM",".AAAA .AAAK .DAAA .AAAK .DADD"),
        new Sprite("SPIDER","蜘蛛",0xff403737,0xffec414b,"..MLMM .MLMMM .AAMMA AAMMMA .MAAAM .MAAAM .DDDDK ..WDWD","DM.MDL .DMMML DM.DML .D.MMD D....D"),
        new Sprite("SQUID","鱿鱼",0xff405d74,0xff172a39,"LLML LMLM MMML MLMM MMLM WKWM MKKM DDDM",".MLDLM .MDMDM .D.M.D D..D.M ...D.."),
        new Sprite("STRAY","流浪者",0xff9caeb3,0xff536b7b,"ALLA AMML MMML MKKM MKKM MMMK DKKK AADA",".D.LLM .M.DDM .D.LLM .D.DMD ..D.. ..M.."),
        new Sprite("STRIDER","炽足兽",0xffb74349,0xffefc5b8,".LMLL LMLML AMMLM AWKMM AMDMM AAMKK .DDMM",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("TADPOLE","蝌蚪",0xff6f4933,0xff39291e,".LLM .LML WKMM KKMM .DMM","A..LML AAMMML .ADMLL ...DDM ....DA"),
        new Sprite("TRADER_LLAMA","行商羊驼",0xffe8d6b8,0xff315fc1,"MM... MD... MAGGG .ALLM .WKMM .ALMM .MDKD .MAAA .DDAA",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("TROPICAL_FISH","热带鱼",0xffff8139,0xfffff3db,"...A.. ..MMML .AMLML AMWKMM .AMMML ..DAAA","A..LML AAMMML .ADMLL ...DDM ....DA"),
        new Sprite("TURTLE","海龟",0xff4eaa53,0xffc0b777,"LLMLM MLMLM WKMML KKMLM MMMLD DAAAA","A..LML AAMMML .ADMLL ...DDM ....DA"),
        new Sprite("VEX","恼鬼",0xff97b5c9,0xffc7efff,"MMML LMMA MMMM WWAM WWAM MMDM DMDM DDMD","LL.MML .LAMML .LLDMM ..A.DL ....DD"),
        new Sprite("VILLAGER","村民",0xffc48764,0xff784937,"LMLM LLML MMLM MKKK WEMM MMMD RMLD DMLD ..DD",".AAMAA .MMLMM .DDDDD .AAAAA .DAAAA ..D.D."),
        new Sprite("VINDICATOR","卫道士",0xff9b9f94,0xff344755,"LLML LMLM MMML DKKK WEMM MMMD DMLD DDLD ..DD",".AAMAA .MMLMM .DDDDD .AAAAA .DAAAA ..D.D."),
        new Sprite("WANDERING_TRADER","流浪商人",0xffbf8569,0xff365697,".AAAA AGGAA AMLLM AMKKK AWEMM AMMMD ADMMD ADDLD ..DDD",".AAMAA .MMLMM .DDDDD .AAAAA .DAAAA ..D.D."),
        new Sprite("WARDEN","监守者",0xff17434d,0xff4eddd4,"A...... .AL.... L.AD... .ALLMMM ..DMMLM ..MDDDD ..DKKKK ..MKAKK ..DDMMM",".MLLML .DMLAA .MMLML .D.DMD ..M.D. ..D..."),
        new Sprite("WITCH","女巫",0xffa17b65,0xff683b89,"....A ...AA ..AAA .AAEA AAAAG .LMLM .MKKK .WBMM .MMLD .DDLD",".AAMAA .MMLMM .DDDDD .AAAAA .DAAAA ..D.D."),
        new Sprite("WITHER","凋灵",0xff373743,0xffdfeaf5,"....LLML ....MMLM MML.MMMM MMD.WWMM WWM.MMMM DMD.MWWW WWW.DMMM DDD.DDDD",".D.LLM .M.DDM .D.LLM .D.DMD ..D.. ..M.."),
        new Sprite("WITHER_SKELETON","凋灵骷髅",0xff464344,0xff262426,"MMMD LMMD DDMD MKKM MKKM MMMK DKKK DMDM",".D.LLM .M.DDM .D.LLM .D.DMD ..D.. ..M.."),
        new Sprite("WOLF","狼",0xffd0cecd,0xffdc4444,".M.... .MR... .MDMLL .LMMLD .MKMML .MWWKK .DRWWD .DAAAA",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("ZOGLIN","僵尸疣猪兽",0xffb9887b,0xff8d9b56,".A.... .AMLLD MDLMLA .MKMML WMMMLD WMRAAA .DAKAD .DDDAA",".MMLM .MLLL .DMML .MM.D .DD.."),
        new Sprite("ZOMBIE","僵尸",0xff598144,0xff14a2a8,"DMLD LMLM MMMM DKKM MLMD MDDK DMDD DMDM","MMMAA DDMAA ..AAA ..BBB ..BBB ..D.."),
        new Sprite("ZOMBIE_HORSE","僵尸马",0xff708c52,0xff4c6140,"M.... MAD.. MMDLL .MLMD .MMMA .KKMA .MMLA .DAKD .DDMA",".MLML .MLLM .DMML .D.DD .M... .D..."),
        new Sprite("ZOMBIE_NAUTILUS","僵尸鹦鹉螺",0xff6d9886,0xffb5bba1,"..ALL .LAMA .MALA .MALL .AMMM .AWEM ..AAM ..ADK","..MMLL .MDLML .DMMLM ..DD.D"),
        new Sprite("ZOMBIE_VILLAGER","僵尸村民",0xff6d924b,0xff744932,"MDLM LLMD MMLM MKKK WRMM MMMD DMLD DMLD ..DD",".AAMAA .MMLMM .DDDDD .AAAAA .DAAAA ..D.D."),
        new Sprite("ZOMBIFIED_PIGLIN","僵尸猪灵",0xffcc9588,0xff82974a,"..MALL MMMAAL DMMMLL .DMKMM ..MMDD ..WMAA ..WDKA ..DDMM",".AALAA .MAAAA .MDAAA ..DBDD ..D.B. ..K.B."),
        new Sprite("CAT","小黑猫",0xff342f46,0xffe6b44c,".M.... .MR... .MRMLD .MLMMD .MKKLM .MWKAA DMRWWS .DAAAD",".MMLM .MLLL .DMML .MM.D .DD..")
    );
    static Set<String> types(){return sprites.stream().map(Sprite::type).collect(java.util.stream.Collectors.toSet());}
    static List<String> names(){return sprites.stream().map(Sprite::name).toList();}
    private record Tile(int u,int v,int portrait,int height){}
    private static Map<String,Tile> tiles;
    private static Map<String,Tile> create(NativeImage atlas){
        var result=new HashMap<String,Tile>();
        for(int i=0;i<sprites.size();i++){
            Sprite s=sprites.get(i);
            int u=i%8*16,v=i/8*16;
            String[] head=s.head.split(" "),body=s.body.split(" ");
            int height=head.length+body.length;
            if(height>16)throw new IllegalArgumentException(s.name);
            for(int y=0;y<height;y++){
                String row=y<head.length?head[y]:body[y-head.length];
                if(row.length()>8)throw new IllegalArgumentException(s.name);
                for(int x=0;x<row.length();x++){
                    int pixel=s.color(row.charAt(x)),dx=row.length()-1-x;
                    atlas.setPixel(u+7-dx,v+y,pixel);
                    atlas.setPixel(u+8+dx,v+y,pixel);
                }
            }
            result.put(s.name,new Tile(u,v,head.length,height));
        }
        return Map.copyOf(result);
    }
    static void draw(GuiGraphicsExtractor g,CharmSet.Entry item){
        if(item.name().equals("小雪人")){
            if(item.body())WinterPanel.snowman(g);else snowFace(g);
            return;
        }
        if(tiles==null){
            var atlas=new NativeImage(128,192,true);
            var index=create(atlas);
            Minecraft.getInstance().getTextureManager().register(ATLAS,new DynamicTexture(()->"SmallGame mob charms",atlas));
            tiles=index;
        }
        var tile=tiles.get(item.name());
        int rows=item.body()?tile.height:tile.portrait;
        g.blit(RenderPipelines.GUI_TEXTURED,ATLAS,-16,-rows,(float)tile.u,(float)tile.v,32,rows*2,16,rows,128,192);
    }
    private static void snowFace(GuiGraphicsExtractor g){
        int shadow=0xff000000|((WHITE&0xfefefe)>>1)+((WHITE&0xfcfcfc)>>2);
        g.fill(-10,-7,10,8,shadow);g.fill(-9,-7,9,6,WHITE);
        g.fill(-8,-7,3,-6,0x66ffffff);
        g.fill(-10,-8,10,-5,0xffba3345);g.fill(-6,-11,6,-8,0xffba3345);g.fill(6,-12,10,-8,WHITE);
        g.fill(-6,-2,-3,1,DARK);g.fill(3,-2,6,1,DARK);g.fill(-1,1,5,3,0xffffae36);
    }
}

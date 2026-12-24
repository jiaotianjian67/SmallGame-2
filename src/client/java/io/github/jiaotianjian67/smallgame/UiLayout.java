package io.github.jiaotianjian67.smallgame;

import java.util.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Saved offsets are fractions of the available canvas, independent of GUI scale. */
final class UiLayout {
    enum Part{
        PANEL("菜单整体"),NAV("左侧导航"),FAST("一键快配"),FILTER("分类栏"),GRID("游戏列表"),PREVIEW("游戏说明"),
        HOME("返回主城"),BACK("返回上一页"),DECISION("确认与取消"),
        TOP("局内标题"),LEFT("左侧任务"),RIGHT("右侧排名"),CARD("主城与大厅提示"),CLOCK("准备倒计时");
        final String title;
        Part(String title){this.title=title;}
        boolean hud(){return ordinal()>=TOP.ordinal();}
    }
    record Setting(int x,int y,int size,int height,int anchor){
        Setting(int x,int y,int size){this(x,y,size,size,-1);}
        Setting zoom(int delta){return new Setting(x,y,size+delta,height+delta,anchor);}
        Setting{
            x=Math.clamp(x,-1000,1000);y=Math.clamp(y,-1000,1000);size=Math.clamp(size,65,150);
            height=Math.clamp(height,65,150);anchor=Math.clamp(anchor,-1,8);
        }
    }
    static final Setting DEFAULT=new Setting(0,0,100);
    static final EnumMap<Part,Setting> values=new EnumMap<>(Part.class);
    static Setting get(Part p){return values.getOrDefault(p,DEFAULT);}
    static final EnumSet<Part> locked=EnumSet.noneOf(Part.class);
    static final EnumMap<Part,Integer> opacity=new EnumMap<>(Part.class);
    static final String[] presets={"","",""};
    static int tint(Part id,int color){
        var percent=opacity.get(id);
        return percent==null?color:color&0xffffff|((color>>>24)*percent/100)<<24;
    }
    static String encode(){
        var text=new StringBuilder("SG1");
        for(var part:Part.values()){
            var v=get(part);
            text.append(';').append(part).append(',').append(v.x).append(',').append(v.y)
                .append(',').append(v.size).append(',').append(v.height).append(',').append(v.anchor)
                .append(',').append(opacity.getOrDefault(part,100)).append(',').append(locked.contains(part)?1:0);
        }
        return text.toString();
    }
    static boolean decode(String raw){
        if(raw==null||raw.length()>1500||!raw.startsWith("SG1;"))return false;
        String[] rows=raw.split(";",-1);
        if(rows.length!=Part.values().length+1)return false;
        var next=new EnumMap<Part,Setting>(Part.class);
        var fixed=EnumSet.noneOf(Part.class);
        var alpha=new EnumMap<Part,Integer>(Part.class);
        try{
            for(int i=1;i<rows.length;i++){
                String[] cols=rows[i].split(",",-1);
                if(cols.length!=8)return false;
                var id=Part.valueOf(cols[0]);
                int[] n=Arrays.stream(cols,1,8).mapToInt(Integer::parseInt).toArray();
                if(n[0]<-1000||n[0]>1000||n[1]<-1000||n[1]>1000||n[2]<65||n[2]>150||n[3]<65||n[3]>150||
                    n[4]<-1||n[4]>8||n[5]<30||n[5]>100||n[6]<0||n[6]>1)return false;
                if(next.put(id,new Setting(n[0],n[1],n[2],n[3],n[4]))!=null)return false;
                if(n[6]==1)fixed.add(id);
                if(n[5]!=100)alpha.put(id,n[5]);
            }
        }catch(IllegalArgumentException e){return false;}
        values.clear();values.putAll(next);locked.clear();locked.addAll(fixed);
        opacity.clear();opacity.putAll(alpha);return true;
    }
    static void load(Properties p){
        locked.clear();opacity.clear();
        for(int i=0;i<3;i++)presets[i]=p.getProperty("preset."+i,"");
        if(decode(p.getProperty("layout.v1")))return;
        values.clear();
        for(var id:Part.values()){
            var fields=p.getProperty("layout."+id,"").split(",");
            if(fields.length==5){
                try{values.put(id,new Setting(Integer.parseInt(fields[0]),Integer.parseInt(fields[1]),Integer.parseInt(fields[2]),
                    Integer.parseInt(fields[3]),Integer.parseInt(fields[4])));}catch(NumberFormatException ignored){}
                continue;
            }
            if(fields.length!=3)continue;
            try{values.put(id,new Setting(Integer.parseInt(fields[0]),Integer.parseInt(fields[1]),Integer.parseInt(fields[2])));}
            catch(NumberFormatException ignored){}
        }
    }
    static void save(Properties p){
        p.setProperty("layout.v1",encode());
        for(int i=0;i<3;i++)if(!presets[i].isEmpty())p.setProperty("preset."+i,presets[i]);
        values.forEach((id,v)->p.setProperty("layout."+id,v.x+","+v.y+","+v.size+","+v.height+","+v.anchor));
    }
    record Box(int x,int y,int w,int h){}
    record Transform(float x,float y,float scale,float vertical){
        float sx(double px){return (float)(px*scale+x);}
        float sy(double py){return (float)(py*vertical+y);}
        double localX(double px){return (px-x)/scale;}
        double localY(double py){return (py-y)/vertical;}
        void apply(GuiGraphicsExtractor g){
            if(this!=NONE)g.pose().translate(x,y).scale(scale,vertical);
        }
        Box bounds(Box b){return new Box(Math.round(sx(b.x)),Math.round(sy(b.y)),Math.round(b.w*scale),Math.round(b.h*vertical));}
    }
    static final Transform NONE=new Transform(0,0,1,1);
    static final int LEFT=1,RIGHT=2,UP=4,DOWN=8;
    static int edge(Box b,double x,double y){
        double l=x-b.x,t=y-b.y;
        if(l< -2||t< -2||l>b.w+2||t>b.h+2)return 0;
        double dx=Math.min(3,b.w*.24),dy=Math.min(3,b.h*.24);
        return (l<=dx?LEFT:l>=b.w-dx?RIGHT:0)|(t<=dy?UP:t>=b.h-dy?DOWN:0);
    }
    private static float base(int anchor,int start,int extent,int original,int length,float scaled){
        return anchor<0?original+(length-scaled)/2:start+(extent-scaled)*anchor/2f;
    }
    static Setting adjust(Setting initial,Box box,Box area,Box from,int edge,double dx,double dy){
        int anchor=initial.anchor;
        int w=(edge&3)==0?initial.size:Math.clamp(Math.round(100*(from.w+((edge&LEFT)!=0?-dx:dx))/box.w),65,150);
        int h=(edge&12)==0?initial.height:Math.clamp(Math.round(100*(from.h+((edge&UP)!=0?-dy:dy))/box.h),65,150);
        float width=Math.min(area.w,box.w*w*.01f),height=Math.min(area.h,box.h*h*.01f);
        float x=from.x+(edge==0?(float)dx:(edge&LEFT)!=0?from.w-width:0);
        float y=from.y+(edge==0?(float)dy:(edge&UP)!=0?from.h-height:0);
        float bx=base(anchor%3,area.x,area.w,box.x,box.w,width);
        float by=base(anchor<0?-1:anchor/3,area.y,area.h,box.y,box.h,height);
        return new Setting(Math.round((x-bx)*1000/area.w),Math.round((y-by)*1000/area.h),w,h,anchor);
    }
    static Transform fit(Part id,Box box,Box area){
        if(get(id).equals(DEFAULT))return NONE;
        var v=get(id);
        float scale=Math.min(v.size*.01f,area.w/(float)box.w);
        float vertical=Math.min(v.height*.01f,area.h/(float)box.h);
        float x=base(v.anchor%3,area.x,area.w,box.x,box.w,box.w*scale)+area.w*v.x/1000f;
        float y=base(v.anchor<0?-1:v.anchor/3,area.y,area.h,box.y,box.h,box.h*vertical)+area.h*v.y/1000f;
        x=Math.clamp(x,area.x,Math.max(area.x,area.x+area.w-box.w*scale));
        y=Math.clamp(y,area.y,Math.max(area.y,area.y+area.h-box.h*vertical));
        return new Transform(x-box.x*scale,y-box.y*vertical,scale,vertical);
    }
}

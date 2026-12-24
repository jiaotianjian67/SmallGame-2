package io.github.jiaotianjian67.smallgame;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/** Only the scene IO worker decodes local PNGs. Network images have fixed, bounded dimensions. */
final class MapPreview {
    static final int W=160,H=112;
    record Image(long modified,long length,int[] pixels){}
    // Sample only declared, enabled fixed maps on the existing scene IO worker.
    static Map<String,Image> fixed(Path dir,MapLibrary.Catalog catalog,Map<String,Image> previous){
        var images=new HashMap<>(load(dir,catalog.copies().keySet(),previous));
        for(var row:catalog.copies().entrySet()){
            var id=row.getKey();var copy=row.getValue();
            if(images.containsKey(id)||!copy.entry().enabled()||images.size()>=32)continue;
            var old=previous.get(id);
            String revision=copy.entry().revision();
            long stamp=Long.MIN_VALUE|Integer.toUnsignedLong(revision.hashCode());
            if(old!=null&&old.modified()==stamp){images.put(id,old);continue;}
            var image=overview(copy.blocks(),stamp,copy.search()?copy.starts():List.of());
            if(image!=null)images.put(id,image);
        }
        return Map.copyOf(images);
    }
    static Image overview(SceneBlocks blocks,long stamp,List<net.minecraft.core.BlockPos> focus){
        if(blocks.isEmpty())return null;
        var lo=blocks.bounds.low();var hi=blocks.bounds.high();
        int sx=hi.getX()-lo.getX()+1,sz=hi.getZ()-lo.getZ()+1;
        int left=lo.getX(),top=lo.getZ();
        if(!focus.isEmpty()){
            var xs=focus.stream().mapToInt(p->p.getX()).summaryStatistics();
            var zs=focus.stream().mapToInt(p->p.getZ()).summaryStatistics();
            sx=Math.min(sx,Math.max((sx+1)/2,xs.getMax()-xs.getMin()+17));
            sz=Math.min(sz,Math.max((sz+1)/2,zs.getMax()-zs.getMin()+17));
            left=Math.clamp((xs.getMin()+xs.getMax()-sx)/2,left,hi.getX()-sx+1);
            top=Math.clamp((zs.getMin()+zs.getMax()-sz)/2,top,hi.getZ()-sz+1);
        }
        double ratio=Math.max(sx/(double)W,sz/(double)H);
        int w=Math.max(1,(int)Math.round(sx/ratio)),h=Math.max(1,(int)Math.round(sz/ratio));
        int[] pixels=new int[W*H],north=new int[w];
        java.util.Arrays.fill(north,Integer.MIN_VALUE);
        int filled=0;
        for(int z=0;z<h;z++){
            int west=Integer.MIN_VALUE;
            for(int x=0;x<w;x++){
                int bx=left+(int)((x+.5)*sx/w),bz=top+(int)((z+.5)*sz/h);
                int y=blocks.visibleTop(bx,bz);
                if(y==Integer.MIN_VALUE){north[x]=west=y;continue;}
                var at=new net.minecraft.core.BlockPos(bx,y,bz);
                var state=blocks.get(at);
                if(state==null)continue;
                int rgb=state.getMapColor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,at).col;
                if(rgb==0)rgb=0x839398;
                int shade=232+(north[x]==Integer.MIN_VALUE?0:Math.clamp(y-north[x],-3,2)*11)
                    +(west==Integer.MIN_VALUE?0:Math.clamp(y-west,-3,2)*6);
                north[x]=west=y;
                int color=0xff000000;
                for(int shift=0;shift<24;shift+=8)color|=Math.min(255,((rgb>>shift)&255)*shade/255)<<shift;
                pixels[(z+(H-h)/2)*W+x+(W-w)/2]=color;filled++;
            }
        }
        return filled==0?null:new Image(stamp,0,pixels);
    }
    static Map<String,Image> load(Path dir,Set<String> ids,Map<String,Image> previous){
        var images=new HashMap<String,Image>();
        if(Files.isSymbolicLink(dir))return Map.of();
        for(String id:ids){
            if(!id.matches("[a-z0-9_-]{1,40}")||images.size()>=32)continue;
            Path file=dir.resolve(id+".png");
            try{
                if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS))continue;
                long size=Files.size(file),time=Files.getLastModifiedTime(file).toMillis();
                if(size<=0||size>8388608)continue;
                var old=previous.get(id);
                if(old!=null&&old.modified()==time&&old.length()==size){images.put(id,old);continue;}
                try(var stream=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS);
                    var data=new MemoryCacheImageInputStream(new ByteArrayInputStream(stream.readNBytes((int)size)))){
                    var reader=ImageIO.getImageReadersByFormatName("PNG").next();
                    try{
                        reader.setInput(data,true,true);
                        int w=reader.getWidth(0),h=reader.getHeight(0);
                        if(w<1||h<1||w>8192||h>8192||(long)w*h>16777216)continue;
                        var params=reader.getDefaultReadParam();
                        int step=Math.max(1,Math.max(w/W,h/H)/3);
                        params.setSourceSubsampling(step,step,0,0);
                        var source=reader.read(0,params);
                        var thumb=new BufferedImage(W,H,BufferedImage.TYPE_INT_ARGB);
                        var g=thumb.createGraphics();
                        try{
                            double scale=Math.min((double)W/w,(double)H/h);
                            int dx=Math.max(1,(int)Math.round(w*scale)),dy=Math.max(1,(int)Math.round(h*scale));
                            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                            g.drawImage(source,(W-dx)/2,(H-dy)/2,dx,dy,null);
                        }finally{g.dispose();}
                        images.put(id,new Image(time,size,thumb.getRGB(0,0,W,H,null,0,W)));
                    }finally{reader.dispose();}
                }
            }catch(IOException|RuntimeException ignored){/* missing or corrupt artwork keeps the text ballot */ }
        }
        return Map.copyOf(images);
    }
}

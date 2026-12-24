package io.github.jiaotianjian67.smallgame;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

final class VoteImages {
    private static final Map<String,Identifier> cache=new LinkedHashMap<>();
    static final Map<String,List<String>> galleries=new HashMap<>();
    static void catalog(Wire.Gallery data,Minecraft mc){
        if(!data.game().matches("[a-z][a-z0-9_]{0,23}")||galleries.size()>=128&&!galleries.containsKey(data.game()))return;
        List<String> ids=data.ids().isEmpty()?List.of():List.of(data.ids().split(","));
        if(ids.size()>32||ids.stream().anyMatch(id->!id.matches("[a-z0-9_-]{1,40}")))return;
        for(String id:ids){
            var old=cache.remove(id);
            if(old!=null)mc.getTextureManager().release(old);
        }
        galleries.put(data.game(),ids);
    }
    static void clear(Minecraft mc){
        galleries.clear();
        cache.values().forEach(mc.getTextureManager()::release);
        cache.clear();
    }
    static void receive(Wire.Preview packet,Minecraft mc){
        String id=packet.id();
        if(!id.matches("[a-z0-9_-]{1,40}"))return;
        var manager=mc.getTextureManager();
        var old=cache.remove(id);
        if(old!=null)manager.release(old);
        if(cache.size()>=32)manager.release(cache.remove(cache.keySet().iterator().next()));
        if(Arrays.stream(packet.pixels()).allMatch(color->color==0))return;
        var image=new NativeImage(MapPreview.W,MapPreview.H,true);
        for(int i=0;i<packet.pixels().length;i++)image.setPixel(i%MapPreview.W,i/MapPreview.W,packet.pixels()[i]);
        var texture=Identifier.parse("smallgame:maps/"+id);
        manager.register(texture,new DynamicTexture(()->"Map preview",image));
        cache.put(id,texture);
    }
    static boolean ready(String id){return cache.containsKey(id);}
    static boolean draw(GuiGraphicsExtractor g,String id,int x,int y,int w,int h){
        return draw(g,id,x,y,w,h,1);
    }
    static boolean draw(GuiGraphicsExtractor g,String id,int x,int y,int w,int h,float opacity){
        var texture=cache.get(id);
        if(texture==null)return false;
        g.blit(RenderPipelines.GUI_TEXTURED,texture,x,y,0f,0f,w,h,MapPreview.W,MapPreview.H,MapPreview.W,MapPreview.H,(Math.round(opacity*255)<<24)|0xffffff);
        return true;
    }
}

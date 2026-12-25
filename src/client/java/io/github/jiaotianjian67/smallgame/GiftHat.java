package io.github.jiaotianjian67.smallgame;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;

/** Local cosmetic only. Follows the actual player head, never alters equipment. */
final class GiftHat extends RenderLayer<AvatarRenderState,PlayerModel> {
    static boolean wearing,newYear;
    private static final Identifier GOLD=Identifier.parse("minecraft:textures/block/yellow_wool.png");
    private static final Identifier RED=Identifier.parse("minecraft:textures/block/red_wool.png");
    private static final Identifier WHITE=Identifier.parse("minecraft:textures/block/white_wool.png");
    private final ModelPart cap=part(CubeListBuilder.create()
        .texOffs(0,0).addBox(-4.75f,-11,-4.75f,9.5f,2.5f,9.5f)
        .texOffs(0,0).addBox(-3.25f,-13,-3.75f,8,2,7.5f)
        .texOffs(0,0).addBox(-1,-14.5f,-2.5f,6.5f,2,5)
        .texOffs(0,0).addBox(4,-14,-1.5f,3,3,3));
    private final ModelPart trim=part(CubeListBuilder.create()
        .texOffs(0,0).addBox(-5.15f,-9.25f,-5.15f,10.3f,2.25f,10.3f)
        .texOffs(0,0).addBox(5,-12,-2,3.5f,3.5f,3.5f));
    private static ModelPart part(CubeListBuilder cubes){
        var mesh=new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("hat",cubes,net.minecraft.client.model.geom.PartPose.ZERO);
        return LayerDefinition.create(mesh,48,24).bakeRoot();
    }
    private GiftHat(AvatarRenderer<?> renderer){super(renderer);}
    static final java.util.Map<java.util.UUID,Integer> others=new java.util.HashMap<>();
    static void register(){
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type,renderer,helper,ctx)->{
            if(type==EntityType.PLAYER&&renderer instanceof AvatarRenderer<?> avatar)helper.register(new GiftHat(avatar));
        });
    }
    @Override public void submit(PoseStack pose,SubmitNodeCollector output,int light,AvatarRenderState state,float yaw,float pitch){
        var player=Minecraft.getInstance().player;
        if(player==null||state.isInvisible)return;
        var subject=player.level().getEntity(state.id);
        if(subject==null||subject.isSpectator())return;
        int style=subject==player?(wearing?(newYear?2:1):0):others.getOrDefault(subject.getUUID(),0);
        if(style==0)return;
        pose.pushPose();
        getParentModel().head.translateAndRotate(pose);
        output.submitModelPart(cap,pose,RenderTypes.entityCutout(RED),light,OverlayTexture.NO_OVERLAY,null);
        output.submitModelPart(trim,pose,RenderTypes.entityCutout(style==2?GOLD:WHITE),light,OverlayTexture.NO_OVERLAY,null);
        pose.popPose();
    }
}

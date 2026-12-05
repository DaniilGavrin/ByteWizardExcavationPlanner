package ru.bytewizard.excavationplanner.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import ru.bytewizard.excavationplanner.Plan;

final class OverlayRenderer {
    private static final int MAX_RUNS=5000;
    private static final RenderType XRAY=RenderType.create("bwep_overlay",DefaultVertexFormat.POSITION_COLOR_NORMAL,
            VertexFormat.Mode.LINES,262144,RenderType.CompositeState.builder()
                .setShaderState(RenderStateShard.RENDERTYPE_LINES_SHADER)
                .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                .setCullState(RenderStateShard.NO_CULL)
                .createCompositeState(false));

    static void render(RenderLevelStageEvent event,ClientLevel level,Plan plan,Scanner scanner,
                       boolean bounds,boolean dig,boolean hazards,java.util.Set<Scanner.Kind> enabled) {
        var camera=event.getCamera().getPosition();
        // AFTER_LEVEL supplies a fresh, non-null identity PoseStack in NeoForge 1.21.1.
        // Its model-view matrix is separate and must be applied explicitly.
        PoseStack pose=new PoseStack();
        pose.mulPose(event.getModelViewMatrix());
        var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
        pose.pushPose();
        try {
            VertexConsumer out=buffers.getBuffer(XRAY);
            if(bounds) {
                Plan.Floor f=plan.active();
                box(pose,out,camera,new AABB(plan.minX(),f.bottom(),plan.minZ(),plan.maxX()+1,f.top()+1,plan.maxZ()+1),.25f,.75f,1f,1f);
                if(plan.selected()>0) {
                    box(pose,out,camera,new AABB(plan.minX(),f.top()+1,plan.minZ(),plan.maxX()+1,f.top()+1+Plan.GAP,plan.maxZ()+1),.2f,1f,.4f,.7f);
                }
                if(plan.selected()+1<plan.floors().size()) {
                    box(pose,out,camera,new AABB(plan.minX(),f.bottom()-Plan.GAP,plan.minZ(),plan.maxX()+1,f.bottom(),plan.maxZ()+1),.2f,1f,.4f,.7f);
                }
            }
            int rendered=0;
            // Hazards take priority over excavation geometry under the rendering cap.
            for(int pass=0;pass<2 && rendered<MAX_RUNS;pass++) {
                if(pass==0 && !hazards || pass==1 && !dig) continue;
                outer: for(Scanner.Row row:scanner.rows()) {
                    if(row==null) continue;
                    for(Scanner.Run run:row.runs()) {
                        var k=run.kind();
                        if(!enabled.contains(k) || (k==Scanner.Kind.DIG)!=(pass==1)) continue;
                        if(!level.getChunkSource().hasChunk(run.x1()>>4,run.z()>>4)) continue;
                        double cx=(run.x1()+run.x2()+1)*.5;
                        double dx=cx-camera.x,dy=run.y()+.5-camera.y,dz=run.z()+.5-camera.z;
                        if(dx*dx+dy*dy+dz*dz>128*128) continue;
                        box(pose,out,camera,new AABB(run.x1()+.02,run.y()+.02,run.z()+.02,
                                run.x2()+.98,run.y()+.98,run.z()+.98),k.r,k.g,k.b,k.a);
                        if(++rendered>=MAX_RUNS) break outer;
                    }
                }
            }
            buffers.endBatch(XRAY);
        } finally { pose.popPose(); }
    }

    private static void box(PoseStack pose,VertexConsumer out,net.minecraft.world.phys.Vec3 camera,AABB box,float r,float g,float b,float a) {
        // Subtract camera in double precision before vertex conversion to floats.
        LevelRenderer.renderLineBox(pose,out,box.move(-camera.x,-camera.y,-camera.z),r,g,b,a);
    }
}

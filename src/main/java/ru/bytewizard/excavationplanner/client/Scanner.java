package ru.bytewizard.excavationplanner.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import ru.bytewizard.excavationplanner.Plan;
import java.util.ArrayList;
import java.util.List;

/** All world reads happen on the client thread; bounded incremental sweeps, no chunk tickets. */
final class Scanner {
    enum Kind {
        NONE(0,0,0,0), UNKNOWN(0,0,0,0),
        DIG(.75f,.30f,1f,.32f), LAVA(1f,.15f,.08f,.95f),
        WATER(.15f,.50f,1f,.85f), FALLING(1f,.85f,.12f,.9f),
        CLAY(1f,.50f,.15f,.9f), PROTECTED(.20f,1f,.40f,.95f),
        FLUID(.15f,.95f,.90f,.9f), CAVITY(.20f,.75f,.75f,.25f);
        final float r,g,b,a;
        Kind(float r,float g,float b,float a) { this.r=r;this.g=g;this.b=b;this.a=a; }
    }

    record Run(int x1,int x2,int y,int z,Kind kind) {}
    record Row(List<Run> runs,int unknown,int dig,int hazards) {}
    private static final int BUDGET = 4096;
    private Plan plan;
    private Row[] rows = new Row[0];
    private int minX,maxX,minY,minZ,depth,cursor;
    private long sweeps;

    void reset(ClientLevel level,Plan p) {
        plan=p; cursor=0;sweeps=0;
        if(p==null || level==null) { rows=new Row[0];return; }
        minX=p.minX()-p.margin();maxX=p.maxX()+p.margin();
        minZ=p.minZ()-p.margin();depth=p.maxZ()+p.margin()-minZ+1;
        minY=Math.max(level.getMinBuildHeight(),p.active().bottom()-p.margin());
        int maxY=Math.min(level.getMaxBuildHeight()-1,p.active().top()+p.margin());
        rows=new Row[Math.max(0,maxY-minY+1)*depth];
    }

    void tick(ClientLevel level) {
        if(plan==null || rows.length==0) return;
        int budget=BUDGET;
        long deadline=System.nanoTime()+2_000_000L;
        BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
        int width=maxX-minX+1;
        do {
            int y=minY+cursor/depth,z=minZ+cursor%depth;
            var runs=new ArrayList<Run>();
            Kind previous=Kind.NONE;
            int start=minX,unknown=0,dig=0,hazards=0;
            for(int x=minX;x<=maxX;x++) {
                Kind kind;
                if(!level.getChunkSource().hasChunk(x>>4,z>>4)) kind=Kind.UNKNOWN;
                else {
                    pos.set(x,y,z);
                    kind=classify(level.getBlockState(pos),plan.inside(x,y,z),plan,x,y,z);
                }
                if(kind==Kind.UNKNOWN) unknown++;
                else if(kind==Kind.DIG) dig++;
                else if(kind!=Kind.NONE) hazards++;
                // Break runs at chunk boundaries so unloaded chunks can be culled at render time.
                if(kind!=previous || (x&15)==0) {
                    append(runs,start,x-1,y,z,previous);
                    start=x;previous=kind;
                }
            }
            append(runs,start,maxX,y,z,previous);
            rows[cursor]=new Row(List.copyOf(runs),unknown,dig,hazards);
            if(++cursor==rows.length) { cursor=0;sweeps++; }
            budget-=width;
        } while(budget>=width && System.nanoTime()<deadline);
    }

    private static void append(List<Run> runs,int start,int end,int y,int z,Kind kind) {
        if(start<=end && kind!=Kind.NONE && kind!=Kind.UNKNOWN) runs.add(new Run(start,end,y,z,kind));
    }

    private static Kind classify(BlockState state,boolean inside,Plan p,int x,int y,int z) {
        var fluid=state.getFluidState();
        if(fluid.is(FluidTags.LAVA)) return Kind.LAVA;
        if(fluid.is(FluidTags.WATER)) return Kind.WATER;
        if(!fluid.isEmpty()) return Kind.FLUID;
        if(state.getBlock() instanceof FallingBlock) return Kind.FALLING;
        if(state.is(Blocks.CLAY)) return Kind.CLAY;
        if(inside && (state.hasBlockEntity() || state.is(Blocks.BEDROCK))) return Kind.PROTECTED;
        if(inside && !state.isAir()) return Kind.DIG;
        // Nearby cave openings, not the intentionally empty floor itself.
        if(!inside && state.isAir() && x>=p.minX()-1 && x<=p.maxX()+1
                && z>=p.minZ()-1 && z<=p.maxZ()+1
                && y>=p.active().bottom()-1 && y<=p.active().top()+1) return Kind.CAVITY;
        return Kind.NONE;
    }

    Row[] rows() { return rows; }

    String status() {
        long unknown=0,dig=0,hazards=0; int ready=0;
        for(Row row:rows) if(row!=null) { ready++;unknown+=row.unknown();dig+=row.dig();hazards+=row.hazards(); }
        return "rows "+ready+"/"+rows.length+" | sweeps "+sweeps+" | normal dig "+dig+" | hazard/cavity "+hazards+" | unloaded blocks "+unknown;
    }
}

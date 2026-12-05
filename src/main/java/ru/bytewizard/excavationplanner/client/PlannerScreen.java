package ru.bytewizard.excavationplanner.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import ru.bytewizard.excavationplanner.Plan;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

final class PlannerScreen extends Screen {
    private static final int TEXT=0xffe6edf7, MUTED=0xffa5b5c8, CYAN=0xff65d7ff;
    private static final Scanner.Kind[] KINDS={Scanner.Kind.DIG,Scanner.Kind.LAVA,Scanner.Kind.WATER,
        Scanner.Kind.FALLING,Scanner.Kind.CLAY,Scanner.Kind.PROTECTED,Scanner.Kind.FLUID,Scanner.Kind.CAVITY};
    private int tab, page, x,y,w,h,ticks;
    private boolean confirmClear;
    private String error="";
    private Scanner.Stats stats;
    private EditBox x1,z1,x2,z2,bottom,floorHeight,margin;
    private final List<FieldLabel> labels=new ArrayList<>();
    private record FieldLabel(String name,int x,int y) {}

    PlannerScreen() { super(Component.literal("ByteWizard Excavation Planner")); }
    private static Component tr(String key) { return Component.translatable("bwep."+key); }
    private static String label(String key) { return tr(key).getString(); }
    private static Component literal(String s) { return Component.literal(s); }
    private static String kind(Scanner.Kind k) { return label("kind."+k.name().toLowerCase(Locale.ROOT)); }
    private static int color(Scanner.Kind k) {
        return 0xff000000 | (Math.round(k.r*255)<<16) | (Math.round(k.g*255)<<8) | Math.round(k.b*255);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        super.tick();
        if(++ticks%10==0) {
            stats=PlannerClient.stats();
            if(tab==2 && page>0 && page*pageSize()>=itemCount()) { page=Math.max(0,(itemCount()-1)/pageSize());rebuild(); }
        }
    }

    private Button btn(String text,int bx,int by,int bw,Runnable action) {
        return addRenderableWidget(Button.builder(literal(text),b->action.run()).bounds(bx,by,bw,18).build());
    }
    private EditBox field(String name,int bx,int by,int bw,int value) {
        labels.add(new FieldLabel(name,bx,by-11));
        EditBox box=new EditBox(font,bx,by,bw,18,literal(name));
        box.setMaxLength(12);box.setValue(Integer.toString(value));
        return addRenderableWidget(box);
    }
    private static int value(EditBox box) { return Integer.parseInt(box.getValue().trim()); }
    private void rebuild() { clearWidgets(); labels.clear(); init(); }
    private void change(Supplier<Plan> supplier) {
        try {
            error=PlannerClient.applyPlan(supplier.get());
            if(error==null) { error="";confirmClear=false;stats=PlannerClient.stats();rebuild(); }
        } catch(IllegalArgumentException ex) { error=ex.getMessage(); }
    }
    private void switchTab(int value) { tab=value;page=0;confirmClear=false;error="";rebuild(); }

    @Override protected void init() {
        labels.clear();
        w=Math.min(440,width-12);h=Math.min(290,height-12);
        x=(width-w)/2;y=(height-h)/2;
        stats=PlannerClient.stats();
        int col=(w-24)/3;
        for(int i=0;i<3;i++) {
            final int t=i;
            btn(label(new String[]{"plan","findings","materials"}[i]),x+8+i*(col+4),y+25,col,()->switchTab(t)).active=tab!=i;
        }
        btn(label("close"),x+w-76,y+h-24,68,this::onClose);
        if(!PlannerClient.available()) return;
        Plan p=PlannerClient.currentPlan();
        if(tab==0) {
            if(p==null) createControls();
            else planControls(p);
        } else if(p!=null) {
            int rows=pageSize();
            if(tab==1) {
                int start=page*rows;
                for(int i=start;i<Math.min(KINDS.length,start+rows);i++) {
                    Scanner.Kind k=KINDS[i];
                    Button b=addRenderableWidget(Button.builder(filterLabel(k),button->{
                        PlannerClient.toggleKind(k);rebuild();
                    }).bounds(x+w-56,y+71+(i-start)*17,48,16).build());
                    b.setTooltip(Tooltip.create(tr("filter_hint")));
                }
            }
            btn("<",x+8,y+h-24,24,()->{if(page>0){page--;rebuild();}});
            btn(">",x+36,y+h-24,24,()->{if((page+1)*pageSize()<itemCount()){page++;rebuild();}});
        }
    }

    private void createControls() {
        var player=minecraft.player;
        int px=player==null?0:player.blockPosition().getX();
        int pz=player==null?0:player.blockPosition().getZ();
        int py=player==null?0:player.blockPosition().getY();
        int cw=(w-24)/3;
        x1=field("X1",x+8,y+70,cw,px);
        z1=field("Z1",x+12+cw,y+70,cw,pz);
        bottom=field(label("bottom"),x+16+2*cw,y+70,cw,py);
        x2=field("X2",x+8,y+105,cw,px+15);
        z2=field("Z2",x+12+cw,y+105,cw,pz+15);
        floorHeight=field(label("height"),x+16+2*cw,y+105,cw,6);
        btn(label("create"),x+8,y+132,w-16,()->change(()->Plan.create(value(x1),value(z1),value(x2),value(z2),value(bottom),value(floorHeight))));
    }

    private void planControls(Plan p) {
        int half=(w-20)/2;
        btn("< "+label("floor"),x+8,y+87,half,()->change(()->p.select(p.selected()-1))).active=p.selected()>0;
        btn(label("floor")+" >",x+12+half,y+87,half,()->change(()->p.select(p.selected()+1))).active=p.selected()+1<p.floors().size();
        int cw=(w-24)/3;
        floorHeight=field(label("height"),x+8,y+120,cw,6);
        btn(label("add"),x+12+cw,y+120,w-20-cw,()->change(()->p.addBelow(value(floorHeight))));
        margin=field(label("margin"),x+8,y+155,cw,p.margin());
        btn(label("apply_margin"),x+12+cw,y+155,w-20-cw,()->change(()->p.withMargin(value(margin))));
        btn(label("overlay")+": "+on(PlannerClient.visible()),x+8,y+179,half,()->{PlannerClient.toggleVisible();rebuild();});
        btn(label("bounds")+": "+on(PlannerClient.bounds()),x+12+half,y+179,half,()->{PlannerClient.toggleBounds();rebuild();});
        // Deletion requires two deliberate clicks, and never modifies blocks.
        btn(confirmClear?label("confirm"):label("clear"),x+84,y+h-24,Math.max(58,w-168),()->{
            if(confirmClear) change(()->null); else { confirmClear=true;rebuild(); }
        });
    }

    private static String on(boolean value) { return label(value?"on":"off"); }
    private static Component filterLabel(Scanner.Kind k) { return literal(on(PlannerClient.enabled(k))); }
    private int pageSize() { return Math.max(1,(h-100)/17); }
    private int itemCount() { return tab==1?KINDS.length:stats.materials().size(); }
    private void right(GuiGraphics g,String str,int rx,int yy,int c) { g.drawString(font,str,rx-font.width(str),yy,c,false); }
    private void line(GuiGraphics g,String str,int xx,int yy,int c) {
        g.drawString(font,font.plainSubstrByWidth(str,Math.max(0,x+w-8-xx)),xx,yy,c,false);
    }

    @Override public void renderBackground(GuiGraphics g,int mx,int my,float delta) {
        // The background is drawn once with the panel in render().
    }
    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        g.fill(0,0,width,height,0x99080e17);
        g.fill(x,y,x+w,y+h,0xff121c2a);
        g.fill(x,y,x+w,y+2,CYAN);
        g.fill(x+6,y+48,x+w-6,y+h-30,0xff192638);
        line(g,"ByteWizard  /  Excavation Planner",x+8,y+10,TEXT);
        Plan p=PlannerClient.currentPlan();
        if(!PlannerClient.available()) line(g,label("unavailable"),x+8,y+57,0xffff8c8c);
        else if(tab==0) {
            if(p==null) line(g,label("new_plan"),x+8,y+50,CYAN);
            else {
                line(g,label("floor")+" "+(p.selected()+1)+"/"+p.floors().size()+"   Y "+p.active().bottom()+".."+p.active().top(),x+8,y+53,CYAN);
                line(g,"X "+p.minX()+".."+p.maxX()+"   Z "+p.minZ()+".."+p.maxZ(),x+8,y+65,TEXT);
                line(g,(p.maxX()-p.minX()+1)+" x "+(p.maxZ()-p.minZ()+1)+" x "+p.active().height()+"   |   "+label("gap")+": 3",x+8,y+76,MUTED);
            }
            for(FieldLabel f:labels) line(g,f.name(),f.x(),f.y(),MUTED);
        } else if(p==null) line(g,label("new_plan"),x+8,y+57,CYAN);
        else {
            int unknown=stats.inside(Scanner.Kind.UNKNOWN)+stats.outside(Scanner.Kind.UNKNOWN);
            line(g,label("scan")+" "+stats.scanned()+"/"+stats.total()+"   |   "+label("unknown")+" "+unknown,x+8,y+50,MUTED);
            if(tab==1) drawKinds(g); else drawMaterials(g,mx,my);
            int pages=Math.max(1,(itemCount()+pageSize()-1)/pageSize());
            line(g,Math.min(page+1,pages)+"/"+pages,x+65,y+h-19,MUTED);
        }
        if(!error.isEmpty()) {
            int ey=y+h-37;
            g.fill(x+6,ey-2,x+w-6,ey+11,0xff522b35);
            line(g,error,x+8,ey,0xffffb7b7);
        }
        super.render(g,mx,my,delta);
    }

    private void drawKinds(GuiGraphics g) {
        int in=x+w-126,out=x+w-62;
        line(g,label("category"),x+8,y+61,MUTED);
        right(g,label("inside"),in,y+61,MUTED);right(g,label("outside"),out,y+61,MUTED);
        int start=page*pageSize();
        for(int i=start;i<Math.min(KINDS.length,start+pageSize());i++) {
            Scanner.Kind k=KINDS[i];int yy=y+71+(i-start)*17;
            if((i&1)==0) g.fill(x+7,yy,x+w-7,yy+16,0xff202f43);
            g.fill(x+10,yy+4,x+18,yy+12,color(k));
            String name=kind(k);
            g.drawString(font,font.plainSubstrByWidth(name,Math.max(0,in-x-66)),x+24,yy+4,TEXT,false);
            right(g,Integer.toString(stats.inside(k)),in,yy+4,TEXT);
            right(g,Integer.toString(stats.outside(k)),out,yy+4,TEXT);
        }
    }

    private void drawMaterials(GuiGraphics g,int mx,int my) {
        int in=x+w-67,out=x+w-10;
        line(g,label("block_id"),x+8,y+61,MUTED);
        right(g,label("inside"),in,y+61,MUTED);right(g,label("outside"),out,y+61,MUTED);
        var all=stats.materials();
        int start=page*pageSize();
        for(int i=start;i<Math.min(all.size(),start+pageSize());i++) {
            var f=all.get(i);int yy=y+71+(i-start)*17;
            if((i&1)==0) g.fill(x+7,yy,x+w-7,yy+16,0xff202f43);
            g.fill(x+10,yy+4,x+18,yy+12,color(f.material().kind()));
            String id=f.material().id();
            g.drawString(font,font.plainSubstrByWidth(id,Math.max(0,in-x-65)),x+24,yy+4,TEXT,false);
            right(g,Integer.toString(f.count().inside()),in,yy+4,TEXT);
            right(g,Integer.toString(f.count().outside()),out,yy+4,TEXT);
            if(mx>=x+7 && mx<x+w-7 && my>=yy && my<yy+16)
                g.renderTooltip(font,literal(id+" | "+kind(f.material().kind())),mx,my);
        }
    }
}

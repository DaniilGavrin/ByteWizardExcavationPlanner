package ru.bytewizard.excavationplanner.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import ru.bytewizard.excavationplanner.ExcavationPlanner;
import ru.bytewizard.excavationplanner.Plan;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.EnumSet;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

@EventBusSubscriber(modid=ExcavationPlanner.MODID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.GAME)
public final class PlannerClient {
    private static ClientLevel level;
    private static Path file;
    private static Plan plan;
    private static boolean loadFailed;
    private static boolean visible=true, dig=true, hazards=true, bounds=true;
    private static final Scanner scanner=new Scanner();
    private static final EnumSet<Scanner.Kind> enabled=EnumSet.allOf(Scanner.Kind.class);
    private static boolean openRequested;
    private static final KeyMapping OPEN=new KeyMapping("key.bwep.open",KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_F8,"key.categories.bwep");

    @EventBusSubscriber(modid=ExcavationPlanner.MODID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Keys {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) { event.register(OPEN); }
    }

    static Plan currentPlan() { return plan; }
    static boolean available() { return file!=null && !loadFailed; }
    static Scanner.Stats stats() { return scanner.stats(); }
    static boolean visible() { return visible; }
    static boolean bounds() { return bounds; }
    static void toggleVisible() { visible=!visible; }
    static void toggleBounds() { bounds=!bounds; }
        static boolean enabled(Scanner.Kind kind) { return enabled.contains(kind) && (kind==Scanner.Kind.DIG?dig:hazards); }
    static void toggleKind(Scanner.Kind kind) {
        // Restore a disabled master group without unexpectedly enabling its other categories.
        if(kind==Scanner.Kind.DIG && !dig) { dig=true;enabled.add(kind);return; }
        if(kind!=Scanner.Kind.DIG && !hazards) {
            hazards=true;
            enabled.removeIf(k->k!=Scanner.Kind.DIG);
            enabled.add(kind);return;
        }
        if(!enabled.remove(kind)) enabled.add(kind);
    }

    static String applyPlan(Plan next) {
        refreshWorld();
        if(!available()) return "World unavailable or project file invalid";
        try {
            if(next==null) {
                Files.deleteIfExists(file);plan=null;scanner.reset(level,null);
            } else commit(next);
            return null;
        } catch(IOException|IllegalArgumentException ex) { return ex.getMessage(); }
    }

    @SubscribeEvent
    public static void register(RegisterClientCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root=literal("bwep");
        root.executes(c->say("/bwep create <x1> <z1> <x2> <z2> <bottomY> <height>; add <height>; floor <number>; margin <1-16>; status; toggle; dig; hazards; bounds; clear; gui"));
        root.then(literal("gui").executes(c->{openRequested=true;return 1;}));
        root.then(literal("create").then(argument("x1",IntegerArgumentType.integer())
            .then(argument("z1",IntegerArgumentType.integer())
            .then(argument("x2",IntegerArgumentType.integer())
            .then(argument("z2",IntegerArgumentType.integer())
            .then(argument("bottomY",IntegerArgumentType.integer())
            .then(argument("height",IntegerArgumentType.integer(3,9)).executes(c->run(()->{
                if(plan!=null) throw new IllegalArgumentException("A plan already exists; use /bwep clear first");
                commit(Plan.create(n(c,"x1"),n(c,"z1"),n(c,"x2"),n(c,"z2"),n(c,"bottomY"),n(c,"height")));
            })))))))));
        root.then(literal("add").then(argument("height",IntegerArgumentType.integer(3,9))
            .executes(c->run(()->commit(requirePlan().addBelow(n(c,"height")))))));
        root.then(literal("floor").then(argument("number",IntegerArgumentType.integer(1,64))
            .executes(c->run(()->commit(requirePlan().select(n(c,"number")-1))))));
        root.then(literal("margin").then(argument("blocks",IntegerArgumentType.integer(1,16))
            .executes(c->run(()->commit(requirePlan().withMargin(n(c,"blocks")))))));
        root.then(literal("status").executes(c->run(()->say(status(requirePlan())))));
        root.then(literal("toggle").executes(c->run(()->{visible=!visible;say("Overlay: "+visible);})));
        root.then(literal("dig").executes(c->run(()->{dig=!dig;say("Excavation: "+dig);})));
        root.then(literal("hazards").executes(c->run(()->{hazards=!hazards;say("Hazards: "+hazards);})));
        root.then(literal("bounds").executes(c->run(()->{bounds=!bounds;say("Boundaries: "+bounds);})));
        root.then(literal("clear").executes(c->run(()->{
            Files.deleteIfExists(file);plan=null;scanner.reset(level,null);say("Plan cleared");
        })));
        event.getDispatcher().register(root);
    }

    private static int n(CommandContext<CommandSourceStack> c,String key) {
        return IntegerArgumentType.getInteger(c,key);
    }

    @FunctionalInterface private interface Action { void execute() throws IOException; }

    private static int run(Action action) {
        refreshWorld();
        if(file==null) return say("Planner 0.1.0 supports local singleplayer worlds only");
        if(loadFailed) return say("Project file could not be loaded. Back it up and repair/remove it before editing");
        try { action.execute();return 1; }
        catch(IOException|IllegalArgumentException ex) { say("Error: "+ex.getMessage());return 0; }
    }

    private static Plan requirePlan() {
        if(plan==null) throw new IllegalArgumentException("No plan; use /bwep create");
        return plan;
    }

    private static void commit(Plan p) throws IOException {
        p.validateHeight(level.getMinBuildHeight(),level.getMaxBuildHeight());
        PlanStore.write(file,p);
        plan=p;visible=true;scanner.reset(level,p);
        say(status(p));
    }

    private static String status(Plan p) {
        return "Floor "+(p.selected()+1)+"/"+p.floors().size()
            +" | X "+p.minX()+".."+p.maxX()+" | Y "+p.active().bottom()+".."+p.active().top()
            +" | Z "+p.minZ()+".."+p.maxZ()+" | margin "+p.margin()+" | "+scanner.status();
    }

    private static int say(String message) {
        var player=Minecraft.getInstance().player;
        if(player!=null) player.displayClientMessage(Component.literal("[BWEP] "+message),false);
        return 1;
    }

    private static void refreshWorld() {
        Minecraft mc=Minecraft.getInstance();
        ClientLevel current=mc.level;
        var server=mc.getSingleplayerServer();
        Path target=null;
        if(current!=null && server!=null) {
            String dimension=Base64.getUrlEncoder().withoutPadding().encodeToString(
                current.dimension().location().toString().getBytes(StandardCharsets.UTF_8));
            target=server.getWorldPath(LevelResource.ROOT).resolve("bytewizard_excavation_planner").resolve(dimension+".properties");
        }
        if(current==level && java.util.Objects.equals(target,file)) return;
        level=current;file=target;plan=null;loadFailed=false;
        if(file!=null) {
            try {
                plan=PlanStore.read(file);
                if(plan!=null) plan.validateHeight(level.getMinBuildHeight(),level.getMaxBuildHeight());
            } catch(IOException|IllegalArgumentException ex) {
                plan=null;loadFailed=true;say("Cannot read plan: "+ex.getMessage());
            }
        }
        scanner.reset(level,plan);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        refreshWorld();
        var mc=Minecraft.getInstance();
        while(OPEN.consumeClick()) if(mc.screen==null && mc.level!=null) openRequested=true;
        if(openRequested) {
            openRequested=false;
            if(mc.level!=null) mc.setScreen(new PlannerScreen());
        }
        if((visible || mc.screen instanceof PlannerScreen) && plan!=null && level!=null) scanner.tick(level);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL || !visible || plan==null
                || level==null || Minecraft.getInstance().level!=level) return;
        OverlayRenderer.render(event,level,plan,scanner,bounds,dig,hazards,enabled);
    }
}

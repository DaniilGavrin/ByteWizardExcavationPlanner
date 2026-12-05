package ru.bytewizard.excavationplanner.client;

import ru.bytewizard.excavationplanner.Plan;
import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Properties;

final class PlanStore {
    private PlanStore() {}

    static Plan read(Path path) throws IOException {
        if (!Files.exists(path)) return null;
        Properties p = new Properties();
        try (var in = Files.newInputStream(path)) { p.load(in); }
        if (!"1".equals(p.getProperty("format"))) throw new IOException("Unknown plan format");
        try {
            int count = number(p,"count");
            if (count < 1 || count > 64) throw new IllegalArgumentException("Invalid floor count");
            var floors = new ArrayList<Plan.Floor>();
            for(int i=0;i<count;i++) floors.add(new Plan.Floor(number(p,"floor."+i+".y"),number(p,"floor."+i+".height")));
            return new Plan(number(p,"minX"),number(p,"maxX"),number(p,"minZ"),number(p,"maxZ"),
                    floors,number(p,"selected"),number(p,"margin"));
        } catch (IllegalArgumentException ex) { throw new IOException("Invalid project",ex); }
    }

    private static int number(Properties p,String key) { return Integer.parseInt(p.getProperty(key)); }

    static void write(Path path,Plan plan) throws IOException {
        Files.createDirectories(path.getParent());
        Properties p=new Properties();
        p.setProperty("format","1");
        put(p,"minX",plan.minX()); put(p,"maxX",plan.maxX()); put(p,"minZ",plan.minZ()); put(p,"maxZ",plan.maxZ());
        put(p,"selected",plan.selected()); put(p,"margin",plan.margin()); put(p,"count",plan.floors().size());
        for(int i=0;i<plan.floors().size();i++) {
            put(p,"floor."+i+".y",plan.floors().get(i).bottom());
            put(p,"floor."+i+".height",plan.floors().get(i).height());
        }
        Path tmp=Files.createTempFile(path.getParent(),"plan-",".tmp");
        try {
            try(var out=Files.newOutputStream(tmp)) { p.store(out,"ByteWizard Excavation Planner"); }
            try { Files.move(tmp,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch(AtomicMoveNotSupportedException ex) { Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(tmp); }
    }

    private static void put(Properties p,String key,int value) { p.setProperty(key,Integer.toString(value)); }
}

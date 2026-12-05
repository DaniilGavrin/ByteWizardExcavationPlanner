package ru.bytewizard.excavationplanner;

import java.util.ArrayList;
import java.util.List;

/** Coordinates are inclusive. A floor is the air volume, not its structural slabs. */
public record Plan(int minX, int maxX, int minZ, int maxZ, List<Floor> floors, int selected, int margin) {
    public static final int GAP = 3;
    public record Floor(int bottom, int height) {
        public Floor {
            if (height < 3 || height > 9 || bottom < -4096 || bottom > 4096)
                throw new IllegalArgumentException("Invalid floor height or Y");
        }
        public int top() { return bottom + height - 1; }
    }

    public Plan {
        floors = List.copyOf(floors);
        if (minX < -29999984 || maxX > 29999984 || minZ < -29999984 || maxZ > 29999984
                || minX > maxX || minZ > maxZ || (long)maxX - minX + 1 > 128 || (long)maxZ - minZ + 1 > 128)
            throw new IllegalArgumentException("Footprint must be within world bounds and at most 128 x 128");
        if (floors.isEmpty() || floors.size() > 64 || selected < 0 || selected >= floors.size()
                || margin < 1 || margin > 16)
            throw new IllegalArgumentException("Invalid floors, selection or margin");
        for (int i = 1; i < floors.size(); i++)
            if (floors.get(i - 1).bottom() - floors.get(i).top() - 1 != GAP)
                throw new IllegalArgumentException("Exactly three untouched blocks must separate floors");
    }

    public static Plan create(int x1, int z1, int x2, int z2, int bottom, int height) {
        return new Plan(Math.min(x1,x2), Math.max(x1,x2), Math.min(z1,z2), Math.max(z1,z2),
                List.of(new Floor(bottom,height)), 0, 8);
    }

    public Floor active() { return floors.get(selected); }

    public Plan addBelow(int height) {
        Floor last = floors.getLast();
        var copy = new ArrayList<>(floors);
        copy.add(new Floor(last.bottom() - GAP - height, height));
        return new Plan(minX,maxX,minZ,maxZ,copy,copy.size()-1,margin);
    }

    public Plan select(int index) {
        return new Plan(minX,maxX,minZ,maxZ,floors,index,margin);
    }

    public Plan withMargin(int value) {
        return new Plan(minX,maxX,minZ,maxZ,floors,selected,value);
    }

    public boolean inside(int x,int y,int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ
                && y >= active().bottom() && y <= active().top();
    }

    public void validateHeight(int minY,int maxYExclusive) {
        for (Floor floor : floors)
            if (floor.bottom() < minY || floor.top() >= maxYExclusive)
                throw new IllegalArgumentException("Floor lies outside dimension build height");
    }
}

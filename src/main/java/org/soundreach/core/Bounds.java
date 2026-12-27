package org.soundreach.core;

/** Inclusive block-coordinate box in one dimension. */
public record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
    public Bounds {
        if (minX > maxX || minY > maxY || minZ > maxZ) {
            throw new ConfigException("bounds must be normalised: each minimum must be <= its maximum");
        }
    }

    public static Bounds corners(int x1, int y1, int z1, int x2, int y2, int z2) {
        return new Bounds(Math.min(x1, x2), Math.min(y1, y2), Math.min(z1, z2),
                Math.max(x1, x2), Math.max(y1, y2), Math.max(z1, z2));
    }

    public boolean contains(int x, int y, int z) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
    }
}

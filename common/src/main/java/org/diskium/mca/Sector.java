package org.diskium.mca;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.diskium.MultiplatformLogger;

public class Sector {
    static final int SECTOR_SIZE = 4096;
    byte[] data = new byte[SECTOR_SIZE];
    private int x;
    private int z;
    private boolean corrupted = true;

    /**
      * Creates sector from region file.
      *
      * @param file Region file.
      */
    public Sector(File file) {
        try (FileInputStream input = new FileInputStream(file)) {
            byte[] data = new byte[SECTOR_SIZE];

            int bytesRead = input.read(data);

            if (bytesRead != SECTOR_SIZE) {
                MultiplatformLogger.error(file.getName() + " is too small, cannot get world data.");
            }

            this.data = data;

            String fileName = file.getName();
            fileName = fileName.replace("r.", "");
            fileName = fileName.replace(".mca", "");

            String[] regionCoords = fileName.split("\\.");

            this.x = Integer.parseInt(regionCoords[0]);
            this.z = Integer.parseInt(regionCoords[1]);
            corrupted = false;
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            MultiplatformLogger.error("Cannot get coordinates from file name");
        } catch (IOException e) {
            MultiplatformLogger.error("Something went wrong while trying to read " + file.getName(), e);
        }
    }

    /**
      * Reads global chunk coordinates from non-empty entries in the loaded location table.
      *
      * @return coordinate pairs {@code {x, z}} in chunk units
      */
    public int[][] getChunks() {
        List<int[]> buffer = new ArrayList<>();

        for (int i = 0; i < 1024; i++) {
            int locationOffset = i * 4;
            byte b0 = this.data[locationOffset];
            byte b1 = this.data[locationOffset + 1];
            byte b2 = this.data[locationOffset + 2];
            byte b3 = this.data[locationOffset + 3];

            if (!(b0 == 0 && b1 == 0 && b2 == 0 && b3 == 0)) {
                buffer.add(new int[] {this.x * 32 + i % 32, this.z * 32 + i / 32});
            }
        }

        return buffer.toArray(int[][]::new);
    }

    public int getX() {
        return x;
    }

    public int getZ() {
        return z;
    }

    public boolean getCorruption() {
        return corrupted;
    }
}

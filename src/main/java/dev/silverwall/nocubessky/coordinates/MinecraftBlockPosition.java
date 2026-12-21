package dev.silverwall.nocubessky.coordinates;

/**
 * Small Minecraft-space block coordinate value used by the coordinate mapper.
 * This type deliberately avoids depending on Minecraft's BlockPos class.
 */
public record MinecraftBlockPosition(int x, int y, int z) {
}

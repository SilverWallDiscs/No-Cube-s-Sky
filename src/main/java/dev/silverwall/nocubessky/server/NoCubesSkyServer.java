package dev.silverwall.nocubessky.server;

import dev.silverwall.nocubessky.NoCubesSky;
import net.fabricmc.api.DedicatedServerModInitializer;

public final class NoCubesSkyServer implements DedicatedServerModInitializer {
    @Override
    public void onInitializeServer() {
        NoCubesSky.LOGGER.info("No Cube's Sky dedicated-server entrypoint initialized.");
    }
}

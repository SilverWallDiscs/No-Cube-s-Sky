package dev.silverwall.nocubessky.client;

import dev.silverwall.nocubessky.NoCubesSky;
import net.fabricmc.api.ClientModInitializer;

public final class NoCubesSkyClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        NoCubesSky.LOGGER.info("No Cube's Sky client entrypoint initialized.");
    }
}

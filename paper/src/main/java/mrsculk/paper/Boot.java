package mrsculk.paper;

import io.papermc.paper.plugin.bootstrap.BootstrapContext;
import io.papermc.paper.plugin.bootstrap.PluginBootstrap;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;

/** Offers the bundled datapack (lab structure, loot) before worlds load. */
@SuppressWarnings("UnstableApiUsage")
public final class Boot implements PluginBootstrap {
    @Override
    public void bootstrap(BootstrapContext context) {
        context.getLifecycleManager().registerEventHandler(LifecycleEvents.DATAPACK_DISCOVERY, e -> {
            try {
                e.registrar().discoverPack(Boot.class.getResource("/datapack").toURI(), "lab");
            } catch (URISyntaxException x) {
                throw new IllegalStateException(x);
            } catch (IOException x) {
                throw new UncheckedIOException(x);
            }
        });
    }
}

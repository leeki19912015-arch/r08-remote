package io.github.r08remote;

// Host bootstrap adapted from Anezium/R08-Access-Bridge (Apache-2.0).
import android.content.Context;
import com.anezium.ringhealth.RingHealthBackend;
import java.util.List;

final class RemoteHealthBackend extends RingHealthBackend {
    RemoteHealthBackend(Context app) { super(app); }

    @Override protected List<HostBootstrapCommand> additionalBootstrapCommands() {
        return List.of(
                new HostBootstrapCommand("host input mode", 0x3B,
                        AccessBridgeControlProtocol.touchConfig(1, 5)),
                new HostBootstrapCommand("host built-in mode off", 0x3B,
                        AccessBridgeControlProtocol.gestureOff()),
                new HostBootstrapCommand("host input wake", 0x3B,
                        AccessBridgeControlProtocol.touchWake(1)));
    }
}

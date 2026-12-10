package io.github.r08remote;

// Host bootstrap adapted from Anezium/R08-Access-Bridge (Apache-2.0).
import android.content.Context;
import com.anezium.ringhealth.RingHealthBackend;
import java.util.List;

final class RemoteHealthBackend extends RingHealthBackend {
    static final int TOUCH_SLEEP_MINUTES = 5;
    private static final int MEDIA_KEY_MODE = 1;

    RemoteHealthBackend(Context app) { super(app); }

    void wakeInputAfterIdle() {
        submitIdleHostCommand(inputWakeCommand("host input wake after idle"));
    }

    private static HostBootstrapCommand inputWakeCommand(String label) {
        return new HostBootstrapCommand(label, 0x3B,
                AccessBridgeControlProtocol.touchWake(MEDIA_KEY_MODE));
    }

    @Override protected List<HostBootstrapCommand> additionalBootstrapCommands() {
        return List.of(
                new HostBootstrapCommand("host input mode", 0x3B,
                        AccessBridgeControlProtocol.touchConfig(MEDIA_KEY_MODE, TOUCH_SLEEP_MINUTES)),
                new HostBootstrapCommand("host built-in mode off", 0x3B,
                        AccessBridgeControlProtocol.gestureOff()),
                inputWakeCommand("host input wake"));
    }
}

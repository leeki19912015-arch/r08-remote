package io.github.r08remote;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
public final class HealthAutosyncReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (HealthAutosyncScheduler.ACTION.equals(intent.getAction())) {
            HealthAutosyncScheduler.fire(context.getApplicationContext());
        }
    }
}

package com.hourflow.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        if (intent == null) return;
        AlarmScheduler.scheduleNext(ctx);
        AlarmScheduler.rescheduleAllTaskAlarms(ctx);
        HourFlowWidgetProvider.updateAll(ctx);
    }
}

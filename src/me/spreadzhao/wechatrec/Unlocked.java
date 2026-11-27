package me.spreadzhao.wechatrec;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
public final class Unlocked extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        ((RecorderApp) context.getApplicationContext()).afterUnlock();
    }
}

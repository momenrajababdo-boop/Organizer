package com.momen.organizer;
import android.content.*;
public class BootReceiver extends BroadcastReceiver {
 public void onReceive(Context c,Intent i){
  String json=c.getSharedPreferences("org_widget",0).getString("tasks","[]");
  MainActivity.Bridge bridge=new MainActivity.Bridge(c);bridge.updateTasks(json);
  bridge.updateMonthlyReminders(c.getSharedPreferences("org_monthly",0).getString("items","[]"));
  bridge.scheduleDailyReminders();
  bridge.scheduleReminders(c.getSharedPreferences("org_widget",0).getString("scheduled_reminders","[]"));
 }
}

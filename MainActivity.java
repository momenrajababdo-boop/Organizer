package com.momen.organizer;

import android.app.*;
import android.os.*;
import android.content.*;
import android.net.Uri;
import android.media.*;
import android.provider.OpenableColumns;
import android.webkit.*;
import java.text.*;
import java.util.*;
import org.json.*;

public class MainActivity extends Activity {
  private static final int PICK_ADHAN = 741;
  private WebView web;
  @Override public void onCreate(Bundle b) {
    super.onCreate(b);
    if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0)
      requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
    web = new WebView(this); web.setBackgroundColor(0xfff3f6fb);
    WebSettings s=web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
    web.setWebChromeClient(new WebChromeClient()); web.addJavascriptInterface(new Bridge(this),"OrganizerNative");
    web.loadUrl("file:///android_asset/index.html"); setContentView(web);
    ReminderReceiver.createChannels(this);new Bridge(this).scheduleDailyReminders();
  }
  @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
    super.onActivityResult(requestCode,resultCode,data);
    if(requestCode==PICK_ADHAN && resultCode==RESULT_OK && data!=null && data.getData()!=null) {
      Uri uri=data.getData();
      try { getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch(Exception ignored) {}
      getSharedPreferences("org_sounds",0).edit().putString("adhan_uri",uri.toString()).apply();
      ReminderReceiver.refreshPrayerChannel(this);
      if(web!=null) web.evaluateJavascript("document.getElementById('adhanStatus').textContent='تم حفظ ملف الأذان على هذا الهاتف.'",null);
    }
  }
  public static class Bridge {
    final Context c; final Activity activity; Bridge(Context c){this.activity=(c instanceof Activity)?(Activity)c:null;this.c=c.getApplicationContext();}
    @JavascriptInterface public void updateTasks(String json){try{c.getSharedPreferences("org_widget",0).edit().putString("tasks",json).apply();OrganizerWidget.updateAll(c);}catch(Exception ignored){}}
    @JavascriptInterface public void scheduleReminders(String json){
      try {
        JSONArray items=new JSONArray(json);
        c.getSharedPreferences("org_widget",0).edit().putString("scheduled_reminders",json).apply();
        AlarmManager am=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);
        // Cancel the previous generated schedule before applying the new one.
        for(int id=100;id<500;id++){
          Intent old=new Intent(c,ReminderReceiver.class).setAction("org.reminder."+id);
          PendingIntent pi=PendingIntent.getBroadcast(c,id,old,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
          am.cancel(pi);
        }
        for(int id=1000;id<1005;id++){
          PendingIntent old=PendingIntent.getBroadcast(c,id,new Intent(c,ReminderReceiver.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
          am.cancel(old);
        }
        if("false".equals(c.getSharedPreferences("org_prefs",0).getString("notifications","true")))return;
        for(int n=0;n<items.length();n++){
          JSONObject item=items.getJSONObject(n); int id=item.optInt("id",100+n);
          long when=item.optLong("when",0); if(when<=System.currentTimeMillis())continue;
          String kind=item.optString("kind","task");
          Intent in=new Intent(c,ReminderReceiver.class);
          if(!"prayer".equals(kind))in.setAction("org.reminder."+id);
          in.putExtra("id",id).putExtra("title",item.optString("title","تذكير Organizer"))
            .putExtra("kind",kind);
          if("prayer".equals(kind)){
            java.util.Calendar cal=java.util.Calendar.getInstance();cal.setTimeInMillis(when);
            String hhmm=String.format(java.util.Locale.US,"%02d:%02d",cal.get(java.util.Calendar.HOUR_OF_DAY),cal.get(java.util.Calendar.MINUTE));
            int prayerIndex=Math.max(0,Math.min(4,id-100));
            c.getSharedPreferences("org_prayer_times",0).edit().putString("name"+prayerIndex,item.optString("title","الصلاة")).putString("time"+prayerIndex,hhmm).apply();
            in.putExtra("prayer",true).putExtra("hhmm",hhmm).putExtra("index",prayerIndex);
          }
          int requestCode=("prayer".equals(kind)&&id>=100&&id<105)?1000+(id-100):id;
          PendingIntent pi=PendingIntent.getBroadcast(c,requestCode,in,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
          if(Build.VERSION.SDK_INT>=31&&am.canScheduleExactAlarms())am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);
          else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pi);
        }
      }catch(Exception ignored){}
    }
    @JavascriptInterface public void setPreference(String key,String value){c.getSharedPreferences("org_prefs",0).edit().putString(key,value).apply();if("notifications".equals(key)){if("false".equals(value)){cancelTaskAlarms();cancelPrayerAlarms();cancelMonthlyAlarms();cancelDailyAlarms();}else{updateMonthlyReminders(c.getSharedPreferences("org_monthly",0).getString("items","[]"));scheduleDailyReminders();}}else if("taskReminders".equals(key)){if("false".equals(value))cancelTaskAlarms();else { /* JavaScript reschedules the active task list. */ }}else if("prayerReminders".equals(key)){if("false".equals(value))cancelPrayerAlarms();else scheduleSavedPrayers();}else if("quietMode".equals(key)){ReminderReceiver.refreshTaskChannel(c);}}
    @JavascriptInterface public void setSound(String kind,String value){c.getSharedPreferences("org_sounds",0).edit().putString(kind+"_sound",value).apply();ReminderReceiver.refreshTaskChannel(c);}
    @JavascriptInterface public void chooseAdhan(){if(activity!=null){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("audio/*");activity.startActivityForResult(i,PICK_ADHAN);}}
    @JavascriptInterface public void previewAdhan(){String u=c.getSharedPreferences("org_sounds",0).getString("adhan_uri","");try{MediaPlayer mp=new MediaPlayer();if(!u.isEmpty())mp.setDataSource(c,Uri.parse(u));else mp.setDataSource(c,android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI);mp.setOnCompletionListener(MediaPlayer::release);mp.prepare();mp.start();}catch(Exception ignored){}}
    @JavascriptInterface public void updateMonthlyReminders(String json){try{c.getSharedPreferences("org_monthly",0).edit().putString("items",json).apply();AlarmManager am=(AlarmManager)c.getSystemService(ALARM_SERVICE);for(int i=0;i<100;i++){PendingIntent old=PendingIntent.getBroadcast(c,2000+i,new Intent(c,ReminderReceiver.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);am.cancel(old);}if("false".equals(c.getSharedPreferences("org_prefs",0).getString("notifications","true")))return;JSONArray a=new JSONArray(json);SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd HH:mm",Locale.US);f.setTimeZone(TimeZone.getDefault());for(int i=0;i<a.length()&&i<100;i++){String item=a.optString(i,"");java.util.regex.Matcher m=java.util.regex.Pattern.compile("(\\d{4}-\\d{2}-\\d{2})\\s+(\\d{2}:\\d{2})").matcher(item);if(!m.find())continue;Date d=f.parse(m.group(1)+" "+m.group(2));if(d==null||d.getTime()<=System.currentTimeMillis())continue;Intent in=new Intent(c,ReminderReceiver.class).putExtra("id",2000+i).putExtra("title",item.substring(0,m.start()).replace(" — ",""));PendingIntent pi=PendingIntent.getBroadcast(c,2000+i,in,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,d.getTime(),pi);}}catch(Exception ignored){}}
    @JavascriptInterface public void schedulePrayer(String name,String hhmm,int index){try{if(hhmm==null||!hhmm.matches("\\d{2}:\\d{2}"))return;c.getSharedPreferences("org_prayer_times",0).edit().putString("name"+index,name).putString("time"+index,hhmm).apply();if(!"false".equals(c.getSharedPreferences("org_prefs",0).getString("notifications","true"))&&!"false".equals(c.getSharedPreferences("org_prefs",0).getString("prayerReminders","true")))schedulePrayerAlarm(name,hhmm,index);}catch(Exception ignored){}}
    void schedulePrayerAlarm(String name,String hhmm,int index){try{if(hhmm==null||!hhmm.matches("\\d{2}:\\d{2}"))return;c.getSharedPreferences("org_prayer_times",0).edit().putString("name"+index,name).putString("time"+index,hhmm).apply();String[] p=hhmm.split(":");Calendar cal=Calendar.getInstance();cal.set(Calendar.HOUR_OF_DAY,Integer.parseInt(p[0]));cal.set(Calendar.MINUTE,Integer.parseInt(p[1]));cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);if(cal.getTimeInMillis()<=System.currentTimeMillis())cal.add(Calendar.DAY_OF_YEAR,1);Intent in=new Intent(c,ReminderReceiver.class).putExtra("id",1000+index).putExtra("title",name).putExtra("prayer",true).putExtra("hhmm",hhmm).putExtra("index",index);PendingIntent pi=PendingIntent.getBroadcast(c,1000+index,in,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);AlarmManager am=(AlarmManager)c.getSystemService(ALARM_SERVICE);if(Build.VERSION.SDK_INT>=23)am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,cal.getTimeInMillis(),pi);else am.set(AlarmManager.RTC_WAKEUP,cal.getTimeInMillis(),pi);}catch(Exception ignored){}}
    @JavascriptInterface public void scheduleDailyReminders(){if("false".equals(c.getSharedPreferences("org_prefs",0).getString("notifications","true")))return;scheduleDailyAlarm(8,0,3000,"تذكير الصباح","ابدأ يومك بالصلاة والورد ومراجعة خطتك.");scheduleDailyAlarm(21,0,3001,"تذكير المساء","راجع مهامك وجهّز خطة الغد.");}
    void scheduleDailyAlarm(int hour,int minute,int id,String title,String body){Calendar cal=Calendar.getInstance();cal.set(Calendar.HOUR_OF_DAY,hour);cal.set(Calendar.MINUTE,minute);cal.set(Calendar.SECOND,0);cal.set(Calendar.MILLISECOND,0);if(cal.getTimeInMillis()<=System.currentTimeMillis())cal.add(Calendar.DAY_OF_YEAR,1);Intent in=new Intent(c,ReminderReceiver.class).putExtra("id",id).putExtra("title",title).putExtra("body",body).putExtra("daily",true).putExtra("hour",hour).putExtra("minute",minute);PendingIntent pi=PendingIntent.getBroadcast(c,id,in,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);AlarmManager am=(AlarmManager)c.getSystemService(ALARM_SERVICE);am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,cal.getTimeInMillis(),pi);}
    void cancelTaskAlarms(){AlarmManager am=(AlarmManager)c.getSystemService(ALARM_SERVICE);for(int i=0;i<500;i++){PendingIntent pi=PendingIntent.getBroadcast(c,i,new Intent(c,ReminderReceiver.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);am.cancel(pi);}}
    void cancelDailyAlarms(){AlarmManager am=(AlarmManager)c.getSystemService(ALARM_SERVICE);for(int i=3000;i<=3001;i++){PendingIntent pi=PendingIntent.getBroadcast(c,i,new Intent(c,ReminderReceiver.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);am.cancel(pi);}}
    void cancelMonthlyAlarms(){AlarmManager am=(AlarmManager)c.getSystemService(ALARM_SERVICE);for(int i=0;i<100;i++){PendingIntent pi=PendingIntent.getBroadcast(c,2000+i,new Intent(c,ReminderReceiver.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);am.cancel(pi);}}
    void cancelPrayerAlarms(){AlarmManager am=(AlarmManager)c.getSystemService(ALARM_SERVICE);for(int i=0;i<5;i++){PendingIntent pi=PendingIntent.getBroadcast(c,1000+i,new Intent(c,ReminderReceiver.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);am.cancel(pi);}}
    void scheduleSavedPrayers(){for(int i=0;i<5;i++){String n=c.getSharedPreferences("org_prayer_times",0).getString("name"+i,"");String t=c.getSharedPreferences("org_prayer_times",0).getString("time"+i,"");if(!t.isEmpty())schedulePrayerAlarm(n,t,i);}}
    void scheduleTasks(String json){try{cancelTaskAlarms();if("false".equals(c.getSharedPreferences("org_prefs",0).getString("taskReminders","true"))||"false".equals(c.getSharedPreferences("org_prefs",0).getString("notifications","true")))return;JSONArray a=new JSONArray(json);AlarmManager am=(AlarmManager)c.getSystemService(ALARM_SERVICE);for(int i=0;i<a.length();i++){JSONObject t=a.getJSONObject(i);String time=t.optString("time","");if(time.length()<10||t.optBoolean("done"))continue;try{SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm",Locale.US);f.setTimeZone(TimeZone.getDefault());Date d=f.parse(time);if(d==null||d.getTime()<=System.currentTimeMillis())continue;Intent in=new Intent(c,ReminderReceiver.class).putExtra("id",i).putExtra("title",t.optString("name","مهمة Organizer"));PendingIntent pi=PendingIntent.getBroadcast(c,i,in,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,d.getTime(),pi);}catch(Exception ignored){}}}catch(Exception ignored){}}
  }
}

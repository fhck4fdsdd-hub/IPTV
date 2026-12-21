package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;

public final class Reminder extends BroadcastReceiver {
    static void set(MainActivity a,String title,long time){
        if(time<=System.currentTimeMillis()){a.toast(Labels.get(R.string.nw_event_already_started));return;}
        if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},42);
            a.toast(Labels.get(R.string.nw_select_reminder_again_after_granting_permission));return;
        }
        AlarmManager alarms=a.getSystemService(AlarmManager.class);
        Intent event=new Intent(a,Reminder.class).setData(Uri.parse("nightwave://sport/"+Store.hash(title+time))).putExtra("title",title).putExtra("time",time);
        PendingIntent callback=PendingIntent.getBroadcast(a,0,event,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        long at=Math.max(System.currentTimeMillis()+1000,time-300000);
        if(Build.VERSION.SDK_INT<31||alarms.canScheduleExactAlarms()){
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,callback);
            a.toast(Labels.get(R.string.nw_reminder)+AppTime.clock(at));
        }else{
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,callback);
            a.toast(Labels.get(R.string.nw_reminder_scheduled_android_may_delay_delivery));
        }
    }
    @Override public void onReceive(Context context,Intent event){
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("sport",Labels.get(R.string.nw_kickoff),NotificationManager.IMPORTANCE_HIGH));
        PendingIntent open=PendingIntent.getActivity(context,0,new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_IMMUTABLE);
        if(Build.VERSION.SDK_INT>=33&&context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)return;
        manager.notify(event.getDataString(),1,new Notification.Builder(context,"sport").setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(event.getStringExtra("title")).setContentText(Labels.get(R.string.nw_starts)+AppTime.clock(event.getLongExtra("time",0)))
            .setAutoCancel(true).setContentIntent(open).build());
    }
}

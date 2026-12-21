package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import org.json.JSONObject;
import java.util.*;

final class Recordings {
    static void purge(Context context,String slot){
        AlarmManager alarms=context.getSystemService(AlarmManager.class);
        for(String id:Recorder.db(context).getAll().keySet()){
            if(!slot.equals(Recorder.read(context,id).optString("slot","nightwave")))continue;
            alarms.cancel(Recorder.alarm(context,id));
            if(id.equals(Recorder.active))context.stopService(new Intent(context,Recorder.class));
            Recorder.db(context).edit().remove(id).apply();
            Recorder.file(context,id).delete();
        }
    }
    static String time(long millis){return AppTime.format(AppTime.RECORDING,millis);}
    static void manual(MainActivity a,Content item){
        new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_record_now_alt)+item.title)
            .setItems(new String[]{Labels.get(R.string.nw_15_minutes),Labels.get(R.string.nw_30_minutes),Labels.get(R.string.nw_60_minutes),Labels.get(R.string.nw_90_minutes),Labels.get(R.string.nw_120_minutes)},(d,n)->{
                long now=System.currentTimeMillis();
                confirm(a,item,item.title,now,now+60000L*new int[]{15,30,60,90,120}[n]);
            }).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();
    }
    static void confirm(MainActivity a,Content item,String title,long start,long end){
        long now=System.currentTimeMillis();
        boolean future=start>now;
        if(end<=now || end-Math.max(now,start)>Recorder.MAX){a.toast(Labels.get(R.string.nw_recording_duration_must_be_between_zero_and));return;}
        new AlertDialog.Builder(a).setTitle(title)
            .setMessage((future?"Start "+time(start):Labels.get(R.string.nw_from_now))+Labels.get(R.string.nw_end)+time(end)+
                Labels.get(R.string.nw_recording_needs_storage_and_a_stream_connection))
            .setPositiveButton(future?Labels.get(R.string.nw_schedule_recording):Labels.get(R.string.nw_record),(d,w)->a.locks.allow(item,
                ()->save(a,item,title,start,end),()->{})).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();
    }
    private static void save(MainActivity a,Content item,String title,long start,long end){
        save(a,item,title,start,end,false);
    }
    static String rule(Content c,String title){return "seriesTimer."+Store.hash(c.key())+"."+Store.hash(title.toLowerCase(Locale.ROOT));}
    static void toggle(MainActivity a,Content c,String title){
        Store store=new Store(a);String key=rule(c,title);
        boolean remove=store.p.contains(key);
        new AlertDialog.Builder(a).setTitle(title)
            .setMessage(remove?Labels.get(R.string.nw_stop_automatic_scheduling_existing_timers_will_remain):Labels.get(R.string.nw_record_all_future_broadcasts_with_this_exact)+c.title+Labels.get(R.string.nw_including_repeats_nightwave_checks_the_guide_at))
            .setPositiveButton(remove?Labels.get(R.string.nw_stop):Labels.get(R.string.nw_enable),(d,w)->a.locks.allow(c,()->{
                if(remove){store.p.edit().remove(key).apply();a.toast(Labels.get(R.string.nw_series_rule_removed));return;}
                if(Build.VERSION.SDK_INT>=31&&!a.getSystemService(AlarmManager.class).canScheduleExactAlarms()){
                    a.toast(Labels.get(R.string.nw_allow_alarms_and_reminders_first));
                    try{a.startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+a.getPackageName())));}catch(Exception ignored){}
                    return;
                }
                store.p.edit().putString(key,c.title+" · "+title).apply();a.toast(Labels.get(R.string.nw_series_rule_active));
                a.refreshRules();
            },()->{})).setNegativeButton(Labels.get(R.string.nw_back),null).show();
    }
    static void scan(MainActivity a,Content c,List<Content.Program> list){
        Store s=new Store(a);long now=System.currentTimeMillis();
        for(Content.Program p:list)if(p.start>now&&p.end>p.start&&p.end-p.start<=Recorder.MAX&&s.p.contains(rule(c,p.title))
            && !a.locks.locked(c)&&!Recorder.overlaps(a,p.start,p.end))save(a,c,p.title,p.start,p.end,true);
    }
    static void rules(MainActivity a){
        Store store=new Store(a);List<String> keys=new ArrayList<>(),labels=new ArrayList<>();
        store.p.getAll().forEach((key,value)->{if(key.startsWith("seriesTimer.")){keys.add(key);labels.add(value.toString());}});
        if(keys.isEmpty()){a.toast(Labels.get(R.string.nw_enable_a_series_rule_in_the_tv));return;}
        new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_stop_series_rule))
            .setItems(labels.toArray(new String[0]),(d,n)->new AlertDialog.Builder(a).setTitle(labels.get(n))
                .setMessage(Labels.get(R.string.nw_delete_rule_existing_timers_will_remain))
                .setPositiveButton(Labels.get(R.string.nw_delete),(b,w)->store.p.edit().remove(keys.get(n)).apply()).setNegativeButton(Labels.get(R.string.nw_back),null).show())
            .setNegativeButton(Labels.get(R.string.nw_back),null).show();
    }
    private static void save(MainActivity a,Content item,String title,long start,long end,boolean automatic){
        AlarmManager alarms=a.getSystemService(AlarmManager.class);
        if(start>System.currentTimeMillis() && Build.VERSION.SDK_INT>=31 && !alarms.canScheduleExactAlarms()){
            if(automatic)return;
            new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_alarms_and_reminders))
                .setMessage(Labels.get(R.string.nw_nightwave_needs_this_permission_to_start_on))
                .setPositiveButton(Labels.get(R.string.nw_settings),(d,w)->{
                    try{a.startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+a.getPackageName())));}
                    catch(Exception unavailable){a.toast(Labels.get(R.string.nw_scheduling_unavailable_on_this_device));}
                }).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();return;
        }
        if(Recorder.overlaps(a,start,end)){a.toast(Labels.get(R.string.nw_another_recording_overlaps));return;}
        String id=UUID.randomUUID().toString();
        try{
            String source=new Store(a).seal(new JSONObject().put("url",item.url).put("id",item.id).put("group",item.group).toString());
            JSONObject job=new JSONObject().put("title",title).put("channel",item.title).put("start",start)
                .put("end",end).put("slot",Store.slot(a)).put("status",Recorder.PLAN).put("source",source);
            Recorder.db(a).edit().putString(id,job.toString()).apply();
            if(start>System.currentTimeMillis()){
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,start,Recorder.alarm(a,id));
                if(!automatic)a.toast(Labels.get(R.string.nw_recording_scheduled)+time(start));
            }else{
                a.closePreview();a.startForegroundService(Recorder.intent(a,id));a.toast(Labels.get(R.string.nw_recording_starting));
            }
        }catch(Exception e){Recorder.db(a).edit().remove(id).apply();a.toast(Labels.get(R.string.nw_could_not_start_recording));}
    }
    static void library(MainActivity a){
        List<String> ids=new ArrayList<>(Recorder.db(a).getAll().keySet());
        ids.removeIf(id->!Store.slot(a).equals(Recorder.read(a,id).optString("slot","nightwave")));
        ids.sort(Comparator.comparingLong((String id)->Recorder.read(a,id).optLong("start")).reversed());
        if(ids.isEmpty()){a.toast(Labels.get(R.string.nw_no_recordings_open_the_guide_next_to));return;}
        String[] labels=new String[ids.size()];
        for(int i=0;i<ids.size();i++){
            String id=ids.get(i);
            JSONObject j=Recorder.read(a,id);
            String state=j.optString("status");
            if(Recorder.PLAN.equals(state) && j.optLong("end")<System.currentTimeMillis())state=Labels.get(R.string.nw_missed);
            if(Recorder.RUNNING.equals(state) && !id.equals(Recorder.active))state=Labels.get(R.string.nw_interrupted);
            labels[i]=j.optString("title")+"  ·  "+Labels.display(state)+"\n"+j.optString("channel")+"  ·  "+time(j.optLong("start"));
        }
        new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_recordings)).setItems(labels,(d,n)->actions(a,ids.get(n)))
            .setNegativeButton(Labels.get(R.string.nw_close),null).show();
    }
    private static void actions(MainActivity a,String id){
        JSONObject job=Recorder.read(a,id);
        AlertDialog.Builder dialog=new AlertDialog.Builder(a).setTitle(job.optString("title")).setNegativeButton(Labels.get(R.string.nw_back),(d,w)->library(a));
        if(id.equals(Recorder.active)){
            dialog.setPositiveButton(Labels.get(R.string.nw_stop_recording),(d,w)->a.startService(Recorder.intent(a,id).setAction("stop")));
        }else{
            if(Recorder.file(a,id).length()>=376)dialog.setPositiveButton(Labels.get(R.string.nw_play_alt),(d,w)->{
                try{
                    JSONObject source=new JSONObject(new Store(a).unseal(job.getString("source")));
                    a.closePreview();
                    a.startActivity(new Intent(a,PlayerActivity.class).putExtra("live",true)
                        .putExtra("key","LIVE:"+source.getString("id")).putExtra("group",source.getString("group"))
                        .putExtra("title",job.getString("title")).putExtra("url",Uri.fromFile(Recorder.file(a,id)).toString()));
                }catch(Exception error){a.toast(Labels.get(R.string.nw_cannot_read_recording));}
            });
            dialog.setNeutralButton(Labels.get(R.string.nw_remove),(d,w)->new AlertDialog.Builder(a).setTitle(Labels.get(R.string.nw_delete_recording_and_timer))
                .setNegativeButton(Labels.get(R.string.nw_cancel),null).setPositiveButton(Labels.get(R.string.nw_delete),(q,k)->{
                    if(id.equals(Recorder.active)){a.toast(Labels.get(R.string.nw_stop_recording_first_alt));return;}
                    a.getSystemService(AlarmManager.class).cancel(Recorder.alarm(a,id));
                    java.io.File file=Recorder.file(a,id);
                    if(file.exists() && !file.delete()){a.toast(Labels.get(R.string.nw_could_not_delete_file));return;}
                    Recorder.db(a).edit().remove(id).apply();
                }).show());
        }
        dialog.show();
    }
}

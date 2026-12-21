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
        new AlertDialog.Builder(a).setTitle("Jetzt aufnehmen · "+item.title)
            .setItems(new String[]{"15 Minuten","30 Minuten","60 Minuten","90 Minuten","120 Minuten"},(d,n)->{
                long now=System.currentTimeMillis();
                confirm(a,item,item.title,now,now+60000L*new int[]{15,30,60,90,120}[n]);
            }).setNegativeButton("Abbrechen",null).show();
    }
    static void confirm(MainActivity a,Content item,String title,long start,long end){
        long now=System.currentTimeMillis();
        boolean future=start>now;
        if(end<=now || end-Math.max(now,start)>Recorder.MAX){a.toast("Aufnahmedauer muss zwischen 0 und 6 Stunden liegen.");return;}
        new AlertDialog.Builder(a).setTitle(title)
            .setMessage((future?"Start "+time(start):"Ab jetzt")+" · Ende "+time(end)+
                "\n\nDie Aufnahme benötigt Speicherplatz und eine Stream-Verbindung. Eine laufende Vorschau wird bei Sofortaufnahme geschlossen. Nur für unverschlüsselte TS-Streams und HLS mit TS-Segmenten.")
            .setPositiveButton(future?"Aufnahme planen":"Aufnehmen",(d,w)->a.locks.allow(item,
                ()->save(a,item,title,start,end),()->{})).setNegativeButton("Abbrechen",null).show();
    }
    private static void save(MainActivity a,Content item,String title,long start,long end){
        save(a,item,title,start,end,false);
    }
    static String rule(Content c,String title){return "seriesTimer."+Store.hash(c.key())+"."+Store.hash(title.toLowerCase(Locale.ROOT));}
    static void toggle(MainActivity a,Content c,String title){
        Store store=new Store(a);String key=rule(c,title);
        boolean remove=store.p.contains(key);
        new AlertDialog.Builder(a).setTitle(title)
            .setMessage(remove?"Automatische Planung beenden? Bereits geplante Timer bleiben erhalten.":"Alle künftigen Sendungen mit genau diesem Titel auf "+c.title+" aufnehmen, auch Wiederholungen? NightWave prüft das EPG beim Start und beim Öffnen des Programms. Bei Konflikten bleibt der erste Timer bestehen.")
            .setPositiveButton(remove?"Beenden":"Aktivieren",(d,w)->a.locks.allow(c,()->{
                if(remove){store.p.edit().remove(key).apply();a.toast("Serienregel entfernt");return;}
                if(Build.VERSION.SDK_INT>=31&&!a.getSystemService(AlarmManager.class).canScheduleExactAlarms()){
                    a.toast("Bitte zuerst Alarme und Erinnerungen erlauben");
                    try{a.startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+a.getPackageName())));}catch(Exception ignored){}
                    return;
                }
                store.p.edit().putString(key,c.title+" · "+title).apply();a.toast("Serienregel aktiv");
                a.refreshRules();
            },()->{})).setNegativeButton("Zurück",null).show();
    }
    static void scan(MainActivity a,Content c,List<Content.Program> list){
        Store s=new Store(a);long now=System.currentTimeMillis();
        for(Content.Program p:list)if(p.start>now&&p.end>p.start&&p.end-p.start<=Recorder.MAX&&s.p.contains(rule(c,p.title))
            && !a.locks.locked(c)&&!Recorder.overlaps(a,p.start,p.end))save(a,c,p.title,p.start,p.end,true);
    }
    static void rules(MainActivity a){
        Store store=new Store(a);List<String> keys=new ArrayList<>(),labels=new ArrayList<>();
        store.p.getAll().forEach((key,value)->{if(key.startsWith("seriesTimer.")){keys.add(key);labels.add(value.toString());}});
        if(keys.isEmpty()){a.toast("Serienregeln im EPG bei einer Sendung aktivieren");return;}
        new AlertDialog.Builder(a).setTitle("Serienregel beenden")
            .setItems(labels.toArray(new String[0]),(d,n)->new AlertDialog.Builder(a).setTitle(labels.get(n))
                .setMessage("Regel löschen? Bestehende Timer bleiben erhalten.")
                .setPositiveButton("Löschen",(b,w)->store.p.edit().remove(keys.get(n)).apply()).setNegativeButton("Zurück",null).show())
            .setNegativeButton("Zurück",null).show();
    }
    private static void save(MainActivity a,Content item,String title,long start,long end,boolean automatic){
        AlarmManager alarms=a.getSystemService(AlarmManager.class);
        if(start>System.currentTimeMillis() && Build.VERSION.SDK_INT>=31 && !alarms.canScheduleExactAlarms()){
            if(automatic)return;
            new AlertDialog.Builder(a).setTitle("Alarme und Erinnerungen")
                .setMessage("Für einen pünktlichen Start benötigt NightWave diese Freigabe. Danach bitte die Sendung erneut auswählen.")
                .setPositiveButton("Einstellungen",(d,w)->{
                    try{a.startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+a.getPackageName())));}
                    catch(Exception unavailable){a.toast("Zeitplanung auf diesem Gerät nicht verfügbar.");}
                }).setNegativeButton("Abbrechen",null).show();return;
        }
        if(Recorder.overlaps(a,start,end)){a.toast("Eine andere Aufnahme überschneidet sich.");return;}
        String id=UUID.randomUUID().toString();
        try{
            String source=new Store(a).seal(new JSONObject().put("url",item.url).put("id",item.id).put("group",item.group).toString());
            JSONObject job=new JSONObject().put("title",title).put("channel",item.title).put("start",start)
                .put("end",end).put("slot",Store.slot(a)).put("status",Recorder.PLAN).put("source",source);
            Recorder.db(a).edit().putString(id,job.toString()).apply();
            if(start>System.currentTimeMillis()){
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,start,Recorder.alarm(a,id));
                if(!automatic)a.toast("Aufnahme geplant · "+time(start));
            }else{
                a.closePreview();a.startForegroundService(Recorder.intent(a,id));a.toast("Aufnahme startet");
            }
        }catch(Exception e){Recorder.db(a).edit().remove(id).apply();a.toast("Aufnahme konnte nicht gestartet werden.");}
    }
    static void library(MainActivity a){
        List<String> ids=new ArrayList<>(Recorder.db(a).getAll().keySet());
        ids.removeIf(id->!Store.slot(a).equals(Recorder.read(a,id).optString("slot","nightwave")));
        ids.sort(Comparator.comparingLong((String id)->Recorder.read(a,id).optLong("start")).reversed());
        if(ids.isEmpty()){a.toast("Keine Aufnahmen. Öffne EPG neben einem Sender.");return;}
        String[] labels=new String[ids.size()];
        for(int i=0;i<ids.size();i++){
            String id=ids.get(i);
            JSONObject j=Recorder.read(a,id);
            String state=j.optString("status");
            if(Recorder.PLAN.equals(state) && j.optLong("end")<System.currentTimeMillis())state="Verpasst";
            if(Recorder.RUNNING.equals(state) && !id.equals(Recorder.active))state="Unterbrochen";
            labels[i]=j.optString("title")+"  ·  "+state+"\n"+j.optString("channel")+"  ·  "+time(j.optLong("start"));
        }
        new AlertDialog.Builder(a).setTitle("Aufnahmen").setItems(labels,(d,n)->actions(a,ids.get(n)))
            .setNegativeButton("Schließen",null).show();
    }
    private static void actions(MainActivity a,String id){
        JSONObject job=Recorder.read(a,id);
        AlertDialog.Builder dialog=new AlertDialog.Builder(a).setTitle(job.optString("title")).setNegativeButton("Zurück",(d,w)->library(a));
        if(id.equals(Recorder.active)){
            dialog.setPositiveButton("Aufnahme beenden",(d,w)->a.startService(Recorder.intent(a,id).setAction("stop")));
        }else{
            if(Recorder.file(a,id).length()>=376)dialog.setPositiveButton("Abspielen",(d,w)->{
                try{
                    JSONObject source=new JSONObject(new Store(a).unseal(job.getString("source")));
                    a.closePreview();
                    a.startActivity(new Intent(a,PlayerActivity.class).putExtra("live",true)
                        .putExtra("key","LIVE:"+source.getString("id")).putExtra("group",source.getString("group"))
                        .putExtra("title",job.getString("title")).putExtra("url",Uri.fromFile(Recorder.file(a,id)).toString()));
                }catch(Exception error){a.toast("Aufnahme nicht lesbar.");}
            });
            dialog.setNeutralButton("Entfernen",(d,w)->new AlertDialog.Builder(a).setTitle("Aufnahme und Planung löschen?")
                .setNegativeButton("Abbrechen",null).setPositiveButton("Löschen",(q,k)->{
                    if(id.equals(Recorder.active)){a.toast("Bitte zuerst die Aufnahme beenden.");return;}
                    a.getSystemService(AlarmManager.class).cancel(Recorder.alarm(a,id));
                    java.io.File file=Recorder.file(a,id);
                    if(file.exists() && !file.delete()){a.toast("Datei konnte nicht gelöscht werden.");return;}
                    Recorder.db(a).edit().remove(id).apply();
                }).show());
        }
        dialog.show();
    }
}

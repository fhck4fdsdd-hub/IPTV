package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import android.os.*;
import android.net.Uri;
import android.widget.Toast;
import java.io.*;
import java.util.*;
import org.json.JSONObject;

public final class Recorder extends Service {
    private static final String CHANNEL="recordings";
    static final String PLAN="Geplant",RUNNING="Aufnahme läuft",DONE="Gespeichert";
    static final long MAX=6*3600000L;
    static String active;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private Thread transfer;
    private Capture capture;
    private PowerManager.WakeLock wake;
    private boolean stopped;
    private Runnable deadline;
    static SharedPreferences db(Context c){return c.getSharedPreferences("recordings",0);}
    static File file(Context c,String id){return new File(c.getFilesDir(),UUID.fromString(id)+".ts");}
    static Intent intent(Context c,String id){
        return new Intent(c,Recorder.class).setData(Uri.parse("nightwave://record/"+id));
    }
    static PendingIntent alarm(Context c,String id){
        return PendingIntent.getForegroundService(c,0,intent(c,id),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    static JSONObject read(Context c,String id){
        try{return new JSONObject(db(c).getString(id,"{}"));}catch(Exception e){return new JSONObject();}
    }
    static void state(Context c,String id,String status){
        try{
            JSONObject job=read(c,id);
            if(job.has("end"))db(c).edit().putString(id,job.put("status",status).toString()).apply();
        }catch(Exception ignored){}
    }
    static boolean overlaps(Context c,long start,long end){
        for(String id:db(c).getAll().keySet()){
            JSONObject j=read(c,id);
            if((PLAN.equals(j.optString("status"))||id.equals(active)) &&
                j.optLong("start")<end && j.optLong("end")>start)return true;
        }
        return false;
    }
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null || intent.getData()==null){if(active==null)stopSelf();return START_NOT_STICKY;}
        String id=intent.getData().getLastPathSegment();
        if("stop".equals(intent.getAction())){
            if(id.equals(active))halt();else if(active==null)stopSelf();
            return START_NOT_STICKY;
        }
        JSONObject job=read(this,id);
        if(!PLAN.equals(job.optString("status"))){if(active==null)stopSelf();return START_NOT_STICKY;}
        if(active!=null){state(this,id,"Bereits eine Aufnahme aktiv");return START_NOT_STICKY;}
        long remaining=Math.min(MAX,job.optLong("end")-System.currentTimeMillis());
        if(remaining<=0){state(this,id,"Verpasst");stopSelf();return START_NOT_STICKY;}
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"TV-Aufnahmen",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,0,intent(this,id).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        Notification notification=new Notification.Builder(this,CHANNEL)
            .setSmallIcon(android.R.drawable.presence_video_online).setContentTitle("NightWave · Aufnahme")
            .setContentText("TV-Aufnahme läuft").setOngoing(true)
            .addAction(new Notification.Action.Builder(android.R.drawable.ic_media_pause,"Beenden",stop).build()).build();
        try{
            startForeground(81,notification);
            wake=getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"NightWave:Record");
            wake.acquire(remaining+30000);
        }catch(RuntimeException refused){state(this,id,"Start nicht möglich");stopSelf();return START_NOT_STICKY;}
        active=id;capture=new Capture();stopped=false;state(this,id,RUNNING);
        deadline=this::halt;timer.postDelayed(deadline,remaining);
        transfer=new Thread(()->{
            File destination=file(this,id);
            boolean failed=false;
            try{
                JSONObject info=new JSONObject(new Store(this).unseal(job.getString("source")));
                capture.run(info.getString("url"),destination);
            }catch(Exception error){failed=true;}
            boolean error=failed;
            if(!db(this).contains(id))destination.delete();
            timer.post(()->{
                if(!id.equals(active))return;
                String status=destination.length()<376?"Fehler · Stream oder Speicher prüfen":
                    error && !stopped?"Teilaufnahme":DONE;
                state(this,id,status);
                Toast.makeText(this,"Aufnahme · "+status,Toast.LENGTH_LONG).show();
                timer.removeCallbacks(deadline);
                active=null;transfer=null;
                if(wake.isHeld())wake.release();
                stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
            });
        },"NightWave-Recorder");
        transfer.start();
        return START_NOT_STICKY;
    }
    private void halt(){
        stopped=true;
        if(capture!=null)capture.stop();
        if(transfer!=null)transfer.interrupt();
    }
    @Override public void onDestroy(){
        halt();timer.removeCallbacksAndMessages(null);
        if(wake!=null && wake.isHeld())wake.release();
        if(active!=null)state(this,active,"Unterbrochen");
        active=null;super.onDestroy();
    }
}

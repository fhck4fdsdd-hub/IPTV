package at.nightwave.iptv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import java.util.*;

public final class PlayerActivity extends Activity {
    private static List<Content> pendingQueue;
    private static int pendingIndex;
    static synchronized void setQueue(List<Content> items,int index) { pendingQueue=new ArrayList<>(items);pendingIndex=index; }
    private Playback playback;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        List<Content> queue;
        int index;
        long savedPosition=-1;
        boolean wasPlaying=true;
        Intent i=getIntent();String seriesKey=i.getStringExtra("seriesKey");if(seriesKey==null)seriesKey="";
        synchronized(PlayerActivity.class) {
            queue=pendingQueue;index=pendingIndex;pendingQueue=null;
        }
        if(queue==null||queue.isEmpty()||index<0||index>=queue.size()) {
            Content.Kind k=i.getBooleanExtra("live",false)?Content.Kind.LIVE:Content.Kind.MOVIE;
            if(!seriesKey.isEmpty())k=Content.Kind.EPISODE;
            String key=b==null?i.getStringExtra("key"):b.getString("key");String id=key!=null&&key.contains(":")?key.substring(key.indexOf(':')+1):"";
            queue=new ArrayList<>();queue.add(new Content(k,id,b==null?i.getStringExtra("title"):b.getString("title"),b==null?i.getStringExtra("group"):b.getString("group"),"",b==null?i.getStringExtra("url"):b.getString("url"),"","","","","",0,0));index=0;
        }
        if(b!=null) {
            int restored=b.getInt("index",index);if(restored>=0 && restored<queue.size())index=restored;
            savedPosition=b.getLong("position",-1);wasPlaying=b.getBoolean("playing",true);
        }
        playback=new Playback(this,queue,index,seriesKey,this::finish);
        setContentView(playback);
        playback.fullscreen(true);
        authorize(savedPosition,wasPlaying);
    }
    private void authorize(long position,boolean play){
        playback.locks.allow(playback.item(),()->playback.start(position,play),this::finish);
    }
    @Override protected void onRestart(){
        super.onRestart();
        authorize(playback.position(),playback.playing());
    }
    @Override protected void onStop(){playback.stop();super.onStop();}
    @Override protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);
        Content item=playback.item();
        b.putInt("index",playback.index());
        b.putLong("position",playback.position());
        b.putBoolean("playing",playback.playing());
        b.putString("group",item.group);
        b.putString("url",item.url); b.putString("title",item.title); b.putString("key",item.key());
    }
}

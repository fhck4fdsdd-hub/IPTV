package at.nightwave.iptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import android.content.Intent;
import android.graphics.Color;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import java.util.*;

public final class PlayerActivity extends Activity {
    private static List<Content> pendingQueue;
    private static int pendingIndex;
    static synchronized void setQueue(List<Content> items,int index) { pendingQueue=new ArrayList<>(items);pendingIndex=index; }
    private final Handler handler=new Handler(Looper.getMainLooper());
    private List<Content> queue;private int index;private ExoPlayer player;private PlayerView view;
    private Store store;private TextView title,message,prev,next;private LinearLayout errorBox;private String seriesKey="";
    private boolean wasPlaying=true;private long savedPosition=-1;
    private final Runnable tick=new Runnable() {public void run(){saveProgress();handler.postDelayed(this,8000);}};
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);store=new Store(this);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        Intent i=getIntent();seriesKey=i.getStringExtra("seriesKey");if(seriesKey==null)seriesKey="";
        synchronized(PlayerActivity.class) {
            queue=pendingQueue;index=pendingIndex;pendingQueue=null;
        }
        if(queue==null||queue.isEmpty()||index<0||index>=queue.size()) {
            Content.Kind k=i.getBooleanExtra("live",false)?Content.Kind.LIVE:Content.Kind.MOVIE;
            if(!seriesKey.isEmpty())k=Content.Kind.EPISODE;
            String key=i.getStringExtra("key");String id=key!=null&&key.contains(":")?key.substring(key.indexOf(':')+1):"";
            queue=new ArrayList<>();queue.add(new Content(k,id,i.getStringExtra("title"),"","",i.getStringExtra("url"),"","","","","",0,0));index=0;
        }
        if(b!=null) {
            int restored=b.getInt("index",index);if(restored<queue.size())index=restored;
            savedPosition=b.getLong("position",-1);wasPlaying=b.getBoolean("playing",true);
        }
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Color.BLACK);
        LinearLayout toolbar=new LinearLayout(this);toolbar.setOrientation(LinearLayout.HORIZONTAL);toolbar.setGravity(Gravity.CENTER_VERTICAL);toolbar.setPadding(dp(10),dp(5),dp(10),dp(5));toolbar.setBackgroundColor(0xff0b111c);
        TextView back=button("‹  Zurück",()->finish());toolbar.addView(back);
        title=new TextView(this);title.setTextColor(Color.WHITE);title.setTextSize(17);title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setPadding(dp(12),0,dp(8),0);toolbar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        prev=button("‹",()->switchItem(index-1));prev.setContentDescription("Vorheriger Inhalt");toolbar.addView(prev);
        next=button("›",()->switchItem(index+1));next.setContentDescription("Nächster Inhalt");toolbar.addView(next);TextView external=button("Extern",()->externalPlayer());external.setContentDescription("Mit externem Videoplayer öffnen");toolbar.addView(external);
        root.addView(toolbar,new LinearLayout.LayoutParams(-1,-2));
        view=new PlayerView(this);view.setUseController(true);view.setControllerShowTimeoutMs(5000);view.setShowNextButton(false);view.setShowPreviousButton(false);
        root.addView(view,new LinearLayout.LayoutParams(-1,0,1));
        errorBox=new LinearLayout(this);errorBox.setOrientation(LinearLayout.HORIZONTAL);errorBox.setGravity(Gravity.CENTER_VERTICAL);errorBox.setPadding(dp(10),dp(8),dp(10),dp(8));errorBox.setBackgroundColor(0xff192534);
        message=new TextView(this);message.setTextColor(Color.WHITE);message.setTextSize(14);errorBox.addView(message,new LinearLayout.LayoutParams(0,-2,1));errorBox.addView(button("Erneut versuchen",()->startItem(savedPosition,true)));
        errorBox.setVisibility(View.GONE);root.addView(errorBox,new LinearLayout.LayoutParams(-1,-2));
        setContentView(root);view.requestFocus();
    }
    int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    TextView button(String str,Runnable action) {
        TextView t=new TextView(this);t.setText(str);t.setTextColor(Color.WHITE);t.setTextSize(17);t.setGravity(Gravity.CENTER);t.setPadding(dp(15),dp(10),dp(15),dp(10));
        android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused},rect(0xff263c4b,0xff42e8d0));bg.addState(new int[]{},rect(0xff182534,0));
        t.setBackground(bg);t.setFocusable(true);t.setClickable(true);t.setOnClickListener(v->action.run());return t;
    }
    android.graphics.drawable.GradientDrawable rect(int color,int border){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(6));if(border!=0)d.setStroke(dp(2),border);return d;}
    @Override protected void onStart() {super.onStart();if(player==null)startItem(savedPosition,wasPlaying);handler.removeCallbacks(tick);handler.postDelayed(tick,8000);}
    @Override protected void onStop() {
        handler.removeCallbacks(tick); if(player!=null){saveProgress();savedPosition=player.getCurrentPosition();wasPlaying=player.getPlayWhenReady();view.setPlayer(null);player.release();player=null;}super.onStop();
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putInt("index",index);b.putLong("position",player!=null?player.getCurrentPosition():savedPosition);b.putBoolean("playing",player!=null?player.getPlayWhenReady():wasPlaying);}
    private void externalPlayer(){
        if(queue==null||queue.isEmpty()||!Network.webUrl(queue.get(index).url))return;
        Content item=queue.get(index);
        new AlertDialog.Builder(this).setTitle("Externen Videoplayer verwenden?")
            .setMessage("Die Stream-Adresse kann Anbieter-Zugangsdaten enthalten. Nur an eine vertrauenswürdige, auf deinem Gerät installierte Player-App weitergeben. Der Fortschritt im externen Player wird nicht in NightWave gespeichert.")
            .setNegativeButton("Abbrechen",null).setPositiveButton("Player auswählen",(d,w)->{
                try{
                    saveProgress();
                    if(player!=null)player.pause();
                    Intent play=new Intent(Intent.ACTION_VIEW);play.setDataAndType(Uri.parse(item.url),"video/*");
                    startActivity(Intent.createChooser(play,"Videoplayer auswählen"));
                }catch(Exception e){Toast.makeText(this,"Kein kompatibler externer Videoplayer verfügbar.",Toast.LENGTH_LONG).show();}
            }).show();
    }
    private void saveProgress() {
        if(player==null||queue.isEmpty()||queue.get(index).kind==Content.Kind.LIVE)return;
        long duration=player.getDuration(),position=player.getCurrentPosition();
        if(duration>0&&duration!=C.TIME_UNSET){store.progress(queue.get(index).key(),position,duration);if(!seriesKey.isEmpty()&&position>3000&&position<duration-10000)store.seriesProgress(seriesKey,true);}
    }
    private void switchItem(int target){
        if(target<0||target>=queue.size())return;
        saveProgress();index=target;savedPosition=-1;startItem(-1,true);
    }
    private void startItem(long position,boolean play) {
        if(player!=null){view.setPlayer(null);player.release();player=null;}
        errorBox.setVisibility(View.GONE);Content item=queue.get(index);
        getIntent().putExtra("url",item.url).putExtra("key",item.key()).putExtra("title",item.title).putExtra("live",item.kind==Content.Kind.LIVE);
        title.setText(item.title);prev.setVisibility(index>0?View.VISIBLE:View.GONE);next.setVisibility(index+1<queue.size()?View.VISIBLE:View.GONE);
        if(!Network.webUrl(item.url)){message.setText("Stream-Adresse ist ungültig.");errorBox.setVisibility(View.VISIBLE);return;}
        player=new ExoPlayer.Builder(this).build();view.setPlayer(player);
        player.setAudioAttributes(AudioAttributes.DEFAULT,true);player.setHandleAudioBecomingNoisy(true);
        player.addListener(new Player.Listener(){
            @Override public void onPlayerError(PlaybackException error){savedPosition=player==null?0:player.getCurrentPosition();message.setText("Wiedergabe nicht möglich. Prüfe den Stream, die Verbindung und deinen IPTV-Zugang.");errorBox.setVisibility(View.VISIBLE);}
            @Override public void onPlaybackStateChanged(int state){
                if(state==Player.STATE_ENDED){saveProgress();if(item.kind==Content.Kind.EPISODE&&index+1<queue.size())handler.post(()->{if(player!=null&&queue.get(index)==item)switchItem(index+1);});}
            }
        });
        player.setMediaItem(MediaItem.fromUri(item.url));
        long resume=position>=0?position:store.position(item.key());
        if(item.kind!=Content.Kind.LIVE&&resume>0)player.seekTo(resume);
        player.prepare();player.setPlayWhenReady(play);view.showController();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if(event.getAction()==KeyEvent.ACTION_DOWN){
            if(event.getKeyCode()==KeyEvent.KEYCODE_CHANNEL_UP){switchItem(index+1);return true;}
            if(event.getKeyCode()==KeyEvent.KEYCODE_CHANNEL_DOWN){switchItem(index-1);return true;}
        }
        return super.dispatchKeyEvent(event);
    }
}

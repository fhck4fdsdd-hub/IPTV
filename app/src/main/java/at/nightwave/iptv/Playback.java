package at.nightwave.iptv;

import android.app.*;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerControlView;
import androidx.media3.ui.PlayerView;
import java.util.List;

/** One attached video surface per session. Resizing never replaces the media item. */
final class Playback extends FrameLayout {
    enum State { IDLE, LOADING, PREVIEW, FULLSCREEN, PAUSED, ERROR }
    private final Activity host;
    private final Store store;
    private final List<Content> queue;
    private final String seriesKey;
    private final Runnable back;
    private final PlayerView video;
    private final PlayerOptions options;
    private final PlayerControlView controls;
    private final FrameLayout chrome;
    private final Intro spinner;
    final ChannelLock locks;
    private final TextView title, subtitle, prev, next, retry;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private State state=State.IDLE;
    private boolean full, touching, hiding, resumePlay=true;
    private long position=-1;
    private int index;
    java.util.function.Consumer<Content> onChannelChanged;
    private final Runnable tick=new Runnable(){
        public void run(){saveProgress();handler.postDelayed(this,8000);}
    };
    private final Runnable timeout=this::hide;

    Playback(Activity a,List<Content> items,int start,String series,Runnable exit){
        super(a);
        locks=new ChannelLock(a);
        host=a; store=new Store(a); queue=items; index=start; seriesKey=series; back=exit;
        setBackgroundColor(Color.BLACK);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        inflate(a,R.layout.playback,this);
        video=findViewById(R.id.video);
        options=new PlayerOptions(a,video);
        chrome=findViewById(R.id.chrome);
        controls=findViewById(R.id.controls);
        controls.setShowNextButton(false);
        controls.setShowPreviousButton(false);
        controls.setShowSubtitleButton(true);
        controls.setShowTimeoutMs(0);
        controls.show();
        View gear=controls.findViewById(androidx.media3.ui.R.id.exo_settings);
        if(gear!=null)gear.setOnClickListener(v->options.open(player,this::externalPlayer,this::showQueue));
        View fade=new View(a);
        fade.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{0xea060d18,0x91060d18,0x00060d18}));
        chrome.addView(fade,0,new LayoutParams(-1,dp(138),Gravity.BOTTOM));
        LinearLayout bar=new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14),dp(14),dp(14),dp(30));
        bar.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xf408101d,0x9908101d,0x0008101d}));
        TextView leave=button("‹",back);leave.setContentDescription("Zurück");bar.addView(leave);
        title=new TextView(a);
        title.setTextColor(Color.WHITE);
        title.setTextSize(19);title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setSingleLine();
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setPadding(dp(8),0,dp(8),0);
        LinearLayout caption=new LinearLayout(a);
        caption.setOrientation(LinearLayout.VERTICAL);
        caption.addView(title);
        subtitle=new TextView(a);
        subtitle.setTextColor(Ui.ACCENT);subtitle.setTextSize(12);subtitle.setSingleLine();
        subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        subtitle.setPadding(dp(8),dp(2),dp(8),0);
        caption.addView(subtitle);
        bar.addView(caption,new LinearLayout.LayoutParams(0,-2,1));
        prev=button("‹",()->switchItem(index-1));
        next=button("›",()->switchItem(index+1));
        prev.setContentDescription("Vorheriger Inhalt");
        next.setContentDescription("Nächster Inhalt");
        bar.addView(prev);
        LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(-2,-2);
        gap.setMargins(dp(6),0,dp(6),0);
        bar.addView(next,gap);
        TextView settings=button("⚙",()->options.open(player,this::externalPlayer,this::showQueue));
        settings.setContentDescription("Einstellungen für Bild, Ton und Untertitel");
        bar.addView(settings);
        chrome.addView(bar,new LayoutParams(-1,-2,Gravity.TOP));
        spinner=new Intro(a,false);
        addView(spinner,new LayoutParams(dp(56),dp(56),Gravity.CENTER));
        retry=button("Stream nicht verfügbar · Erneut versuchen",()->start(position,true));
        addView(retry,new LayoutParams(-2,-2,Gravity.CENTER));
        retry.setVisibility(GONE);
        chrome.setVisibility(GONE);
        video.setFocusable(false);
        video.setClickable(false);
        setOnClickListener(v->{if(full) reveal(); else back.run();});
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView button(String label,Runnable action){
        TextView t=new TextView(host);
        t.setText(label);t.setTextColor(Color.WHITE);t.setTextSize(15);
        t.setGravity(Gravity.CENTER);t.setPadding(dp(12),dp(10),dp(12),dp(10));
        t.setMinWidth(dp(44));t.setMinHeight(dp(44));
        t.setTextColor(Ui.textStates(Ui.TEXT,Ui.BG,Ui.ACCENT));
        t.setBackground(Ui.pill(host,0x99253649,22));t.setFocusable(true);
        t.setOnClickListener(v->action.run());
        return t;
    }
    void programTitle(String label){subtitle.setText("●  LIVE    "+label);}
    Content item(){return queue.get(index);}
    int index(){return index;}
    boolean fullscreen(){return full;}
    long position(){return player==null?position:player.getCurrentPosition();}
    boolean playing(){return player==null?resumePlay:player.getPlayWhenReady();}

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        super.onSizeChanged(w,h,oldW,oldH);
        options.apply(full,w,h);
    }
    void fullscreen(boolean value){
        options.apply(value,getWidth(),getHeight());
        full=value;
        setFocusable(value);
        setFocusableInTouchMode(value);
        setDescendantFocusability(value?FOCUS_AFTER_DESCENDANTS:FOCUS_BLOCK_DESCENDANTS);
        setBackground(value?new android.graphics.drawable.ColorDrawable(Color.BLACK):Ui.round(host,Color.BLACK,12));
        setClipToOutline(!value);
        immersive();
        update();
        if(value){requestFocus();reveal();}
        else conceal();
    }
    private void immersive(){
        Window window=host.getWindow();
        if(Build.VERSION.SDK_INT>=30){
            window.setDecorFitsSystemWindows(!full);
            WindowInsetsController c=window.getInsetsController();
            if(c==null)return;
            if(full){
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                c.hide(WindowInsets.Type.systemBars());
            }else c.show(WindowInsets.Type.systemBars());
        }else window.getDecorView().setSystemUiVisibility(full?
            SYSTEM_UI_FLAG_FULLSCREEN|SYSTEM_UI_FLAG_HIDE_NAVIGATION|SYSTEM_UI_FLAG_IMMERSIVE_STICKY|
            SYSTEM_UI_FLAG_LAYOUT_STABLE|SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION:0);
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(!full)return;
        handler.removeCallbacks(timeout);
        if(focused){immersive();schedule();}
    }
    private void schedule(){
        handler.removeCallbacks(timeout);
        if(full && !touching && state==State.FULLSCREEN && hasWindowFocus() && chrome.isShown())
            handler.postDelayed(timeout,3000);
    }
    private void reveal(){
        if(!full || state==State.ERROR)return;
        if(chrome.getVisibility()!=VISIBLE || hiding){
            chrome.animate().cancel(); hiding=false;
            chrome.setVisibility(VISIBLE);
            chrome.animate().alpha(1).setDuration(140).start();
            View play=controls.findViewById(androidx.media3.ui.R.id.exo_play_pause);
            if(play!=null)play.requestFocus();
        }
        schedule();
    }
    private void conceal(){
        handler.removeCallbacks(timeout);
        chrome.animate().cancel(); hiding=false;
        chrome.setAlpha(0);chrome.setVisibility(GONE);
        if(full)requestFocus();
    }
    private void hide(){
        if(!full || !hasWindowFocus() || touching || state!=State.FULLSCREEN)return;
        hiding=true;
        chrome.animate().alpha(0).setDuration(160).withEndAction(this::conceal).start();
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        if(full){
            int action=e.getActionMasked();
            touching=action!=MotionEvent.ACTION_UP && action!=MotionEvent.ACTION_CANCEL;
            boolean hidden=chrome.getVisibility()!=VISIBLE;
            reveal();
            if(hidden && state!=State.ERROR && action==MotionEvent.ACTION_DOWN)return true;
        }
        return super.dispatchTouchEvent(e);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(full && e.getAction()==KeyEvent.ACTION_DOWN && e.getKeyCode()!=KeyEvent.KEYCODE_BACK){
            int key=e.getKeyCode();
            if(key==KeyEvent.KEYCODE_CHANNEL_UP || key==KeyEvent.KEYCODE_CHANNEL_DOWN){
                switchItem(index+(key==KeyEvent.KEYCODE_CHANNEL_UP?1:-1));return true;
            }
            boolean hidden=chrome.getVisibility()!=VISIBLE;
            reveal();
            if(controls.dispatchMediaKeyEvent(e))return true;
            if(hidden && state!=State.ERROR && (key==KeyEvent.KEYCODE_ENTER ||
                key>=KeyEvent.KEYCODE_DPAD_UP && key<=KeyEvent.KEYCODE_DPAD_CENTER))return true;
        }
        return super.dispatchKeyEvent(e);
    }
    private void update(){
        if(player==null)render(State.IDLE);
        else if(player.getPlayerError()!=null)render(State.ERROR);
        else if(!player.getPlayWhenReady() || player.getPlaybackState()==Player.STATE_ENDED)render(State.PAUSED);
        else if(player.getPlaybackState()!=Player.STATE_READY)render(State.LOADING);
        else render(full?State.FULLSCREEN:State.PREVIEW);
    }
    void render(State nextState){
        State before=state;
        state=nextState;
        setKeepScreenOn(state==State.LOADING || state==State.FULLSCREEN || state==State.PREVIEW);
        spinner.setVisibility(state==State.LOADING?VISIBLE:GONE);
        retry.setVisibility(state==State.ERROR?VISIBLE:GONE);
        if(state==State.ERROR){conceal();if(full)retry.requestFocus();}
        else if(state!=before && full){
            if(state==State.PAUSED || before==State.IDLE || before==State.ERROR)reveal();
            schedule();
        }
    }
    void start(long offset,boolean play){
        position=offset;resumePlay=play;
        if(player==null){
            player=PlayerPreferences.build(host);
            video.setPlayer(player); controls.setPlayer(player);
            player.setAudioAttributes(AudioAttributes.DEFAULT,true);
            player.setHandleAudioBecomingNoisy(true);
            player.addListener(new Player.Listener(){
                @Override public void onEvents(Player source,Player.Events events){
                    if(player!=source)return;
                    update();
                    if(state==State.ERROR)position=source.getCurrentPosition();
                    if(events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && source.getPlaybackState()==Player.STATE_ENDED){
                        saveProgress();
                        int ended=index;
                        if(item().kind==Content.Kind.EPISODE && PlayerPreferences.autoNext(host))handler.post(()->{
                            if(player==source && index==ended && source.getPlaybackState()==Player.STATE_ENDED)switchItem(ended+1);
                        });
                    }
                }
            });
            if(item().kind!=Content.Kind.LIVE)handler.postDelayed(tick,8000);
        }
        Content content=item();
        title.setText(content.title);
        if(content.kind==Content.Kind.LIVE)programTitle(content.group);
        else subtitle.setText(content.kind==Content.Kind.EPISODE?"SERIE   ·   "+content.group:"FILM   ·   "+content.group);
        prev.setVisibility(index>0?VISIBLE:GONE);
        next.setVisibility(index+1<queue.size()?VISIBLE:GONE);
        player.setMediaItem(MediaItem.fromUri(content.url));
        long resume=offset>=0?offset:store.position(content.key());
        if(content.kind!=Content.Kind.LIVE && resume>0)player.seekTo(resume);
        player.setPlayWhenReady(play);
        player.prepare();
        update();if(full)reveal();
    }
    void stop(){
        locks.dismiss();options.dismiss();
        if(player==null)return;
        saveProgress();position=position();resumePlay=playing();
        ExoPlayer old=player;player=null;
        handler.removeCallbacksAndMessages(null);
        chrome.animate().cancel();
        controls.setPlayer(null);video.setPlayer(null);
        old.release();update();
    }
    private void switchItem(int target){
        if(target<0 || target>=queue.size() || player==null)return;
        if(!Network.webUrl(queue.get(target).url))return;
        if(index==target)return;
        ExoPlayer current=player;
        locks.allow(queue.get(target),()->{
            if(player!=current)return;
            saveProgress();index=target;start(-1,true);
            if(onChannelChanged!=null)onChannelChanged.accept(item());
        },()->{});
    }
    private void showQueue(){
        String[] names=new String[queue.size()];
        for(int n=0;n<names.length;n++)names[n]=queue.get(n).title;
        AlertDialog choices=new AlertDialog.Builder(host)
            .setTitle(item().kind==Content.Kind.LIVE?"Sender":"Wiedergabeliste")
            .setSingleChoiceItems(names,index,(dialog,n)->{dialog.dismiss();switchItem(n);})
            .setNegativeButton("Schließen",null).show();
        choices.getListView().setSelection(index);
    }
    private void externalPlayer(){
        if(queue==null||queue.isEmpty()||!Network.webUrl(queue.get(index).url))return;
        Content item=queue.get(index);
        new AlertDialog.Builder(host).setTitle("Externen Videoplayer verwenden?")
            .setMessage("Die Stream-Adresse kann Anbieter-Zugangsdaten enthalten. Nur an eine vertrauenswürdige, auf deinem Gerät installierte Player-App weitergeben. Der Fortschritt im externen Player wird nicht in NightWave gespeichert.")
            .setNegativeButton("Abbrechen",null).setPositiveButton("Player auswählen",(d,w)->{
                try{
                    saveProgress();
                    if(player!=null){player.pause();}
                    Intent play=new Intent(Intent.ACTION_VIEW);play.setDataAndType(Uri.parse(item.url),"video/*");
                    host.startActivity(Intent.createChooser(play,"Videoplayer auswählen"));
                }catch(Exception e){Toast.makeText(host,"Kein kompatibler externer Videoplayer verfügbar.",Toast.LENGTH_LONG).show();}
            }).show();
    }
    private void saveProgress() {
        if(player==null||queue.isEmpty()||queue.get(index).kind==Content.Kind.LIVE)return;
        long duration=player.getDuration(),position=player.getCurrentPosition();
        if(duration>0&&duration!=C.TIME_UNSET){store.progress(queue.get(index).key(),position,duration);if(!seriesKey.isEmpty()&&position>3000&&position<duration-10000)store.seriesProgress(seriesKey,true);}
    }
}

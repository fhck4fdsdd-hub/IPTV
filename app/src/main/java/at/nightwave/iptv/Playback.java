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
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class Playback extends FrameLayout {
    enum State { IDLE, LOADING, PREVIEW, FULLSCREEN, PAUSED, ERROR }
    private final Activity host;
    private final Store store;
    private List<Content> queue;
    private final String seriesKey;
    private final Runnable back;
    private final PlayerView video;
    private final PlayerOptions options;
    private final PlayerControlView controls;
    private final FrameLayout chrome;
    private final Intro spinner;
    final ChannelLock locks;
    private final TextView title, subtitle, prev, next, retry, suggestion;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private State state=State.IDLE;
    private boolean full, touching, hiding, resumePlay=true;
    private long position=-1;
    private int index;
    private EpisodeMarks marks=new EpisodeMarks();
    java.util.function.Consumer<Content> onChannelChanged;
    private final Runnable tick=new Runnable(){
        public void run(){saveProgress();handler.postDelayed(this,8000);}
    };
    private final Runnable timeout=this::hide;

    Playback(Activity a,List<Content> items,int start,String series,Runnable exit){
        super(a);
        locks=new ChannelLock(a);
        host=a; store=new Store(a); queue=items; index=start; seriesKey=series.isEmpty() && items.get(start).kind==Content.Kind.EPISODE?
            "episode-group:"+items.get(start).group:series; back=exit;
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
        controls.setShowSubtitleButton(false);
        controls.setShowTimeoutMs(0);
        controls.show();
        View gear=controls.findViewById(androidx.media3.ui.R.id.exo_settings);
        if(gear!=null){gear.setVisibility(GONE);gear.setFocusable(false);gear.setOnClickListener(null);}
        View shade=controls.findViewById(androidx.media3.ui.R.id.exo_controls_background);
        if(shade!=null)shade.setBackgroundColor(0x19000000);
        View bottom=controls.findViewById(androidx.media3.ui.R.id.exo_bottom_bar);
        if(bottom!=null)bottom.setBackgroundColor(Color.TRANSPARENT);
        LayoutParams frame=(LayoutParams)controls.getLayoutParams();
        frame.bottomMargin=dp(55);controls.setLayoutParams(frame);
        LinearLayout dock=new LinearLayout(a);dock.setGravity(Gravity.CENTER);
        String[] actions={Labels.get(R.string.nw_aspect_ratio),Labels.get(R.string.nw_audio),Labels.get(R.string.nw_subtitles)};
        for(int i=0;i<actions.length;i++){
            int action=i;
            TextView quick=button(actions[i],()->options.quick(player,action));
            quick.setTag("player:quick:"+i);quick.setTextSize(14);quick.setPadding(dp(9),0,dp(9),0);
            LinearLayout.LayoutParams slot=new LinearLayout.LayoutParams(-2,dp(42));
            slot.setMargins(dp(3),0,dp(3),0);dock.addView(quick,slot);
        }
        TextView stats=button(item().kind==Content.Kind.LIVE?Labels.get(R.string.nw_timeshift):"Info",this::streamInfo);
        stats.setTextSize(14);stats.setPadding(dp(10),0,dp(10),0);dock.addView(stats,-2,dp(42));
        android.widget.HorizontalScrollView rail=new android.widget.HorizontalScrollView(a);
        rail.setFillViewport(true);rail.setHorizontalScrollBarEnabled(false);rail.addView(dock);
        chrome.addView(rail,new LayoutParams(-1,dp(55),Gravity.BOTTOM));
        View fade=new View(a);
        fade.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{0xee080808,0xa1161616,0x00161616}));
        chrome.addView(fade,0,new LayoutParams(-1,dp(184),Gravity.BOTTOM));
        LinearLayout bar=new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14),dp(14),dp(14),dp(30));
        bar.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xf4090909,0x990a0a0a,0x000a0a0a}));
        TextView leave=button("‹",back);leave.setContentDescription(Labels.get(R.string.nw_back));bar.addView(leave);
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
        prev.setTag("player:previous");next.setTag("player:next");
        updateNavigation();
        bar.addView(prev);
        LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(-2,-2);
        gap.setMargins(dp(6),0,dp(6),0);
        bar.addView(next,gap);
        TextView settings=button("⚙",()->options.open(player,this::externalPlayer,this::showQueue,isEpisode()?this::markers:null));
        settings.setTag("player:settings");settings.setContentDescription(Labels.get(R.string.nw_video_audio_and_subtitle_settings));
        bar.addView(settings);
        chrome.addView(bar,new LayoutParams(-1,-2,Gravity.TOP));
        suggestion=button("",this::acceptSuggestion);
        suggestion.setTag("player:suggestion");
        suggestion.setBackground(Ui.pill(a,Ui.ACCENT,16));
        suggestion.setTextColor(Ui.ON_ACCENT);
        suggestion.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        suggestion.setVisibility(GONE);
        LayoutParams corner=new LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.END);
        corner.setMargins(dp(14),0,dp(22),dp(138));addView(suggestion,corner);
        spinner=new Intro(a,false);
        addView(spinner,new LayoutParams(dp(56),dp(56),Gravity.CENTER));
        retry=button(Labels.get(R.string.nw_stream_unavailable_try_again),()->start(position,true));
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
        t.setBackground(Ui.pill(host,0x99252525,22));t.setFocusable(true);
        Ui.bindFocus(t,t,1.05f,dp(3));t.setOnClickListener(v->action.run());
        return t;
    }
    private void streamInfo(){
        if(player==null)return;
        androidx.media3.common.Format format=player.getVideoFormat();
        String quality=format==null||format.width<=0?Labels.get(R.string.nw_unknown_video_format):format.width+" × "+format.height+
            (format.frameRate>0?String.format(java.util.Locale.GERMANY,"   ·   %.2f fps",format.frameRate):"");
        long position=player.getCurrentPosition(),duration=player.getDuration();
        if(player.isCurrentMediaItemLive()&&player.isCurrentMediaItemSeekable()){
            String[] options={Labels.get(R.string.nw_back_30_seconds),Labels.get(R.string.nw_forward_10_seconds),Labels.get(R.string.nw_go_live)};
            new AlertDialog.Builder(host).setTitle(quality+Labels.get(R.string.nw_timeshift_alt))
                .setItems(options,(d,n)->{
                    if(player==null)return;
                    if(n==2){player.seekToDefaultPosition();player.play();}
                    else player.seekTo(Math.max(0,player.getCurrentPosition()+(n==0?-30000:10000)));
                }).setNegativeButton(Labels.get(R.string.nw_back),null).show();
        }else{
            String info=item().kind==Content.Kind.LIVE?Labels.get(R.string.nw_this_stream_has_no_seekable_live_window):
                duration>position?Labels.get(R.string.nw_estimated_end_at_normal_speed)+AppTime.clock(System.currentTimeMillis()+duration-position):Labels.get(R.string.nw_duration_unavailable);
            new AlertDialog.Builder(host).setTitle(quality).setMessage(info).setPositiveButton("OK",null).show();
        }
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
            if(suggestion.getVisibility()==VISIBLE && (suggestion.isPressed() ||
                e.getX()>=suggestion.getLeft() && e.getX()<suggestion.getRight() &&
                e.getY()>=suggestion.getTop() && e.getY()<suggestion.getBottom()))return super.dispatchTouchEvent(e);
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
            if(suggestion.getVisibility()==VISIBLE && chrome.getVisibility()!=VISIBLE &&
                (key==KeyEvent.KEYCODE_DPAD_CENTER || key==KeyEvent.KEYCODE_ENTER)){
                if(e.getRepeatCount()==0)acceptSuggestion();
                return true;
            }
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
        handler.removeCallbacks(reconnect);handler.removeCallbacks(offer);
        suggestion.setVisibility(GONE);position=offset;resumePlay=play;

        if(player==null){
            player=PlayerPreferences.build(host,item().url.startsWith("file:")?item().url:null);
            PlayerPreferences.style(host,video);video.setPlayer(player); controls.setPlayer(player);
            player.setAudioAttributes(AudioAttributes.DEFAULT,true);
            player.setHandleAudioBecomingNoisy(true);
            player.addListener(new Player.Listener(){
                @Override public void onMetadata(Metadata metadata){if(isEpisode())marks.inspect(metadata);}
                @Override public void onTracksChanged(Tracks tracks){
                    if(!isEpisode())return;
                    for(Tracks.Group group:tracks.getGroups())for(int i=0;i<group.length;i++)
                        if(group.isTrackSelected(i))marks.inspect(group.getTrackFormat(i).metadata);
                }
                @Override public void onPlayerError(PlaybackException error){
                    if(player==null || !Network.webUrl(item().url) || reconnects>=3)return;
                    int code=error.errorCode;
                    if(code==PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                        code==PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                        code==PlaybackException.ERROR_CODE_IO_UNSPECIFIED){
                        handler.removeCallbacks(reconnect);
                        handler.postDelayed(reconnect,1500L<<reconnects++);
                    }
                }
                @Override public void onEvents(Player source,Player.Events events){
                    if(player!=source)return;
                    update();
                    if(isEpisode() && (events.contains(Player.EVENT_POSITION_DISCONTINUITY) ||
                            events.contains(Player.EVENT_TIMELINE_CHANGED))){
                        handler.removeCallbacks(offer);handler.post(offer);
                    }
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
        else subtitle.setText(content.kind==Content.Kind.EPISODE?Labels.get(R.string.nw_series_alt_alt)+content.group:Labels.get(R.string.nw_movie_alt)+content.group);
        updateNavigation();
        marks=new EpisodeMarks();
        player.setMediaItem(MediaItem.fromUri(content.url));
        long resume=offset>=0?offset:store.position(content.key());
        if(content.kind!=Content.Kind.LIVE && resume>0)player.seekTo(resume);
        player.setPlayWhenReady(play);
        player.prepare();
        if(isEpisode())handler.post(offer);
        update();if(full)reveal();
    }
    void stop(){
        handler.removeCallbacksAndMessages(null);suggestion.setVisibility(GONE);
        locks.dismiss();options.dismiss();
        if(player==null)return;
        saveProgress();position=position();resumePlay=playing();
        ExoPlayer old=player;player=null;
        handler.removeCallbacksAndMessages(null);
        chrome.animate().cancel();
        controls.setPlayer(null);video.setPlayer(null);
        old.release();update();
    }
    // The preview has already passed the host's channel lock check.
    void tune(List<Content> items,Content channel){
        int target=items.indexOf(channel);
        if(full || player==null || target<0 || channel.kind!=Content.Kind.LIVE)return;
        queue=items;index=target;reconnects=0;
        start(-1,true);
        if(onChannelChanged!=null)onChannelChanged.accept(channel);
    }
    private int reconnects;
    private final Runnable reconnect=()->{
        if(player!=null && state==State.ERROR)start(item().kind==Content.Kind.LIVE?-1:position,resumePlay);
    };
    private void updateNavigation(){
        boolean episode=isEpisode();
        prev.setVisibility(index>0?VISIBLE:GONE);
        next.setVisibility(index+1<queue.size()?VISIBLE:GONE);
        boolean compact=getResources().getConfiguration().screenWidthDp<570;
        prev.setText(episode?(compact?Labels.get(R.string.nw_back_alt):Labels.get(R.string.nw_previous_episode)):"‹");
        next.setText(episode?Labels.get(R.string.nw_next_episode):"›");
        if(episode){
            for(TextView b:new TextView[]{prev,next}){
                b.setSingleLine();b.setTextSize(compact?13:15);
                b.setPadding(dp(compact?7:13),dp(8),dp(compact?7:13),dp(8));
            }
        }
        prev.setContentDescription(episode?Labels.get(R.string.nw_previous_episode_alt):Labels.get(R.string.nw_previous_channel_alt));
        next.setContentDescription(episode?Labels.get(R.string.nw_next_episode_alt):Labels.get(R.string.nw_next_channel_alt));
    }
    private boolean isEpisode(){return item().kind==Content.Kind.EPISODE;}
    private long runtime(){
        long duration=player.getDuration();
        if(duration>0 || !isEpisode())return duration;
        if(item().providerDurationMs>0)return item().providerDurationMs;
        long fromText=EpisodeMarks.durationMs(item().duration);
        return fromText>0?fromText:store.duration(item().key());
    }
    private long marker(String key){return store.p.getLong(store.key(key,seriesKey),0);}
    private static String time(long millis){
        return String.format(java.util.Locale.GERMANY,"%02d:%02d",millis/60000,millis/1000%60);
    }
    private void markers(){
        if(player==null || !isEpisode())return;
        long at=Math.max(0,position());
        long start=marker("introFrom_"),end=marker("introTo_");
        String from=store.key("introFrom_",seriesKey),to=store.key("introTo_",seriesKey);
        long duration=runtime(),learned=marker("creditsLeft_");
        String creditsKey=store.key("creditsLeft_",seriesKey);
        new AlertDialog.Builder(host).setTitle(Labels.get(R.string.nw_intro_and_credits))
            .setItems(new String[]{Labels.get(R.string.nw_intro_starts_at)+time(at),Labels.get(R.string.nw_intro_ends_at)+time(at),Labels.get(R.string.nw_reset_intro)+time(start)+" – "+time(end),
                Labels.get(R.string.nw_credits_start_at)+time(at),Labels.get(R.string.nw_reset_credits)+(learned>0?"  ·  "+time(learned)+Labels.get(R.string.nw_remaining_alt):"")},(d,n)->{
                android.content.SharedPreferences.Editor edit=store.p.edit();
                if(n==0){edit.putLong(from,at);if(at>=end)edit.remove(to);}
                else if(n==1){
                    if(at<=start){Toast.makeText(host,Labels.get(R.string.nw_the_end_must_be_after_the_start),Toast.LENGTH_SHORT).show();return;}
                    edit.putLong(to,at);
                }else if(n==2)edit.remove(from).remove(to);
                else if(n==3){
                    if(duration<=at || at<duration-duration/4){
                        Toast.makeText(host,Labels.get(R.string.nw_set_this_in_the_final_quarter_of),Toast.LENGTH_LONG).show();return;
                    }
                    edit.putLong(creditsKey,duration-at);
                }else edit.remove(creditsKey);
                edit.apply();
                Toast.makeText(host,n==2||n==4?Labels.get(R.string.nw_markers_removed):Labels.get(R.string.nw_saved_for_this_profile_and_series),Toast.LENGTH_SHORT).show();
            }).setNegativeButton(Labels.get(R.string.nw_close),null).show();
    }
    static int actionAt(long pos,long duration,long from,long to,boolean next){
        return actionAt(pos,duration,from,to,next,0,0);
    }
    static int actionAt(long pos,long duration,long from,long to,boolean next,long credits,long learned){
        if(pos<0)return 0;
        if(duration<=0){
            if(next && credits>3000 && pos>=credits-3000)return 2;
            return pos>=from && pos<to?1:0;
        }
        if(pos>=duration)return 0;
        if(next && pos>=EpisodeMarks.offerAt(duration,credits,learned))return 2;
        return pos>=from && pos<to && to<duration?1:0;
    }
    private int actionNow(){
        if(!full || player==null || !isEpisode() || state==State.ERROR)return 0;
        long from=marker("introFrom_"),to=marker("introTo_");
        if(to==0 && !store.p.contains(store.key("introFrom_",seriesKey))){
            from=marks.to>0?marks.from:item().openingMs;
            to=marks.to>0?marks.to:item().openingEndMs;
        }
        long credits=marks.credits>0?marks.credits:item().creditsMs;
        return actionAt(position(),runtime(),from,to,
            index+1<queue.size() && queue.get(index+1).kind==Content.Kind.EPISODE,credits,marker("creditsLeft_"));
    }
    private void acceptSuggestion(){
        int action=actionNow();
        if(action==1){
            long manual=marker("introTo_");
            player.seekTo(manual>0?manual:marks.to>0?marks.to:item().openingEndMs);
        }
        if(action==2){
            Content old=item();long duration=runtime();
            switchItem(index+1);
            if(old!=item())store.progress(old.key(),duration,duration);
        }
        suggestion.setVisibility(GONE);
    }
    private final Runnable offer=new Runnable(){
        public void run(){
            handler.removeCallbacks(this);
            if(player==null || !isEpisode())return;
            int action=actionNow();
            if(action==0)suggestion.setVisibility(GONE);
            else{
                suggestion.setText(action==1?Labels.get(R.string.nw_skip_intro):Labels.get(R.string.nw_next_episode));
                if(suggestion.getVisibility()!=VISIBLE){
                    suggestion.setVisibility(VISIBLE);suggestion.setAlpha(0f);suggestion.setTranslationY(dp(8));
                    suggestion.animate().alpha(1).translationY(0).setDuration(180).start();
                }
            }
            handler.postDelayed(this,450);
        }
    };
    private void switchItem(int target){
        if(target<0 || target>=queue.size() || player==null)return;
        if(!Network.webUrl(queue.get(target).url))return;
        if(index==target)return;
        ExoPlayer current=player;
        locks.allow(queue.get(target),()->{
            if(player!=current)return;
            saveProgress();reconnects=0;index=target;start(-1,true);
            if(onChannelChanged!=null)onChannelChanged.accept(item());
        },()->{});
    }
    private void showQueue(){
        String[] names=new String[queue.size()];
        for(int n=0;n<names.length;n++)names[n]=queue.get(n).title;
        AlertDialog choices=new AlertDialog.Builder(host)
            .setTitle(item().kind==Content.Kind.LIVE?Labels.get(R.string.nw_channels_alt_alt):Labels.get(R.string.nw_playlist))
            .setSingleChoiceItems(names,index,(dialog,n)->{dialog.dismiss();switchItem(n);})
            .setNegativeButton(Labels.get(R.string.nw_close),null).show();
        choices.getListView().setSelection(index);
    }
    private void externalPlayer(){
        if(queue==null||queue.isEmpty()||!Network.permitted(queue.get(index).url))return;
        Content item=queue.get(index);
        new AlertDialog.Builder(host).setTitle(Labels.get(R.string.nw_use_external_video_player))
            .setMessage(Labels.get(R.string.nw_the_stream_address_may_contain_your_provider))
            .setNegativeButton(Labels.get(R.string.nw_cancel),null).setPositiveButton(Labels.get(R.string.nw_select_player),(d,w)->{
                try{
                    saveProgress();
                    if(player!=null){player.pause();}
                    Intent play=new Intent(Intent.ACTION_VIEW);play.setDataAndType(Uri.parse(item.url),"video/*");
                    host.startActivity(Intent.createChooser(play,Labels.get(R.string.nw_choose_video_player)));
                }catch(Exception e){Toast.makeText(host,Labels.get(R.string.nw_no_compatible_external_video_player_available),Toast.LENGTH_LONG).show();}
            }).show();
    }
    private void saveProgress() {
        if(player==null||queue.isEmpty()||queue.get(index).kind==Content.Kind.LIVE)return;
        long duration=runtime(),position=player.getCurrentPosition();
        if(duration>0&&duration!=C.TIME_UNSET){store.progress(queue.get(index).key(),position,duration);if(!seriesKey.isEmpty()&&position>3000&&position<duration-10000){
            store.seriesProgress(seriesKey,true);store.lastEpisode(seriesKey,item().key());
        }}
    }
}

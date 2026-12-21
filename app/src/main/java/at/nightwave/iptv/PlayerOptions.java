package at.nightwave.iptv;

import android.app.*;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import java.util.*;
import java.util.function.IntConsumer;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class PlayerOptions {
    private final String[] FORMATS={"Original","Zoom",Labels.get(R.string.nw_stretch),"16:9","4:3"};
    private final Activity host;
    private final PlayerView video;
    private final SharedPreferences preferences;
    private Dialog dialog;
    private int format;
    PlayerOptions(Activity a,PlayerView v){
        host=a;video=v;preferences=a.getSharedPreferences("video",0);
        format=preferences.getInt("format",0);
    }
    void apply(boolean full,int width,int height){
        int mode=full?format:0;
        int w=-1,h=-1;
        if(mode>=3 && width>0 && height>0){
            float ratio=mode==3?16f/9:4f/3;
            w=Math.min(width,Math.round(height*ratio));h=Math.round(w/ratio);
        }
        video.setResizeMode(mode==0?AspectRatioFrameLayout.RESIZE_MODE_FIT:
            mode==1?AspectRatioFrameLayout.RESIZE_MODE_ZOOM:AspectRatioFrameLayout.RESIZE_MODE_FILL);
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)video.getLayoutParams();
        if(lp.width!=w || lp.height!=h){
            lp.width=w;lp.height=h;lp.gravity=Gravity.CENTER;video.setLayoutParams(lp);
        }
    }
    private final android.os.Handler clock=new android.os.Handler(android.os.Looper.getMainLooper());
    private long sleepAt;
    void dismiss(){
        if(dialog!=null)dialog.dismiss();
        clock.removeCallbacksAndMessages(null);sleepAt=0;
    }
    void quick(ExoPlayer player,int n){
        if(player==null)return;
        if(n==0)show(Labels.get(R.string.nw_aspect_ratio),FORMATS,format,i->{
            format=i;preferences.edit().putInt("format",i).apply();
            View parent=(View)video.getParent();apply(true,parent.getWidth(),parent.getHeight());
        });
        if(n==1)tracks(player,C.TRACK_TYPE_AUDIO,Labels.get(R.string.nw_audio_track));
        if(n==2)tracks(player,C.TRACK_TYPE_TEXT,Labels.get(R.string.nw_subtitles));
    }
    void open(ExoPlayer player,Runnable external,Runnable queue,Runnable markers){
        if(player==null)return;
        String[] rows=new String[]{Labels.get(R.string.nw_aspect_ratio_alt)+FORMATS[format],Labels.get(R.string.nw_audio_track),Labels.get(R.string.nw_subtitles),
            Labels.get(R.string.nw_video_quality),Labels.get(R.string.nw_stream_information),Labels.get(R.string.nw_open_externally),Labels.get(R.string.nw_speed),
            Labels.get(R.string.nw_channels_and_episodes),Labels.get(R.string.nw_sleep_timer)+(sleepAt>0?"  ·  "+Math.max(1,(sleepAt-android.os.SystemClock.uptimeMillis()+59999)/60000)+Labels.get(R.string.nw_min):""),Labels.get(R.string.nw_playback_defaults)};
        if(markers!=null){rows=Arrays.copyOf(rows,11);rows[10]=Labels.get(R.string.nw_set_intro_and_credits);}
        show(Labels.get(R.string.nw_playback),rows,-1,n->{
            if(n==10)markers.run();
            if(n<=2)quick(player,n);
            if(n==3)tracks(player,C.TRACK_TYPE_VIDEO,Labels.get(R.string.nw_video_quality));
            if(n==4){
                Format v=player.getVideoFormat(),a=player.getAudioFormat();
                String image=v==null?Labels.get(R.string.nw_no_video):label(v,C.TRACK_TYPE_VIDEO);
                String audio=a==null?Labels.get(R.string.nw_no_audio):label(a,C.TRACK_TYPE_AUDIO);
                show(Labels.get(R.string.nw_stream_information),new String[]{image,audio,Labels.get(R.string.nw_buffer)+player.getTotalBufferedDuration()/1000+" s"},-1,i->{});
            }
            if(n==5)external.run();
            if(n==7)queue.run();
            if(n==8)show(Labels.get(R.string.nw_pause_playback),new String[]{Labels.get(R.string.nw_off),Labels.get(R.string.nw_15_minutes),Labels.get(R.string.nw_30_minutes),Labels.get(R.string.nw_45_minutes),Labels.get(R.string.nw_60_minutes),Labels.get(R.string.nw_90_minutes)},-1,i->{
                clock.removeCallbacksAndMessages(null);
                int minutes=new int[]{0,15,30,45,60,90}[i];
                sleepAt=0;
                if(minutes>0){
                    sleepAt=android.os.SystemClock.uptimeMillis()+minutes*60000L;
                    clock.postAtTime(()->{sleepAt=0;player.pause();},sleepAt);
                }
                Toast.makeText(host,minutes==0?Labels.get(R.string.nw_timer_off):Labels.get(R.string.nw_pause_in)+minutes+Labels.get(R.string.nw_minutes),Toast.LENGTH_SHORT).show();
            });
            if(n==9)PlayerPreferences.show(host);
            if(n==6){
                float[] speeds={.75f,1f,1.25f,1.5f,2f};
                int chosen=-1;
                for(int i=0;i<speeds.length;i++)if(player.getPlaybackParameters().speed==speeds[i])chosen=i;
                show(Labels.get(R.string.nw_speed),new String[]{"0,75×","Normal","1,25×","1,5×","2×"},chosen,
                    i->player.setPlaybackSpeed(speeds[i]));
            }
        });
    }
    private static String label(Format f,int type){
        List<String> parts=new ArrayList<>();
        if(f.label!=null)parts.add(f.label);
        if(f.language!=null && !f.language.equals("und"))parts.add(Locale.forLanguageTag(f.language).getDisplayLanguage(Locale.getDefault()));
        if(type==C.TRACK_TYPE_VIDEO && f.height>0)parts.add(f.width+" × "+f.height);
        if(f.channelCount>0)parts.add(f.channelCount+Labels.get(R.string.nw_channels_alt_alt_alt));
        if(f.sampleMimeType!=null)parts.add(f.sampleMimeType.substring(f.sampleMimeType.indexOf('/')+1).toUpperCase(Locale.ROOT));
        if(f.bitrate>0)parts.add(f.bitrate/1000+" kbit/s");
        return parts.isEmpty()?Labels.get(R.string.nw_default):String.join(" · ",parts);
    }
    private void tracks(ExoPlayer p,int type,String title){
        ArrayList<String> labels=new ArrayList<>();
        ArrayList<TrackSelectionOverride> choices=new ArrayList<>();
        boolean text=type==C.TRACK_TYPE_TEXT;
        labels.add(Labels.get(R.string.nw_automatic));choices.add(null);
        if(text){labels.add(Labels.get(R.string.nw_off));choices.add(null);}
        TrackSelectionParameters params=p.getTrackSelectionParameters();
        int selected=params.disabledTrackTypes.contains(type)&&text?1:0;
        for(Tracks.Group group:p.getCurrentTracks().getGroups()){
            if(group.getType()!=type)continue;
            for(int i=0;i<group.length;i++){
                if(!group.isTrackSupported(i))continue;
                if(group.isTrackSelected(i) && params.overrides.containsKey(group.getMediaTrackGroup()))selected=labels.size();
                choices.add(new TrackSelectionOverride(group.getMediaTrackGroup(),i));
                labels.add(label(group.getTrackFormat(i),type));
            }
        }
        if(labels.size()==(text?2:1))title+=Labels.get(R.string.nw_no_tracks_available);
        show(title,labels.toArray(new String[0]),selected,i->{
            TrackSelectionParameters.Builder b=p.getTrackSelectionParameters().buildUpon()
                .clearOverridesOfType(type).setTrackTypeDisabled(type,text && i==1);
            if(choices.get(i)!=null)b.setOverrideForType(choices.get(i));
            p.setTrackSelectionParameters(b.build());
        });
    }
    private int dp(int n){return Math.round(n*host.getResources().getDisplayMetrics().density);}
    private void show(String title,String[] entries,int current,IntConsumer change){
        Dialog sheet=new Dialog(host,android.R.style.Theme_Material_Dialog_NoActionBar);
        dialog=sheet;
        ScrollView scroll=new ScrollView(host);
        LinearLayout stack=new LinearLayout(host);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(dp(16),dp(22),dp(16),dp(22));
        scroll.addView(stack);
        TextView heading=new TextView(host);
        heading.setText(title);heading.setTextColor(Ui.ACCENT);heading.setTextSize(19);
        heading.setPadding(dp(14),0,dp(8),dp(16));stack.addView(heading);
        for(int i=0;i<entries.length;i++){
            int index=i;
            TextView t=new TextView(host);t.setText((i==current?"✓   ":"")+entries[i]);
            t.setTextSize(16);t.setTextColor(Ui.textStates(Ui.TEXT,Ui.BG,Ui.ACCENT));
            t.setBackground(Ui.pill(host,0,12));t.setSelected(i==current);
            t.setFocusable(true);t.setMinHeight(dp(50));t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(dp(14),dp(8),dp(14),dp(8));
            t.setOnClickListener(v->{sheet.dismiss();change.accept(index);});
            stack.addView(t,-1,-2);
        }
        sheet.setContentView(scroll);
        Window window=sheet.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(0xf5141414));
        window.setGravity(Gravity.END);window.setDimAmount(.35f);
        window.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        sheet.show();
        window.setLayout(Math.min(dp(370),host.getResources().getDisplayMetrics().widthPixels),-1);
        stack.getChildAt(Math.max(0,current)+1).requestFocus();
    }
}

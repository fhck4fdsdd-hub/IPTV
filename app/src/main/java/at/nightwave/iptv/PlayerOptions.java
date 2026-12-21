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
    private static final String[] FORMATS={"Original","Zoom","Strecken","16:9","4:3"};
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
        if(n==0)show("Bildformat",FORMATS,format,i->{
            format=i;preferences.edit().putInt("format",i).apply();
            View parent=(View)video.getParent();apply(true,parent.getWidth(),parent.getHeight());
        });
        if(n==1)tracks(player,C.TRACK_TYPE_AUDIO,"Audiospur");
        if(n==2)tracks(player,C.TRACK_TYPE_TEXT,"Untertitel");
    }
    void open(ExoPlayer player,Runnable external,Runnable queue,Runnable markers){
        if(player==null)return;
        String[] rows=new String[]{"Bildformat   ·   "+FORMATS[format],"Audiospur","Untertitel",
            "Videoqualität","Stream-Informationen","Extern öffnen","Geschwindigkeit",
            "Sender und Folgen","Schlaf-Timer"+(sleepAt>0?"  ·  "+Math.max(1,(sleepAt-android.os.SystemClock.uptimeMillis()+59999)/60000)+" Min.":""),"Wiedergabe-Standards"};
        if(markers!=null){rows=Arrays.copyOf(rows,11);rows[10]="Intro und Abspann festlegen";}
        show("Wiedergabe",rows,-1,n->{
            if(n==10)markers.run();
            if(n<=2)quick(player,n);
            if(n==3)tracks(player,C.TRACK_TYPE_VIDEO,"Videoqualität");
            if(n==4){
                Format v=player.getVideoFormat(),a=player.getAudioFormat();
                String image=v==null?"Kein Bild":label(v,C.TRACK_TYPE_VIDEO);
                String audio=a==null?"Kein Ton":label(a,C.TRACK_TYPE_AUDIO);
                show("Stream-Informationen",new String[]{image,audio,"Puffer   ·   "+player.getTotalBufferedDuration()/1000+" s"},-1,i->{});
            }
            if(n==5)external.run();
            if(n==7)queue.run();
            if(n==8)show("Wiedergabe pausieren",new String[]{"Aus","15 Minuten","30 Minuten","45 Minuten","60 Minuten","90 Minuten"},-1,i->{
                clock.removeCallbacksAndMessages(null);
                int minutes=new int[]{0,15,30,45,60,90}[i];
                sleepAt=0;
                if(minutes>0){
                    sleepAt=android.os.SystemClock.uptimeMillis()+minutes*60000L;
                    clock.postAtTime(()->{sleepAt=0;player.pause();},sleepAt);
                }
                Toast.makeText(host,minutes==0?"Timer aus":"Pause in "+minutes+" Minuten",Toast.LENGTH_SHORT).show();
            });
            if(n==9)PlayerPreferences.show(host);
            if(n==6){
                float[] speeds={.75f,1f,1.25f,1.5f,2f};
                int chosen=-1;
                for(int i=0;i<speeds.length;i++)if(player.getPlaybackParameters().speed==speeds[i])chosen=i;
                show("Geschwindigkeit",new String[]{"0,75×","Normal","1,25×","1,5×","2×"},chosen,
                    i->player.setPlaybackSpeed(speeds[i]));
            }
        });
    }
    private static String label(Format f,int type){
        List<String> parts=new ArrayList<>();
        if(f.label!=null)parts.add(f.label);
        if(f.language!=null && !f.language.equals("und"))parts.add(Locale.forLanguageTag(f.language).getDisplayLanguage(Locale.GERMAN));
        if(type==C.TRACK_TYPE_VIDEO && f.height>0)parts.add(f.width+" × "+f.height);
        if(f.channelCount>0)parts.add(f.channelCount+" Kanäle");
        if(f.sampleMimeType!=null)parts.add(f.sampleMimeType.substring(f.sampleMimeType.indexOf('/')+1).toUpperCase(Locale.ROOT));
        if(f.bitrate>0)parts.add(f.bitrate/1000+" kbit/s");
        return parts.isEmpty()?"Standard":String.join(" · ",parts);
    }
    private void tracks(ExoPlayer p,int type,String title){
        ArrayList<String> labels=new ArrayList<>();
        ArrayList<TrackSelectionOverride> choices=new ArrayList<>();
        boolean text=type==C.TRACK_TYPE_TEXT;
        labels.add("Automatisch");choices.add(null);
        if(text){labels.add("Aus");choices.add(null);}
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
        if(labels.size()==(text?2:1))title+=" · Keine Spuren verfügbar";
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

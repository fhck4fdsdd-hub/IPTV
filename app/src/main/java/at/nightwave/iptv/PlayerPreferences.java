package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import androidx.media3.common.C;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.ExoPlayer;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class PlayerPreferences {
    private static final String[] BUFFER={"Standard","Kurze Startzeit","Stabile Wiedergabe"};
    private static final String[] LANGUAGE={"Automatisch","Deutsch","Englisch","Französisch","Italienisch","Spanisch","Türkisch"};
    private static final String[] CODES={"","de","en","fr","it","es","tr"};
    private static final String[] CAPTIONS={"Automatisch","Deutsch","Englisch","Französisch","Italienisch","Spanisch","Türkisch","Aus"};
    private static SharedPreferences prefs(Context context){return context.getSharedPreferences("video",0);}
    static boolean autoNext(Context context){return prefs(context).getBoolean("autoNext",true);}
    static ExoPlayer build(Activity host){
        SharedPreferences p=prefs(host);
        ExoPlayer.Builder builder=new ExoPlayer.Builder(host);
        int profile=p.getInt("buffer",0);
        if(profile!=0){
            boolean fast=profile==1;
            builder.setLoadControl(new DefaultLoadControl.Builder()
                .setBufferDurationsMs(fast?12000:50000,fast?30000:90000,fast?1000:3500,fast?2000:6500)
                .build());
        }
        ExoPlayer result=builder.build();
        int audio=p.getInt("audio",0),text=p.getInt("captions",0);
        androidx.media3.common.TrackSelectionParameters.Builder params=result.getTrackSelectionParameters().buildUpon();
        if(audio>0)params.setPreferredAudioLanguage(CODES[audio]);
        if(text==CAPTIONS.length-1)params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true);
        else if(text>0)params.setPreferredTextLanguage(CODES[text]);
        result.setTrackSelectionParameters(params.build());
        return result;
    }
    static void show(Activity host){
        SharedPreferences p=prefs(host);
        String[] keys={"buffer","audio","captions"};
        String[] titles={"Pufferprofil","Bevorzugte Audiosprache","Untertitel"};
        String[][] options={BUFFER,LANGUAGE,CAPTIONS};
        String[] rows=new String[4];
        for(int i=0;i<3;i++)rows[i]=titles[i]+"  ·  "+options[i][p.getInt(keys[i],0)];
        rows[3]="Nächste Folge automatisch  ·  "+(autoNext(host)?"Ein":"Aus");
        new AlertDialog.Builder(host).setTitle("Wiedergabe ab dem nächsten Start")
            .setItems(rows,(dialog,n)->{
                if(n==3){p.edit().putBoolean("autoNext",!autoNext(host)).apply();show(host);return;}
                new AlertDialog.Builder(host).setTitle(titles[n])
                    .setSingleChoiceItems(options[n],p.getInt(keys[n],0),(d,i)->{
                        p.edit().putInt(keys[n],i).apply();d.dismiss();show(host);
                    }).setNegativeButton("Abbrechen",null).show();
            }).setNegativeButton("Fertig",null).show();
    }
}

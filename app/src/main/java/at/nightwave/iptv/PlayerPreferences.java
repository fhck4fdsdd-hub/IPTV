package at.nightwave.iptv;

import android.app.*;
import android.content.*;
import androidx.media3.common.C;
import androidx.media3.exoplayer.*;
import androidx.media3.exoplayer.ExoPlayer;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class PlayerPreferences {
    private static final String[] CODES={"","de","en","fr","it","es","tr"};
    private static SharedPreferences prefs(Context context){return context.getSharedPreferences("video",0);}
    static boolean autoNext(Context context){return prefs(context).getBoolean("autoNext",true);}
    static ExoPlayer build(Activity host){return build(host,null);}
    static ExoPlayer build(Activity host,String localRecording){
        SharedPreferences p=prefs(host);
        androidx.media3.datasource.DataSource.Factory sources=new androidx.media3.datasource.ResolvingDataSource.Factory(
            new androidx.media3.datasource.DefaultDataSource.Factory(host),spec->{
                String url=spec.uri.toString();
                if(Network.permitted(url))return spec;
                if(url.equals(localRecording)&&"file".equals(spec.uri.getScheme()) && spec.uri.getPath()!=null){
                    java.io.File file=new java.io.File(spec.uri.getPath()).getCanonicalFile();
                    if(host.getFilesDir().getCanonicalFile().equals(file.getParentFile()) && file.getName().endsWith(".ts"))return spec;
                }
                throw new java.io.IOException(Labels.get(R.string.nw_source_blocked));
            });
        ExoPlayer.Builder builder=new ExoPlayer.Builder(host)
            .setMediaSourceFactory(new androidx.media3.exoplayer.source.DefaultMediaSourceFactory(sources));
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
        if(text==CODES.length)params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true);
        else if(text>0)params.setPreferredTextLanguage(CODES[text]);
        result.setTrackSelectionParameters(params.build());
        return result;
    }
    static void style(Context c,androidx.media3.ui.PlayerView view){
        androidx.media3.ui.SubtitleView subs=view.getSubtitleView();
        if(subs==null)return;
        SharedPreferences p=prefs(c);
        subs.setFractionalTextSize(new float[]{.0533f,.042f,.069f}[p.getInt("size",0)]);
        int color=new int[]{0xffffffff,0xffffed8c,0xff9affdf}[p.getInt("color",0)];
        subs.setApplyEmbeddedStyles(false);
        subs.setStyle(new androidx.media3.ui.CaptionStyleCompat(color,0x99000000,0,
            androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,0xff000000,null));
    }
    static void show(Activity host){
        SharedPreferences p=prefs(host);
        String[] keys={"buffer","audio","captions","size","color"};
        String[] titles={Labels.get(R.string.nw_buffer_profile),Labels.get(R.string.nw_preferred_audio_language),Labels.get(R.string.nw_subtitles),Labels.get(R.string.nw_text_size),Labels.get(R.string.nw_text_color)};
        String[] BUFFER={Labels.get(R.string.nw_default),Labels.get(R.string.nw_fast_startup),Labels.get(R.string.nw_stable_playback)};
        String[] LANGUAGE={Labels.get(R.string.nw_automatic),Labels.get(R.string.nw_german),Labels.get(R.string.nw_english),Labels.get(R.string.nw_french),Labels.get(R.string.nw_italian),Labels.get(R.string.nw_spanish),Labels.get(R.string.nw_turkish)};
        String[] CAPTIONS={Labels.get(R.string.nw_automatic),Labels.get(R.string.nw_german),Labels.get(R.string.nw_english),Labels.get(R.string.nw_french),Labels.get(R.string.nw_italian),Labels.get(R.string.nw_spanish),Labels.get(R.string.nw_turkish),Labels.get(R.string.nw_off)};
        String[][] options={BUFFER,LANGUAGE,CAPTIONS,{"Normal",Labels.get(R.string.nw_small),Labels.get(R.string.nw_large)},{Labels.get(R.string.nw_white),Labels.get(R.string.nw_yellow),"Mint"}};
        String[] rows=new String[6];
        for(int i=0;i<5;i++)rows[i]=titles[i]+"  ·  "+options[i][p.getInt(keys[i],0)];
        rows[5]=Labels.get(R.string.nw_autoplay_next_episode)+(autoNext(host)?Labels.get(R.string.nw_on):Labels.get(R.string.nw_off));
        new AlertDialog.Builder(host).setTitle(Labels.get(R.string.nw_playback_settings_apply_on_next_start))
            .setItems(rows,(dialog,n)->{
                if(n==5){p.edit().putBoolean("autoNext",!autoNext(host)).apply();show(host);return;}
                new AlertDialog.Builder(host).setTitle(titles[n])
                    .setSingleChoiceItems(options[n],p.getInt(keys[n],0),(d,i)->{
                        p.edit().putInt(keys[n],i).apply();d.dismiss();show(host);
                    }).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();
            }).setNegativeButton(Labels.get(R.string.nw_done),null).show();
    }
}

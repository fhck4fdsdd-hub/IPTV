package at.nightwave.iptv;

import android.app.*;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import java.util.*;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class MultiView {
    static void choose(MainActivity host,List<Content> channels,Content first){
        ArrayList<Content> selected=new ArrayList<>();selected.add(first);
        String[] names=new String[channels.size()];boolean[] state=new boolean[channels.size()];
        for(int i=0;i<names.length;i++){names[i]=channels.get(i).title;state[i]=channels.get(i)==first;}
        AlertDialog picker=new AlertDialog.Builder(host).setTitle(Labels.get(R.string.nw_2_4_channels_one_stream_and_decoder))
            .setMultiChoiceItems(names,state,(dialog,index,on)->{
                Content channel=channels.get(index);
                if(!on)selected.remove(channel);
                else if(selected.size()<4)selected.add(channel);
                else {((AlertDialog)dialog).getListView().setItemChecked(index,false);host.toast(Labels.get(R.string.nw_up_to_four_channels));}
            }).setNegativeButton(Labels.get(R.string.nw_cancel),null).setPositiveButton("Start",null).show();
        picker.getButton(-1).setOnClickListener(v->{
            if(selected.size()<2){host.toast(Labels.get(R.string.nw_choose_at_least_two_channels));return;}
            picker.dismiss();authorize(host,selected,0);
        });
    }
    private static void authorize(MainActivity host,List<Content> selected,int i){
        if(i==selected.size()){show(host,selected);return;}
        host.locks.allow(selected.get(i),()->authorize(host,selected,i+1),()->{});
    }
    private static void show(MainActivity host,List<Content> selected){
        Dialog dialog=new Dialog(host,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        host.multi=dialog;
        List<ExoPlayer> players=new ArrayList<>();
        LinearLayout grid=host.vertical();grid.setBackgroundColor(0xff000000);grid.setKeepScreenOn(true);
        dialog.setContentView(grid);
        dialog.setOnDismissListener(d->{
            for(ExoPlayer player:players)player.release();
            players.clear();host.multi=null;
        });
        dialog.show();
        try{
            for(int i=0;i<selected.size();i++){
                if(i%2==0)grid.addView(host.horizontal(),new LinearLayout.LayoutParams(-1,0,1));
                Content c=selected.get(i);
                FrameLayout tile=new FrameLayout(host);tile.setFocusable(true);
                tile.setForeground(Ui.focusForeground(host,4));tile.setPadding(5,5,5,5);
                ((LinearLayout)grid.getChildAt(i/2)).addView(tile,new LinearLayout.LayoutParams(0,-1,1));
                PlayerView view=new PlayerView(host);view.setUseController(false);view.setFocusable(false);
                tile.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);tile.addView(view,-1,-1);
                TextView name=host.text(c.title,14,Ui.TEXT,true);name.setBackgroundColor(0xb0000000);name.setPadding(16,6,16,6);
                tile.addView(name,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
                ExoPlayer player=PlayerPreferences.build(host);
                players.add(player);view.setPlayer(player);
                player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon().setMaxVideoSize(1280,720).setMaxVideoBitrate(3000000).build());
                player.setVolume(i==0?1:0);
                player.addListener(new Player.Listener(){
                    public void onPlayerError(PlaybackException error){name.setText(c.title+Labels.get(R.string.nw_stream_or_decoder_unavailable));}
                });
                tile.setOnFocusChangeListener((v,focus)->{
                    if(focus)for(ExoPlayer other:players)other.setVolume(other==player?1:0);
                });
                tile.setOnClickListener(v->{dialog.dismiss();host.play(Collections.singletonList(c),0);});
                player.setMediaItem(MediaItem.fromUri(c.url));player.prepare();player.play();
                if(i==0)tile.requestFocus();
            }
        }catch(RuntimeException e){dialog.dismiss();host.toast(Labels.get(R.string.nw_multiview_unavailable_on_this_device));}
    }
}

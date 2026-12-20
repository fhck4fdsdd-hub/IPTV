package at.nightwave.iptv;

import android.view.*;
import android.widget.*;
import androidx.media3.ui.PlayerView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class PlaybackTest {
    private ActivityController<MainActivity> controller;
    private LiveStage stage;
    private LinearLayout page;
    private Button first,second;
    @Before public void setup(){
        controller=Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a=controller.get();
        page=a.vertical();
        ScrollView scroll=new ScrollView(a);
        LinearLayout rows=a.vertical();
        scroll.addView(rows);
        stage=new LiveStage(a,page,scroll);
        a.setContentView(stage);
        first=channel(rows,"one");second=channel(rows,"two");
        layoutStage();
    }
    private Button channel(LinearLayout rows,String id){
        Button b=new Button(rows.getContext());b.setText(id);
        b.setFocusableInTouchMode(true);rows.addView(b);
        stage.bind(b,new Content(Content.Kind.LIVE,id,id,"Group","","http://127.0.0.1:1/"+id+".ts","","","","","",0,0));
        return b;
    }
    private void layoutStage(){
        stage.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY));
        stage.layout(0,0,1080,720);
    }
    @After public void cleanup(){stage.close();controller.pause().stop().destroy();}
    @Test public void previewFullscreenAndBack(){
        first.requestFocus();first.performClick();layoutStage();
        PlayerView video=stage.findViewById(R.id.video);
        Object player=video.getPlayer();
        assertNotNull(player);
        assertTrue(video.getHeight()>0 && video.getHeight()<720);
        assertEquals(View.GONE,stage.findViewById(R.id.chrome).getVisibility());
        first.performClick();layoutStage();
        assertSame(video,stage.findViewById(R.id.video));
        assertSame(player,video.getPlayer());
        assertEquals(View.INVISIBLE,page.getVisibility());
        assertEquals(1080,video.getWidth());assertEquals(720,video.getHeight());
        assertTrue(stage.back());layoutStage();
        assertEquals(View.VISIBLE,page.getVisibility());assertTrue(first.hasFocus());
        assertSame(player,video.getPlayer());
        assertTrue(stage.back());assertNull(video.getPlayer());
        assertFalse(stage.back());
    }
    @Test @Config(qualifiers="w960dp-h540dp-land-television")
    public void focusDoesNotTune(){
        first.requestFocus();first.performClick();layoutStage();
        PlayerView old=stage.findViewById(R.id.video);
        assertTrue(old.getWidth()<1080);
        second.requestFocus();
        assertNull(old.getPlayer());assertNull(stage.findViewById(R.id.video));
        second.performClick();layoutStage();
        assertNotNull(stage.findViewById(R.id.video));
    }
    @Test public void filmControlsRespectTimeoutAndPause(){
        MainActivity a=controller.get();
        Content movie=new Content(Content.Kind.MOVIE,"42","Film","","","http://127.0.0.1:1/movie.mp4","","","","","",0,0);
        Playback p=new Playback(a,java.util.Collections.singletonList(movie),0,"",()->{});
        a.setContentView(p);
        controller.windowFocusChanged(true);
        p.fullscreen(true);
        p.render(Playback.State.FULLSCREEN);
        View chrome=p.findViewById(R.id.chrome);
        assertFalse(page.isShown());
        advance(2950);
        assertEquals(View.VISIBLE,chrome.getVisibility());
        advance(400);
        assertEquals(View.GONE,chrome.getVisibility());
        assertFalse(chrome.hasFocus());
        p.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER));
        assertEquals(View.VISIBLE,chrome.getVisibility());
        advance(3400);
        assertEquals(View.GONE,chrome.getVisibility());
        p.render(Playback.State.PAUSED);
        advance(4000);
        assertEquals(View.VISIBLE,chrome.getVisibility());
    }
    private void advance(long ms){
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(ms));
    }
    @Test public void channelKeyAndRotationKeepPlayer(){
        first.performClick();first.performClick();layoutStage();
        Playback p=(Playback)stage.getChildAt(1);
        PlayerView video=p.findViewById(R.id.video);
        Object player=video.getPlayer();
        p.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_CHANNEL_UP));
        stage.resize(true);layoutStage();
        assertEquals("two",p.item().id);
        assertTrue(stage.back());layoutStage();
        assertSame(player,video.getPlayer());
        assertTrue(second.hasFocus());
    }
    @Test public void rapidSwitchReleasesOldSurface(){
        for(int i=0;i<6;i++){
            PlayerView old=stage.findViewById(R.id.video);
            (i%2==0?first:second).performClick();
            if(old!=null)assertNull(old.getPlayer());
            assertEquals(2,stage.getChildCount());
        }
    }
}

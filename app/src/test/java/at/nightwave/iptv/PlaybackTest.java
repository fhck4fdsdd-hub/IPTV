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
    @Test public void menuReopensAtLeftEdgeButNeverInFullscreen(){
        MainActivity a=controller.get();
        ((ViewGroup)stage.getParent()).removeView(stage);
        SideMenu menu=new SideMenu(a,stage,"Live-TV",choice->{});
        a.setContentView(menu);
        first.requestFocus();
        KeyEvent left=new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT);
        menu.dispatchKeyEvent(left);
        assertTrue(menu.findViewWithTag("nav:Live-TV").isShown());
        assertTrue(menu.close());advance(250);
        assertFalse(menu.findViewWithTag("nav:Live-TV").isShown());
        first.performClick();first.performClick();
        menu.dispatchKeyEvent(left);
        assertFalse(menu.findViewWithTag("nav:Live-TV").isShown());
    }
    private Content film(String name,String rating,long added){
        return new Content(Content.Kind.MOVIE,name,name,"","","","","","",rating,"",0,0,added);
    }
    @Test public void shelvesRespectMetadataAndManualOrder(){
        Content first=film("A","9,1",100),second=film("B","8.0",200),unknown=film("C","",0);
        java.util.List<Content> movies=java.util.Arrays.asList(unknown,second,first);
        java.util.Map<String,java.util.List<Content>> rows=LibraryOrder.shelves(movies,0);
        assertArrayEquals(new String[]{"Neu hinzugefügt","Top Filme","Nach Bewertung"},rows.keySet().toArray());
        assertSame(second,rows.get(LibraryOrder.NEW).get(0));
        assertSame(first,rows.get(LibraryOrder.TOP).get(0));
        assertEquals(2,rows.get(LibraryOrder.RATED).size());
        LibraryOrder.sort(movies,3);
        assertSame(first,movies.get(0));
        assertTrue(LibraryOrder.shelves(movies,5).isEmpty());
    }
    @Test public void xmlGuideUsesAliasesAndIgnoresExpiredShows() throws Exception {
        String xml="<tv><channel id='demo'><display-name>News</display-name></channel>"+
            "<programme channel='demo' start='20250101090000 +0000' stop='20250101100000 +0000'><title>Old</title></programme>"+
            "<programme channel='demo' start='20250101100000 +0000' stop='20250101110000 +0000'><title>Current</title></programme></tv>";
        Guide g=Guide.parse(new java.io.ByteArrayInputStream(xml.getBytes("UTF-8")),Provider.xmlTimestamp("20250101103000 +0000"));
        assertTrue(g.lookup(film("News","",0)).contains("Current"));
        assertEquals("",g.lookup(film("Other","",0)));
    }
    @Test public void aspectOverrideOnlyAffectsFullscreen(){
        MainActivity a=controller.get();
        PlayerView view=new PlayerView(a);
        FrameLayout root=new FrameLayout(a);
        root.addView(view);
        a.getSharedPreferences("video",0).edit().putInt("format",4).apply();
        PlayerOptions options=new PlayerOptions(a,view);
        options.apply(true,1920,1080);
        assertEquals(1440,view.getLayoutParams().width);
        assertEquals(1080,view.getLayoutParams().height);
        options.apply(false,640,360);
        assertEquals(-1,view.getLayoutParams().width);
        assertEquals(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT,view.getResizeMode());
    }
    @Test public void settingsOpenFromPlayer(){
        first.performClick();first.performClick();layoutStage();
        View settings=stage.findViewById(R.id.controls).findViewById(androidx.media3.ui.R.id.exo_settings);
        assertNotNull(settings);
        assertTrue(settings.performClick());
        android.app.Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(d.isShowing());
        d.dismiss();
    }
    private static Content live(String id){
        return new Content(Content.Kind.LIVE,id,id,"Group","","http://127.0.0.1:1/"+id+".ts","","","","","",0,0);
    }
    private static <T> T child(View v,Class<T> cls){
        if(cls.isInstance(v))return cls.cast(v);
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                T found=child(group.getChildAt(i),cls);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private android.app.AlertDialog dialog(){
        return (android.app.AlertDialog)org.robolectric.shadows.ShadowDialog.getLatestDialog();
    }
    private void enter(String pin){
        android.app.AlertDialog d=dialog();
        assertTrue(d.isShowing());
        EditText field=child(d.getWindow().getDecorView(),EditText.class);
        field.setText(pin);
        d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
    }
    private void awaitPin() throws Exception {
        android.app.AlertDialog d=dialog();
        for(int i=0;i<500 && d.isShowing() && !d.getButton(-1).isEnabled();i++){
            Thread.sleep(10);advance(10);
        }
        assertTrue(!d.isShowing() || d.getButton(-1).isEnabled());
    }
    private void lock(boolean group)throws Exception{
        controller.get().locks.toggle(live("two"),group,()->{});
        enter("1827");enter("1827");awaitPin();
        assertTrue(controller.get().locks.locked(live("two")));
    }
    @Test public void pinGuardsPreviewAndDoesNotPersistUnlock()throws Exception{
        lock(false);
        second.performClick();
        assertFalse(stage.active());
        enter("1919");awaitPin();assertFalse(stage.active());
        enter("1827");awaitPin();assertTrue(stage.active());
        stage.close();
        second.performClick();assertFalse(stage.active());
        dialog().cancel();assertFalse(stage.active());
    }
    @Test public void remoteCannotSkipPin()throws Exception{
        lock(false);
        first.performClick();first.performClick();layoutStage();
        Playback p=(Playback)stage.getChildAt(1);
        p.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_CHANNEL_UP));
        assertEquals("one",p.item().id);
        dialog().cancel();
        assertEquals("one",p.item().id);
    }
    @Test public void categoryLockIncludesOtherChannels()throws Exception{
        lock(true);
        assertTrue(controller.get().locks.locked(live("one")));
        first.performClick();assertFalse(stage.active());dialog().cancel();
    }
    @Test public void introExitsWithoutLeavingAnOverlay(){
        View decor=controller.get().getWindow().getDecorView();
        assertNotNull(child(decor,Intro.class));
        advance(2000);
        assertNull(child(decor,Intro.class));
    }
    @Test public void rapidSwitchReleasesOldSurface(){
        for(int i=0;i<6;i++){
            PlayerView old=stage.findViewById(R.id.video);
            (i%2==0?first:second).performClick();
            if(old!=null)assertNull(old.getPlayer());
            assertEquals(2,stage.getChildCount());
        }
    }
    @Test public void guideMatchesQualitySuffixAndTimeZone()throws Exception{
        String xml="<tv><channel id='demo'><display-name>News</display-name></channel>"+
            "<programme channel='demo' start='20250101110000 +0100' stop='20250101120000 +0100'><title>Now</title></programme>"+
            "<programme channel='demo' start='20250101110000 +0000' stop='20250101120000 +0000'><title>Next</title></programme></tv>";
        long now=Provider.xmlTimestamp("20250101103000 +0000");
        Guide g=Guide.parse(new java.io.ByteArrayInputStream(xml.getBytes("UTF-8")),now);
        String label=g.lookup(live("DE: News HD"));
        assertTrue(label.contains("Now\nDanach"));
        assertTrue(label.endsWith("Next"));
    }
    @Test public void xtreamEpochAndBase64()throws Exception{
        org.json.JSONObject entry=new org.json.JSONObject().put("title","TmV3cw==")
            .put("start_timestamp","1735725600").put("stop_timestamp",1735729200L);
        Content.Program p=Provider.xtreamPrograms(new org.json.JSONArray().put(entry),1735725620000L).get(0);
        assertEquals("News",p.title);
        assertTrue(p.current(1735725620000L));
        assertFalse(p.current(1735729200000L));
    }
    @Test public void recordingConflictAllowsAdjacentWindows()throws Exception{
        MainActivity a=controller.get();
        Recorder.db(a).edit().putString("test",new org.json.JSONObject().put("status",Recorder.PLAN)
            .put("start",100).put("end",200).toString()).commit();
        assertTrue(Recorder.overlaps(a,90,101));
        assertFalse(Recorder.overlaps(a,200,300));
        Recorder.db(a).edit().remove("test").commit();
    }
    @Test public void recordsHlsSegmentsFromLocalServer()throws Exception{
        byte[] ts=new byte[376];ts[0]=ts[188]=0x47;
        byte[] playlist="#EXTM3U\n#EXT-X-MEDIA-SEQUENCE:2\na.ts\nb.ts\n#EXT-X-ENDLIST\n".getBytes("UTF-8");
        java.net.ServerSocket server=new java.net.ServerSocket(0,3,java.net.InetAddress.getByName("127.0.0.1"));
        Thread serving=new Thread(()->{
            for(int i=0;i<3;i++)try(java.net.Socket socket=server.accept()){
                java.io.BufferedReader request=new java.io.BufferedReader(new java.io.InputStreamReader(socket.getInputStream()));
                byte[] data=request.readLine().contains(".ts ")?ts:playlist;
                while(!request.readLine().isEmpty()){}
                java.io.OutputStream out=socket.getOutputStream();
                out.write(("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: "+data.length+"\r\n\r\n").getBytes("US-ASCII"));
                out.write(data);
            }catch(java.io.IOException e){return;}
        });
        java.io.File file=java.io.File.createTempFile("nightwave",".ts");
        serving.start();
        try{
            new Capture().run("http://127.0.0.1:"+server.getLocalPort()+"/index.m3u8",file);
            assertEquals(752,file.length());
        }finally{server.close();serving.join(1000);file.delete();}
    }
    private void remote(View view,int code){
        view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,code));
        view.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,code));
    }
    @Test public void liveTabFocusAndProgrammeRoundTrip()throws Exception{
        MainActivity a=controller.get();
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("items");
        field.setAccessible(true);field.set(a,java.util.Arrays.asList(live("one"),live("two")));
        advance(2200);
        a.select("Live-TV");advance(300);
        View decor=a.getWindow().getDecorView();
        SideMenu menu=child(decor,SideMenu.class);
        Timeline.Row row=decor.findViewWithTag(MainActivity.tag("live",live("one")));
        assertNotNull(row);
        assertSame(row,menu.findFocus());
        long now=System.currentTimeMillis();
        row.strip.setPrograms(java.util.Arrays.asList(
            new Content.Program("A",now-Timeline.HALF,now+3600000,""),
            new Content.Program("B",now+3600000,now+7200000,"")),"");
        remote(menu,KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals(0,row.cursor);
        remote(menu,KeyEvent.KEYCODE_DPAD_RIGHT);assertEquals(1,row.cursor);
        remote(menu,KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("Aufnahme planen",dialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).getText().toString());
        dialog().dismiss();advance(50);
        remote(menu,KeyEvent.KEYCODE_DPAD_LEFT);assertEquals(0,row.cursor);
        remote(menu,KeyEvent.KEYCODE_DPAD_LEFT);assertEquals(-1,row.cursor);
        assertSame(row,menu.findFocus());
        long touchTime=System.currentTimeMillis();
        android.view.MotionEvent down=android.view.MotionEvent.obtain(touchTime,touchTime,0,10,20,0);
        android.view.MotionEvent up=android.view.MotionEvent.obtain(touchTime,touchTime+20,1,10,20,0);
        row.strip.dispatchTouchEvent(down);row.strip.dispatchTouchEvent(up);
        down.recycle();up.recycle();advance(40);
        assertEquals("Aufnehmen",dialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).getText().toString());
        dialog().dismiss();advance(40);
        remote(menu,KeyEvent.KEYCODE_DPAD_CENTER);
        LiveStage active=child(decor,LiveStage.class);
        assertTrue(active.active());
        remote(menu,KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(active.inFullscreen());
        a.onBackPressed();assertFalse(active.inFullscreen());
        a.onBackPressed();assertFalse(active.active());
        remote(menu,KeyEvent.KEYCODE_DPAD_LEFT);assertTrue(menu.close());
        assertSame(row,menu.findFocus());
    }
    @Test public void exitNeedsConfirmation(){
        MainActivity a=controller.get();
        advance(2200);a.onBackPressed();
        assertFalse(a.isFinishing());
        dialog().getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();
        advance(100);assertFalse(a.isFinishing());
        a.onBackPressed();
        dialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
        advance(100);assertTrue(a.isFinishing());
    }
}

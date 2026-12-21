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
@Config(sdk=34,qualifiers="de")
public class PlaybackTest {
    @Test @Config(qualifiers="television")
    public void tvLauncherUsesWideIconsAndBanner(){
        MainActivity activity=controller.get();
        android.graphics.drawable.Drawable banner=activity.getDrawable(R.drawable.tv_banner);
        assertEquals(16f/9f,(float)banner.getIntrinsicWidth()/banner.getIntrinsicHeight(),0.01f);
        for(int id:new int[]{activity.getApplicationInfo().icon, R.mipmap.ic_launcher,
                R.mipmap.ic_launcher_round}){
            android.graphics.drawable.BitmapDrawable tile=
                (android.graphics.drawable.BitmapDrawable)activity.getDrawable(id);
            assertEquals(640,tile.getBitmap().getWidth());
            assertEquals(360,tile.getBitmap().getHeight());
        }
    }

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
    @Test @Config(qualifiers="de-w960dp-h540dp-land-television")
    public void previewFollowsFocusAndKeepsPlayer(){
        first.requestFocus();first.performClick();layoutStage();
        PlayerView old=stage.findViewById(R.id.video);
        assertTrue(old.getWidth()<1080);
        Object player=old.getPlayer();
        second.requestFocus();advance(260);layoutStage();
        assertSame(player,old.getPlayer());assertSame(old,stage.findViewById(R.id.video));
        assertEquals("two",((Playback)stage.getChildAt(1)).item().id);
        assertFalse(stage.inFullscreen());
        assertTrue(stage.back());assertNull(old.getPlayer());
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
            "<programme channel='demo' start='20250101100000 +0000' stop='20250101110000 +0000'><title>Current</title><category>Sport</category></programme></tv>";
        Guide g=Guide.parse(new java.io.ByteArrayInputStream(xml.getBytes("UTF-8")),Provider.xmlTimestamp("20250101103000 +0000"));
        assertTrue(g.lookup(film("News","",0)).contains("Current"));
        assertEquals("Sport",g.list(live("News")).get(0).category);
        assertEquals("",g.lookup(film("Other","",0)));
    }
    @Test public void centralEuropeanTimeEvenWithUtcDevice() throws Exception {
        java.util.TimeZone original=java.util.TimeZone.getDefault();
        try{
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));
            AppTime.useDevice(controller.get(),false);
            long winter=Provider.xmlTimestamp("20261221140000 +0000");
            assertEquals("15:00",AppTime.clock(winter));
            assertEquals("16:00",AppTime.clock(Provider.xmlTimestamp("20260721140000 +0000")));
            assertEquals("15:00",AppTime.clock(Provider.xmlTimestamp("20261221150000 +0100")));
            assertTrue(Recordings.time(winter).endsWith("15:00"));
            assertEquals("15:00 – 16:00   Spiel",Guide.label(winter,winter+3600000,"Spiel"));
            String game="{events:[{idEvent:1,strSport:'Soccer',strEvent:'A vs B',dateEvent:'2026-12-21',strTime:'14:00:00'}]}";
            assertEquals("15:00",Fixtures.parse(game,AppTime.zone()).get(0).clock());
            assertEquals("01:59",AppTime.clock(Provider.xmlTimestamp("20260329005900 +0000")));
            assertEquals("03:00",AppTime.clock(Provider.xmlTimestamp("20260329010000 +0000")));
            AppTime.useDevice(controller.get(),true);
            assertEquals("14:00",AppTime.clock(winter));
        }finally{
            java.util.TimeZone.setDefault(original);AppTime.useDevice(controller.get(),false);
        }
    }
    @Test public void onlineScheduleHandlesLocalDatesAndMissingTimes() throws Exception {
        String data="{events:[{idEvent:1,strSport:'Soccer',strHomeTeam:'Team A',strAwayTeam:'Team B',dateEvent:'2026-12-21',strTime:'23:30:00'},"
            +"{idEvent:2,strSport:'Darts',strEvent:'PDC',dateEvent:'2026-12-21',strTime:'00:00:00'},"
            +"{idEvent:3,strEvent:'Cancelled',dateEvent:'2026-12-21',strStatus:'CANC'},"
            +"{idEvent:4,strEvent:'Invalid',dateEvent:'bad'}]}";
        java.util.List<Fixtures> games=Fixtures.parse(data,java.time.ZoneId.of("Europe/Berlin"));
        assertEquals(2,games.size());
        assertEquals("00:30",games.get(0).clock());
        assertEquals(22,games.get(0).day.getDayOfMonth());
        assertEquals("Team B",games.get(0).away);
        assertNull(games.get(1).kickoff);
        assertEquals("PDC",games.get(1).home);
    }
    @Test public void footballReadsAwayFirstAndSkipsMissingData() throws Exception {
        String data="{events:[{}, {id:2,date:'2026-12-21T20:00Z',status:{type:{state:'pre'}},"
            +"competitions:[{competitors:[{homeAway:'away',team:{displayName:'Villa'}},"
            +"{homeAway:'home',team:{displayName:'Chelsea'}}]}]}]}";
        java.util.List<Fixtures> games=Fixtures.football(data,java.time.ZoneId.of("Europe/Berlin"));
        assertEquals(1,games.size());
        assertEquals("Chelsea",games.get(0).home);
        assertEquals("Villa",games.get(0).away);
        assertEquals("21:00",games.get(0).clock());
    }
    @Test public void listGrowsWithoutClickNearBottom() throws Exception {
        MainActivity a=controller.get();
        ScrollView viewport=new ScrollView(a);
        LinearLayout rows=a.vertical();
        viewport.addView(rows);a.setContentView(viewport);
        java.lang.reflect.Field field=MainActivity.class.getDeclaredField("scroll");
        field.setAccessible(true);field.set(a,viewport);
        a.incremental(rows,12,5,"test",(holder,from,to)->{
            for(int i=from;i<to;i++)holder.addView(new Button(a),-1,600);
        });
        LinearLayout holder=(LinearLayout)rows.getChildAt(0);
        advance(100);
        assertTrue("holder height "+holder.getHeight(),holder.getHeight()>=3000);
        assertEquals(5,holder.getChildCount());
        viewport.scrollTo(0,3000);advance(100);
        assertTrue("viewport height "+viewport.getHeight(),viewport.getScrollY()>0);
        assertEquals(10,holder.getChildCount());
        viewport.scrollTo(0,6000);advance(100);
        assertEquals(12,holder.getChildCount());
    }
    @Test public void todayExcludesReplaysDuplicatesAndTomorrow(){
        long now=java.time.Instant.parse("2026-03-28T23:00:00Z").toEpochMilli();
        long until=Sports.midnight(now,java.time.ZoneId.of("Europe/Berlin"));
        assertEquals(23*3600000L,until-now);
        java.util.Map<String,Sports> matches=new java.util.LinkedHashMap<>();
        java.util.List<Content.Program> entries=java.util.Arrays.asList(
            new Content.Program("A gegen B",now-100,now+100,"","Sport"),
            new Content.Program("Bundesliga",now+500,now+1000,""),
            new Content.Program("Tennis",now-200,now,""),
            new Content.Program("Fußball Highlights",now,now+200,""),
            new Content.Program("Tagesschau",now,now+200,""),
            new Content.Program("Champions League",until,until+1000,""));
        Sports.collect(matches,live("ARD"),entries,now,until);
        Sports.collect(matches,live("ARD HD"),entries,now,until);
        assertEquals(2,matches.size());
        assertTrue(matches.values().iterator().next().program.current(now));
    }
    @Test public void libraryToolbarSupportsRemote(){
        MainActivity a=controller.get();
        ((ViewGroup)stage.getParent()).removeView(stage);
        SideMenu menu=new SideMenu(a,stage,"Aktuelles",choice->{});
        a.setContentView(menu);
        for(String name:new String[]{"Aktuelles","Suche","Aufnahmen","Einstellungen"})
            menu.findViewWithTag("nav:"+name).setFocusableInTouchMode(true);
        menu.open();
        assertNull(menu.findViewWithTag("nav:Mehr"));
        int[] keys={19,22,22,21,20};
        String[] expected={"Suche","Aufnahmen","Einstellungen","Aufnahmen","Aktuelles"};
        for(int i=0;i<keys.length;i++){
            assertTrue(menu.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,keys[i])));
            assertEquals("nav:"+expected[i],menu.findFocus().getTag());
        }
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
        View hidden=stage.findViewById(R.id.controls).findViewById(androidx.media3.ui.R.id.exo_settings);
        assertFalse(hidden.isShown());
        for(int i=0;i<3;i++){
            View quick=stage.findViewWithTag("player:quick:"+i);
            assertTrue(quick.isShown());assertTrue(quick.performClick());
            android.app.Dialog sheet=org.robolectric.shadows.ShadowDialog.getLatestDialog();
            assertTrue(sheet.isShowing());sheet.dismiss();
        }
        View settings=stage.findViewWithTag("player:settings");
        assertTrue(settings.isShown());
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
    @Test public void rapidSwitchKeepsSingleSurface(){
        for(int i=0;i<6;i++){
            PlayerView old=stage.findViewById(R.id.video);
            (i%2==0?first:second).performClick();
            if(old!=null){assertSame(old,stage.findViewById(R.id.video));assertNotNull(old.getPlayer());}
            assertEquals(i%2==0?"one":"two",((Playback)stage.getChildAt(1)).item().id);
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
    @Test public void coversAndGuideReuseLocalResponses()throws Exception{
        byte[] png=java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=");
        java.time.format.DateTimeFormatter fmt=java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss XX",java.util.Locale.ROOT);
        java.time.OffsetDateTime now=java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC);
        byte[] xml=("<tv><programme channel='one' start='"+now.minusMinutes(1).format(fmt)
            +"' stop='"+now.plusHours(1).format(fmt)+"'><title>Test</title></programme></tv>").getBytes("UTF-8");
        java.util.concurrent.atomic.AtomicInteger hits=new java.util.concurrent.atomic.AtomicInteger();
        try(java.net.ServerSocket server=new java.net.ServerSocket(0,4,java.net.InetAddress.getByName("127.0.0.1"))){
            Thread serving=new Thread(()->{
                while(!server.isClosed())try(java.net.Socket socket=server.accept()){
                    java.io.BufferedReader request=new java.io.BufferedReader(new java.io.InputStreamReader(socket.getInputStream()));
                    String line=request.readLine();
                    byte[] data=line.contains("cover.png")?png:xml;
                    hits.incrementAndGet();
                    while(!request.readLine().isEmpty()){}
                    java.io.OutputStream out=socket.getOutputStream();
                    out.write(("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: "+data.length+"\r\n\r\n").getBytes("US-ASCII"));
                    out.write(data);
                }catch(java.io.IOException end){return;}
            });
            serving.start();
            String base="http://127.0.0.1:"+server.getLocalPort();
            java.io.File dir=java.nio.file.Files.createTempDirectory("art-test").toFile();
            assertArrayEquals(png,Art.bytes(dir,base+"/cover.png"));
            assertArrayEquals(png,Art.bytes(dir,base+"/cover.png"));
            assertEquals(1,hits.get());
            Provider provider=new Provider(Provider.Type.XTREAM,base,"test","test");
            provider.schedule("");
            assertEquals("Test",provider.programs(live("one"),"").get(0).title);
            assertEquals(2,hits.get());
            for(java.io.File entry:dir.listFiles())entry.delete();
            dir.delete();
        }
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
    @Test public void profileHistoryIsSeparateAndOriginalDataRemains(){
        MainActivity a=controller.get();
        Store original=new Store(a);
        original.favorite("film",true);original.progress("film",15000,60000);
        original.seriesProgress("series",true);
        a.getSharedPreferences("profiles",0).edit().putString("active","other").apply();
        Store other=new Store(a);
        assertFalse(other.hasFavorites());assertFalse(other.hasProgress());
        assertFalse(other.seriesProgress("series"));assertEquals(0,other.position("film"));
        other.progress("film",21000,60000);
        a.getSharedPreferences("profiles",0).edit().remove("active").apply();
        assertTrue(new Store(a).favorite("film"));assertEquals(15000,new Store(a).position("film"));
        assertEquals(21000,other.position("film"));
    }
    @Test public void startupChooserActivatesSelectedProfile(){
        MainActivity a=controller.get();
        a.getSharedPreferences("profiles",0).edit().putString("name.second","Alex").apply();
        boolean[] chosen={false};
        new Profiles(a,true,()->chosen[0]=true).show();
        android.app.Dialog chooser=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        View tile=chooser.getWindow().getDecorView().findViewWithTag("profile:second");
        View edit=chooser.getWindow().getDecorView().findViewWithTag("profile:edit");
        View add=chooser.getWindow().getDecorView().findViewWithTag("profile:add");
        assertEquals(edit.getId(),tile.getNextFocusDownId());
        assertEquals(tile.getId(),add.getNextFocusUpId());
        assertFalse(((ViewGroup)tile.getParent()).getClipChildren());
        assertTrue(tile.performClick());
        assertTrue(chosen[0]);assertFalse(chooser.isShowing());
        assertEquals("Alex",Profiles.current(a));
    }
    @Test public void continueUsesMostRecentEpisode(){
        Store s=new Store(controller.get());
        Content one=live("one"),two=live("two");
        s.progress(one.key(),15000,60000);s.progress(two.key(),18000,60000);
        s.lastEpisode("series",two.key());
        assertEquals(1,s.resumeEpisode("series",java.util.Arrays.asList(one,two)));
        s.progress(two.key(),60000,60000);
        assertEquals(0,s.resumeEpisode("series",java.util.Arrays.asList(one,two)));
    }
    @Test public void episodeActionsRespectBoundaries(){
        assertEquals(0,Playback.actionAt(500,90000,1000,9000,true));
        assertEquals(1,Playback.actionAt(1000,90000,1000,9000,true));
        assertEquals(0,Playback.actionAt(9000,90000,1000,9000,true));
        assertEquals(2,Playback.actionAt(80000,90000,1000,9000,true));
        assertEquals(0,Playback.actionAt(80000,90000,1000,9000,false));
        assertEquals(0,Playback.actionAt(80000,-1,1000,9000,true));
    }
    @Test public void lockedFocusCannotAutoTune()throws Exception{
        lock(false);
        first.requestFocus();first.performClick();layoutStage();
        second.requestFocus();advance(300);
        assertEquals("one",((Playback)stage.getChildAt(1)).item().id);
        second.performClick();dialog().cancel();
        assertEquals("one",((Playback)stage.getChildAt(1)).item().id);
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
    @Test public void providerAndChapterMarksCanAdvanceTheOffer()throws Exception{
        Content episode=live("chapter");
        EpisodeMarks.read(episode,new org.json.JSONObject().put("credits_start",1600)
            .put("intro_start_ms",4000).put("intro_end",82));
        assertEquals(4000,episode.openingMs);assertEquals(82000,episode.openingEndMs);
        assertEquals(1597000,EpisodeMarks.offerAt(1800000,episode.creditsMs,0));
        androidx.media3.extractor.metadata.id3.Id3Frame title=
            new androidx.media3.extractor.metadata.id3.TextInformationFrame("TIT2",null,"Abspann");
        EpisodeMarks marks=new EpisodeMarks();
        marks.inspect(new androidx.media3.common.Metadata(new androidx.media3.extractor.metadata.id3.ChapterFrame(
            "ch07",1630000,1800000,-1,-1,new androidx.media3.extractor.metadata.id3.Id3Frame[]{title})));
        assertEquals(1630000,marks.credits);
        assertEquals(0,Playback.actionAt(1626999,1800000,0,0,true,marks.credits,190000));
        assertEquals(2,Playback.actionAt(1627000,1800000,0,0,true,marks.credits,190000));
        assertEquals(1647000,EpisodeMarks.offerAt(1800000,0,150000));
        assertEquals(1710000,EpisodeMarks.offerAt(1800000,40000,0));
        assertEquals(570000,EpisodeMarks.offerAt(600000,0,0));
    }
    @Test public void profileChooserWaitsForIntroAndDoesNotReload()throws Exception{
        MainActivity a=controller.get();
        java.lang.reflect.Field provider=MainActivity.class.getDeclaredField("provider");
        provider.setAccessible(true);provider.set(a,new Provider(Provider.Type.M3U_URL,"https://example.invalid","",""));
        a.render();
        View decor=a.getWindow().getDecorView();
        assertNotNull(child(decor,Intro.class));
        android.app.Dialog before=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertTrue(before==null || !before.isShowing());
        advance(2200);
        assertNull(child(decor,Intro.class));
        android.app.Dialog picker=org.robolectric.shadows.ShadowDialog.getLatestDialog();
        assertNotNull(picker);assertTrue(picker.isShowing());
        picker.getWindow().getDecorView().findViewWithTag("profile:main").performClick();
        advance(200);
        assertFalse(picker.isShowing());assertNull(child(decor,Intro.class));
        assertNotNull(child(decor,SideMenu.class));
    }
    @Test public void pulsePeaksDuringStartupAndLoopsSmoothly(){
        assertEquals(0f,Intro.pulse(0),.001f);
        assertEquals(1f,Intro.pulse(720),.001f);
        assertEquals(0f,Intro.pulse(1440),.001f);
        assertEquals(Intro.pulse(180),Intro.pulse(1620),.001f);
    }
    @Test public void launcherUsesAdaptiveLayers(){
        android.graphics.drawable.Drawable icon=controller.get().getDrawable(R.mipmap.ic_launcher);
        assertTrue(icon instanceof android.graphics.drawable.AdaptiveIconDrawable);
        android.graphics.drawable.AdaptiveIconDrawable adaptive=(android.graphics.drawable.AdaptiveIconDrawable)icon;
        assertNotNull(adaptive.getBackground());assertNotNull(adaptive.getForeground());
        assertNotNull(adaptive.getMonochrome());
        android.graphics.drawable.AdaptiveIconDrawable round=(android.graphics.drawable.AdaptiveIconDrawable)
            controller.get().getDrawable(R.mipmap.ic_launcher_round);
        assertTrue(round.getForeground() instanceof android.graphics.drawable.InsetDrawable);
        android.graphics.drawable.Drawable banner=controller.get().getDrawable(R.drawable.tv_banner);
        assertEquals(16f/9,banner.getIntrinsicWidth()/(float)banner.getIntrinsicHeight(),.01f);
    }
    @Test public void nextEpisodeWorksWithProviderTimeAndNoSeriesId()throws Exception{
        MainActivity a=controller.get();
        Content firstEpisode=new Content(Content.Kind.EPISODE,"ep1","One","Series","","http://127.0.0.1:1/a.mp4","","","","","",1,1);
        Content secondEpisode=new Content(Content.Kind.EPISODE,"ep2","Two","Series","","http://127.0.0.1:1/b.mp4","","","","","",1,2);
        EpisodeMarks.read(firstEpisode,new org.json.JSONObject().put("duration_secs","1800"));
        Playback playback=new Playback(a,java.util.Arrays.asList(firstEpisode,secondEpisode),0,"",()->{});
        a.setContentView(playback);
        try{
            playback.fullscreen(true);playback.start(1740000,false);
            TextView next=playback.findViewWithTag("player:next");
            assertTrue(next.getText().toString().contains("Nächste Folge"));
            advance(1);
            TextView prompt=playback.findViewWithTag("player:suggestion");
            assertEquals(View.VISIBLE,prompt.getVisibility());
            assertTrue(prompt.performClick());
            assertSame(secondEpisode,playback.item());
            assertEquals(View.GONE,next.getVisibility());
            TextView previous=playback.findViewWithTag("player:previous");
            assertEquals("Vorherige Folge",previous.getContentDescription());
        }finally{playback.stop();}
    }
    @Test public void episodeFallbacksHandleMissingDurationAndLateCredits()throws Exception{
        assertEquals(2,Playback.actionAt(1100000,-1,0,0,true,1101000,0));
        assertEquals(0,Playback.actionAt(1100000,-1,0,0,false,1101000,0));
        assertEquals(1770000,EpisodeMarks.offerAt(1800000,1799000,0));
        assertEquals(0,EpisodeMarks.durationMs("unknown"));
        assertEquals(2640000,EpisodeMarks.durationMs("00:44:00"));
        String m3u="#EXTM3U\n#EXTINF:2640.5,Show S01E01\nhttps://example.invalid/series/1.mp4\n";
        Content entry=M3uParser.parse(new java.io.StringReader(m3u),"").items.get(0);
        assertEquals(2640000,EpisodeMarks.durationMs(entry.duration));
    }

    @Test public void migratesSeriesWithoutRetainingStreamAddresses(){
        MainActivity a=controller.get();
        android.content.SharedPreferences p=new Store(a).p;
        String old="EPISODE:https://provider.invalid/account/password/stream";
        p.edit().remove("historyV2").putString("user.other.recent_1",old).apply();
        Store.migrate(p);Store.migrate(p);
        assertEquals(Store.hash(old),p.getString("user.other.recent_1",""));
        new Store(a).lastEpisode("show",old);
        assertFalse(p.getAll().toString().contains("password"));
    }
    @Test public void separateSourceSlots(){
        MainActivity a=controller.get();
        Store first=new Store(a);first.favorite("same",true);
        a.device().edit().putString("slot","account2").apply();
        assertFalse(new Store(a).favorite("same"));
        a.device().edit().remove("slot").apply();
        assertTrue(new Store(a).favorite("same"));
    }
    @Test public void httpIsOptIn(){
        MainActivity a=controller.get();
        Preferences.http(a,false);
        assertFalse(Network.permitted("http://example.org/a"));
        assertTrue(Network.permitted("https://example.org/a"));
        assertFalse(Network.permitted("file:///data/example"));
        Preferences.http(a,true);assertTrue(Network.permitted("http://example.org/a"));
        assertTrue(new Store(a).p.getBoolean("http",false));
        a.device().edit().putString("slot","account2").apply();
        assertFalse(new Store(a).p.getBoolean("http",false));
        assertFalse(Network.permitted("http://example.org/a",false));
        a.device().edit().remove("slot").apply();
        Preferences.http(a,false);
    }
    @Test public void purgeOnlyRemovesCurrentSourcesTimers()throws Exception{
        MainActivity a=controller.get();
        String id=java.util.UUID.randomUUID().toString(),other=java.util.UUID.randomUUID().toString();
        Recorder.db(a).edit().putString(id,"{status:'Geplant'}").putString(other,"{slot:'account2'}").apply();
        assertTrue(Recorder.file(a,id).createNewFile());
        Recordings.purge(a,"nightwave");
        assertFalse(Recorder.file(a,id).exists());assertFalse(Recorder.db(a).contains(id));assertTrue(Recorder.db(a).contains(other));
    }
    @Test public void backupRoundtripAndAuthentication()throws Exception{
        char[] pass="test-password".toCharArray();
        byte[] plain="favorite".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] data=Backup.crypt(true,pass,plain);
        assertArrayEquals(plain,Backup.crypt(false,pass,data));
        data[33]^=1;
        assertThrows(java.security.GeneralSecurityException.class,()->Backup.crypt(false,pass,data));
        assertFalse(Backup.valid(2,"provider","secret"));
        assertFalse(Backup.valid(1,"audio",70));
    }
    @Test public void updatesRejectPrereleasesAndUnknownHosts()throws Exception{
        assertTrue(Updates.newer("1.10.0","1.4.0"));assertFalse(Updates.newer("1.4.1-rc","1.4.0"));
        assertFalse(Updates.newer("1.4.0","1.4.1"));
        org.json.JSONObject file=new org.json.JSONObject().put("browser_download_url","https://example.org/app.apk")
            .put("digest","sha256:"+Store.hash("apk"));
        org.json.JSONObject release=new org.json.JSONObject().put("tag_name","v1.5.0").put("assets",new org.json.JSONArray().put(file));
        assertThrows(java.io.IOException.class,()->Updates.asset(release,"1.5.0"));
        file.put("browser_download_url","https://github.com/fhck4fdsdd-hub/IPTV/releases/download/v1.5.0/NightWave-IPTV-1.5.0.apk");
        assertSame(file,Updates.asset(release,"1.5.0"));
        release.put("prerelease",true);assertThrows(java.io.IOException.class,()->Updates.asset(release,"1.5.0"));
    }
    @Test public void encryptedPhoneTransfer()throws Exception{
        try(PairingServer server=new PairingServer((java.net.Inet4Address)java.net.InetAddress.getByName("127.0.0.1"))){
            String code=server.secureCode();
            byte[] key=java.util.Base64.getUrlDecoder().decode(code.substring(code.indexOf('#')+1));
            java.util.concurrent.CompletableFuture<PairingServer.Entry> entry=new java.util.concurrent.CompletableFuture<>();
            new Thread(()->server.serve(entry::complete,()->entry.cancel(false))).start();
            String body="mode=xtream&address=https%3A%2F%2Fexample.org&user=me&password=hello";
            java.net.HttpURLConnection conn=(java.net.HttpURLConnection)new java.net.URL(server.url()).openConnection();
            conn.setReadTimeout(5000);conn.setDoOutput(true);conn.setRequestProperty("Content-Type","application/octet-stream");
            try(java.io.OutputStream out=conn.getOutputStream()){out.write(PairingServer.encrypt(key,server.url(),body.getBytes("UTF-8")));}
            assertEquals(200,conn.getResponseCode());
            assertEquals("hello",entry.get(5,java.util.concurrent.TimeUnit.SECONDS).password);
            conn.disconnect();
        }
    }
    @Test public void guideIndexExpiresAndRetainsProgrammes()throws Exception{
        long now=Provider.xmlTimestamp("20261221140000 +0000");
        String xml="<tv><programme channel='test' start='20261221135500 +0000' stop='20261221150000 +0000'><title>Match</title></programme></tv>";
        Guide g=Guide.parse(new java.io.ByteArrayInputStream(xml.getBytes("UTF-8")),now);
        java.io.ByteArrayOutputStream bytes=new java.io.ByteArrayOutputStream();
        g.write(new java.io.DataOutputStream(bytes));
        Guide cached=Guide.read(new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray())),now+5000);
        Content c=new Content(Content.Kind.LIVE,"test","test","","","","test","","","","",0,0);
        assertEquals("Match",cached.list(c).get(0).title);
        assertThrows(java.io.IOException.class,()->Guide.read(new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray())),now+1800001));
    }
    @Test public void liveScoreAndTeams()throws Exception{
        String data="{events:[{id:2,date:'2026-12-21T20:00Z',status:{type:{state:'in'},displayClock:'48'},"
            +"competitions:[{competitors:[{homeAway:'away',score:'2',team:{displayName:'Villa'}},"
            +"{homeAway:'home',score:'1',team:{displayName:'Chelsea'}}]}]}]}";
        Fixtures f=Fixtures.football(data,AppTime.zone()).get(0);
        assertTrue(f.live);assertTrue(f.score.contains("1:2"));assertTrue(Fixtures.match(f.home,"FC Chelsea vs Villa"));
    }

    @Test public void sportsCalendarDefaultsOnAndKeepsExplicitOptOut(){
        MainActivity a=controller.get();
        a.device().edit().remove("sports").apply();
        assertTrue(Preferences.row(a,0));
        a.device().edit().putBoolean("sports",false).apply();
        assertFalse(Preferences.row(a,0));
        a.device().edit().putBoolean("sports",true).apply();
        assertTrue(Preferences.row(a,0));
    }
    @Test @Config(qualifiers="en") public void englishUsesSameNavigationKeys(){
        assertEquals("Home",Labels.display("Aktuelles"));
        assertEquals("Movies",Labels.display("Filme"));
        assertEquals("Sports calendar",Labels.get(R.string.nw_sports_calendar));
        assertEquals("My provider",Labels.display("My provider"));
    }
}

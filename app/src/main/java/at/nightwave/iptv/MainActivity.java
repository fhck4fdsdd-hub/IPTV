package at.nightwave.iptv;
import android.app.*;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.GridLayoutManager;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.LinkProperties;
import android.net.LinkAddress;
import java.net.Inet4Address;
import java.net.InetAddress;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
public final class MainActivity extends Activity {
    static final int BG=Ui.BG, PANEL=Ui.SURFACE, PANEL2=Ui.SURFACE2, TEXT=Ui.TEXT, MUTED=Ui.MUTED, ACCENT=Ui.ACCENT;
    private static final int OPEN_M3U=81, ROW_LIMIT=20, CATEGORY_STEP=8, GRID_ROWS_STEP=5, LIST_STEP=40;
    private final ExecutorService worker=Executors.newFixedThreadPool(3);
    private final ExecutorService guideWorker=Executors.newFixedThreadPool(3);
    private final Handler ui=new Handler(Looper.getMainLooper());
    private PairingServer pairing; private AlertDialog pairDialog; private Future<?> importTask; private Network.ImportSession importSession;
    ChannelLock locks;
    private Store store; private CatalogCache catalogCache; private final ExecutorService cacheWorker=Executors.newSingleThreadExecutor();
    private long catalogTimestamp=0; private String cacheStatus="";
    private Provider provider; private Content.Catalog catalog=new Content.Catalog();
    private final Map<String,List<Content>> localSeries=new LinkedHashMap<>();
    private List<Content> items=new ArrayList<>();
    private LinearLayout root, body; private ScrollView scroll;
    private String tab="Aktuelles", category="Alle", query=""; private int generation=0;
    private boolean detail=false, setup=false, loading=false, tv=false;
    private Provider.Type setupType=Provider.Type.XTREAM;
    private EditText address,user,pass; private String fileUri="";
    private Content displayedDetail; private Content.Details detailData;
    private String selectedSeason="Alle";
    // Focus/scroll/list-length memory per screen, so returning from details or the player restores the position.
    private String screen;
    private final Map<String,String> focusMemory=new HashMap<>();
    private final Map<String,Integer> scrollMemory=new HashMap<>();
    private final Map<String,Integer> shownMemory=new HashMap<>();
    interface Builder { void build(LinearLayout holder,int from,int to); }
    private int dp(float v) { return (int)(getResources().getDisplayMetrics().density*v+0.5f); }
    private int posterW() { return tv?136:112; }
    private int posterH() { return posterW()*3/2; }
    private int wideW() { return tv?260:220; }
    private int wideH() { return wideW()*9/16; }
    private int contentWidthDp() {
        android.util.DisplayMetrics m=getResources().getDisplayMetrics();
        return (int)(m.widthPixels/m.density)-(tv?88:28)-32;
    }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        AppTime.init(this);
        Network.allowHttp=getSharedPreferences(Store.slot(this),0).getBoolean("http",false);
        tv=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_TYPE_MASK)==Configuration.UI_MODE_TYPE_TELEVISION;
        getWindow().getDecorView().setBackgroundColor(BG);
        locks=new ChannelLock(this);
        store=new Store(this);
        try{if(store.p.contains("xmltv"))customGuide=store.unseal(store.p.getString("xmltv",""));}catch(Exception ignored){}
        catalogCache=new CatalogCache(this);provider=store.provider();if(provider!=null)provider.cache=catalogCache;
        chooseAfterLoad=b==null;
        if(provider==null)showSetup(false);
        else if(provider.type!=Provider.Type.M3U_FILE&&!Network.permitted(provider.address))showSetup(true);
        else restoreOrLoad(provider);
        if(b==null)Updates.start(this);
        if(b==null && !loading){showIntro();finishIntro();}
    }
    @Override protected void onResume() {
        super.onResume();
        if(root!=null&&!setup&&!loading) {if(detail&&displayedDetail!=null&&detailData!=null)drawDetail(displayedDetail,detailData,"");else render();}
    }
    private boolean chooseAfterLoad;
    Dialog multi;
    private Profiles profiles;
    void profilesClosed(Profiles dialog){if(profiles==dialog)profiles=null;}
    private boolean initialMenu=true;
    private SideMenu menu;
    private LiveStage stage;
    private Timeline timeline;
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        if(root==null)return;
        if(stage!=null && stage.active())stage.resize(config.screenWidthDp>=600);
        else if(!loading && !setup){
            if(detail && detailData!=null)drawDetail(displayedDetail,detailData,"");
            else render();
        }
    }
    @Override protected void onStop() {
        stopSports();
        if(stage!=null)stage.close();
        if(multi!=null)multi.dismiss();locks.dismiss();closePairing(true);super.onStop();
    }
    @Override protected void onDestroy() { stopSports();if(profiles!=null)profiles.dismiss();generation++;closePairing(true);cancelImport();guideWorker.shutdownNow();worker.shutdownNow();cacheWorker.shutdown();super.onDestroy(); }
    void cancelImport(){if(importSession!=null){importSession.cancel();importSession=null;}if(importTask!=null){importTask.cancel(true);importTask=null;}}
    static boolean sameProvider(Provider a,Provider b){
        return a!=null&&b!=null&&a.type==b.type&&a.address.equals(b.address)&&a.username.equals(b.username)&&a.password.equals(b.password);
    }
    void resetNavigation(){
        tab="Aktuelles";category="Alle";query="";
        focusMemory.clear();scrollMemory.clear();shownMemory.clear();
    }
    private Intro intro;
    private void showIntro(){
        if(intro!=null)return;
        intro=new Intro(this,true);
        FrameLayout layer=new FrameLayout(this);
        layer.addView(intro);
        ((ViewGroup)getWindow().getDecorView()).addView(layer,new FrameLayout.LayoutParams(-1,-1));
    }
    private void openStartupProfiles(){
        if(!chooseAfterLoad || provider==null || loading || setup || isFinishing() || isDestroyed() || profiles!=null)return;
        // Fetch independently of the home rail so changing tabs won't discard a partial download.
        Provider source=provider;
        String guide=guideUrl();
        guideWorker.submit(()->{try{source.schedule(guide);}catch(Exception unavailable){/* Short EPG remains available. */}});
        refreshRules();
        profiles=new Profiles(this,true,()->{
            chooseAfterLoad=false;store=new Store(this);resetNavigation();render();
        });
        profiles.show();
    }
    private void finishIntro(){
        Intro current=intro;
        if(current==null)return;
        current.postDelayed(()->{
            if(current!=intro || loading || isDestroyed())return;
            intro=null;
            View layer=(View)current.getParent();
            if(layer==null)return;
            layer.animate().alpha(0).setDuration(220).withEndAction(()->{
                if(layer.getParent() instanceof ViewGroup)((ViewGroup)layer.getParent()).removeView(layer);
                openStartupProfiles();
            }).start();
        },current.remaining());
    }
    private void loadingScreen(){
        showIntro();
        shell(false);
        TextView cancel=button(Labels.get(R.string.nw_cancel),this::onBackPressed,false);
        cancel.setAlpha(0f);cancel.setVisibility(View.INVISIBLE);
        Intro screen=intro;
        FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);
        params.bottomMargin=dp(28);
        ViewGroup layer=(ViewGroup)screen.getParent();
        layer.removeViews(1,layer.getChildCount()-1);
        layer.addView(cancel,params);
        cancel.postDelayed(()->{
            if(screen==intro && loading){
                cancel.setVisibility(View.VISIBLE);cancel.animate().alpha(1).setDuration(200);cancel.requestFocus();
            }
        },4000);
    }
    void restoreOrLoad(Provider candidate){
        cancelImport();final int request=++generation;loading=true;setup=false;detail=false;
        loadingScreen();
        importTask=cacheWorker.submit(()->{
            CatalogCodec.Snapshot snapshot=null;Prepared ready=null;
            try{
                snapshot=catalogCache.load(candidate);
                if(snapshot!=null)ready=prepareItems(snapshot.catalog,candidate);
            }catch(Exception ignored){}
            final CatalogCodec.Snapshot result=snapshot;final Prepared prepared=ready;
            ui.post(()->{
                if(request!=generation||isFinishing()||isDestroyed())return;
                importTask=null;loading=false;
                if(result==null||prepared==null){load(candidate,false);return;}
                provider=candidate;catalog=result.catalog;items=prepared.items;localSeries.clear();localSeries.putAll(prepared.series);
                catalogTimestamp=result.timestamp;cacheStatus=Labels.get(R.string.nw_saved_catalog);setup=false;resetNavigation();render();
            });
        });
    }
    void saveCatalog(Provider candidate,Content.Catalog result,long timestamp){
        CatalogCache destination=catalogCache;
        cacheStatus=Labels.get(R.string.nw_saving_catalog);
        cacheWorker.execute(()->{
            boolean ok=false;
            try{destination.save(candidate,result,timestamp);ok=true;}catch(Exception ignored){}
            final boolean saved=ok;
            ui.post(()->{
                if(isDestroyed()||isFinishing()||!sameProvider(provider,candidate)||catalog!=result)return;
                cacheStatus=saved?Labels.get(R.string.nw_saved_locally):Labels.get(R.string.nw_local_save_failed);
                if(!setup&&!detail&&!loading&&tab.equals("Aktuelles")&&cacheLabel!=null)cacheLabel.setText(catalogStatus());
                if(!saved)toast(Labels.get(R.string.nw_could_not_save_the_catalog_it_will));
            });
        });
    }
    private TextView cacheLabel;
    String catalogStatus(){
        String count=String.format(Locale.getDefault(),Labels.get(R.string.nw_d_items),items.size());
        String stamp=catalogTimestamp>0?AppTime.format(AppTime.CATALOG,catalogTimestamp):"";
        return count+(stamp.isEmpty()?"":Labels.get(R.string.nw_updated)+stamp)+(cacheStatus.isEmpty()?"":" · "+cacheStatus);
    }
    void closePairing(boolean dismiss) {
        PairingServer old=pairing;pairing=null;if(old!=null)old.close();
        AlertDialog d=pairDialog;pairDialog=null;if(dismiss&&d!=null&&d.isShowing())d.dismiss();
    }
    Inet4Address localAddress() {
        ConnectivityManager manager=(ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
        if(manager==null)return null;
        List<android.net.Network> networks=new ArrayList<>();
        android.net.Network active=manager.getActiveNetwork();if(active!=null)networks.add(active);
        for(android.net.Network n:manager.getAllNetworks())if(!networks.contains(n))networks.add(n);
        for(android.net.Network n:networks){
            NetworkCapabilities caps=manager.getNetworkCapabilities(n);
            if(caps==null||(!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)))continue;
            LinkProperties props=manager.getLinkProperties(n);if(props==null)continue;
            for(LinkAddress link:props.getLinkAddresses()){
                InetAddress a=link.getAddress();if(a instanceof Inet4Address&&a.isSiteLocalAddress()&&!a.isLoopbackAddress())return (Inet4Address)a;
            }
        }
        return null;
    }
    Bitmap qrBitmap(String url)throws Exception {
        Map<EncodeHintType,Object> hints=new EnumMap<>(EncodeHintType.class);hints.put(EncodeHintType.MARGIN,4);
        BitMatrix matrix=new QRCodeWriter().encode(url,BarcodeFormat.QR_CODE,480,480,hints);
        int w=matrix.getWidth(),h=matrix.getHeight();int[] colors=new int[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++)colors[y*w+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
        return Bitmap.createBitmap(colors,w,h,Bitmap.Config.ARGB_8888);
    }
    void showPairing(boolean editing) {
        new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_set_up_with_phone))
            .setItems(new String[]{Labels.get(R.string.nw_tv_show_encrypted_pairing_code),Labels.get(R.string.nw_android_phone_open_photo_of_tv_code),Labels.get(R.string.nw_browser_unencrypted)},(d,i)->{
                if(i==0)showPairing(editing,true);
                else if(i==1)Phone.choose(this);
                else new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_unprotected_transfer))
                    .setMessage(Labels.get(R.string.nw_others_on_your_network_can_read_and))
                    .setPositiveButton(Labels.get(R.string.nw_continue_anyway),(b,w)->showPairing(editing,false)).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();
            }).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();
    }
    private void showPairing(boolean editing,boolean secure) {
        hideKeyboard();closePairing(true);
        LinearLayout panel=vertical();panel.setPadding(dp(20),dp(10),dp(20),dp(10));panel.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView status=text(Labels.get(R.string.nw_preparing_local_connection),16,TEXT,true);status.setGravity(Gravity.CENTER);
        add(panel,status,-1,-2,10);
        ImageView code=new ImageView(this);code.setScaleType(ImageView.ScaleType.FIT_CENTER);code.setContentDescription(Labels.get(R.string.nw_qr_code_for_phone_setup));code.setVisibility(View.GONE);
        add(panel,code,tv?238:224,tv?238:224,12);
        TextView info=text(secure?Labels.get(R.string.nw_photograph_this_code_with_your_android_phone):Labels.get(R.string.nw_use_the_same_home_network_on_your),14,MUTED,false);
        add(panel,info,-1,-2,0);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_set_up_with_phone)).setView(panel).setNegativeButton(Labels.get(R.string.nw_close),null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        pairDialog=dialog;dialog.setOnDismissListener(d->{if(pairDialog==dialog)closePairing(false);});dialog.show();
        worker.execute(()->{
            PairingServer newServer=null;
            try{
                Inet4Address ip=localAddress();
                if(ip==null)throw new java.io.IOException(Labels.get(R.string.nw_no_private_ipv4_address_found_connect_your));
                newServer=new PairingServer(ip);Bitmap bmp=qrBitmap(secure?newServer.secureCode():newServer.url());final PairingServer server=newServer;
                ui.post(()->{
                    if(pairDialog!=dialog||!dialog.isShowing()||isFinishing()){server.close();return;}
                    pairing=server;code.setImageBitmap(bmp);code.setVisibility(View.VISIBLE);
                    status.setText(Labels.get(R.string.nw_scan_qr_code_valid_for_5_minutes));
                    code.setOnClickListener(v->toast(Labels.get(R.string.nw_scan_the_code_with_your_phone_camera)));
                    worker.execute(()->server.serve(entry->ui.post(()->{
                        if(pairDialog!=dialog||!dialog.isShowing()||isFinishing())return;
                        closePairing(true);setupType="xtream".equals(entry.mode)?Provider.Type.XTREAM:Provider.Type.M3U_URL;
                        drawSetup(editing,entry.address,entry.user,entry.password);
                        toast(Labels.get(R.string.nw_details_received_select_connect_on_the_tv));
                    }),()->ui.post(()->{
                        if(pairDialog==dialog&&dialog.isShowing()){pairing=null;code.setVisibility(View.GONE);status.setText(Labels.get(R.string.nw_qr_code_expired_close_this_window_and));}
                    })));
                });
            }catch(Exception e){
                if(newServer!=null)newServer.close();
                ui.post(()->{if(pairDialog==dialog&&dialog.isShowing()){String m=e instanceof java.io.IOException?e.getMessage():null;status.setText(m!=null&&!m.contains("://")&&m.length()<180?m:Labels.get(R.string.nw_could_not_create_qr_code_check_your));}});
            }
        });
    }
    // ---------- Basic building blocks ----------
    GradientDrawable rounded(int fill,float radius,int stroke) {
        GradientDrawable d=new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(radius)); if(stroke!=0)d.setStroke(dp(2),stroke); return d;
    }
    StateListDrawable focusBackground(int fill,float radius) { return Ui.field(this,fill,radius); }
    TextView text(String value,int sp,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(value); t.setTextColor(color); t.setTextSize(sp);
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD); t.setIncludeFontPadding(true); return t;
    }
    TextView button(String title,Runnable action,boolean primary) {
        TextView t=text(title,tv?16:15,TEXT,true); t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(44)); t.setPadding(dp(20),dp(9),dp(20),dp(9));
        t.setBackground(Ui.pill(this,primary?ACCENT:PANEL2,22));
        t.setTextColor(Ui.textStates(primary?Ui.ON_ACCENT:TEXT,BG,primary?Ui.ON_ACCENT:ACCENT));
        t.setFocusable(true); t.setClickable(true); t.setOnClickListener(v->action.run());
        Ui.bindFocus(t,t,1.05f,dp(4)); return t;
    }
    LinearLayout vertical() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l; }
    LinearLayout horizontal() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l; }
    void open(ViewGroup g) { g.setClipChildren(false); g.setClipToPadding(false); }
    void add(LinearLayout l,View child,int w,int h,int bottom) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));p.bottomMargin=dp(bottom);l.addView(child,p);
    }
    void beside(LinearLayout l,View v,int width,int h) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width<0?width:dp(width),h<0?h:dp(h));p.rightMargin=dp(12);l.addView(v,p);
    }
    private Future<?> sportScan,fixtureScan;
    private Runnable refreshFixtures;
    private Runnable refreshSport;
    private final Handler sportClock=new Handler(Looper.getMainLooper());
    private void stopSports(){
        if(fixtureScan!=null)fixtureScan.cancel(true);
        if(refreshFixtures!=null)sportClock.removeCallbacks(refreshFixtures);
        fixtureScan=null;refreshFixtures=null;
        if(sportScan!=null)sportScan.cancel(true);
        if(refreshSport!=null)sportClock.removeCallbacks(refreshSport);
        sportScan=null;refreshSport=null;
    }
    private final List<Runnable> pageChecks=new ArrayList<>();
    void shell(boolean nav) {
        if(nav)getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        pageChecks.clear();
        stopSports();
        if(stage!=null)stage.close();
        root=vertical(); root.setBackground(new Mist()); open(root);
        root.setPadding(dp(tv?44:14),dp(tv?18:10),dp(tv?44:14),0);
        stage=null;timeline=null;
        if(!nav)screen=null;
        menu=null;
        if(nav && !tv){
            TextView openMenu=button(Labels.get(R.string.nw_menu),()->menu.open(),false);
            openMenu.setFocusable(false);
            add(root,openMenu,-2,-2,4);
        }
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        body=vertical(); open(body);
        int side=!nav&&tv?Math.max(10,(contentWidthDp()-720)/2):10;
        body.setPadding(dp(side),dp(10),dp(side),dp(48));
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        stage=new LiveStage(this,root,scroll);
        if(nav)menu=new SideMenu(this,stage,tab,name->{
            if(name.equals("Aufnahmen"))Recordings.library(this);else if(name.equals("Einstellungen"))showMenu();else select(name);
        });
        setContentView(nav?menu:stage);
        if(!loading)finishIntro();
        if(nav && tv && initialMenu){
            SideMenu current=menu;
            current.post(()->{if(current==menu && current.isAttachedToWindow()){
                initialMenu=false;current.open();
            }});
        }
    }
    private void switchProfile(){
        closePreview();
        profiles=new Profiles(this,false,()->{
            generation++;store=new Store(this);resetNavigation();detail=false;displayedDetail=null;
            initialMenu=false;render();
        });
        profiles.show();
    }
    SharedPreferences device(){return getSharedPreferences("device",0);}
    void showMenu() {
        String[] options={Labels.get(R.string.nw_continue_watching),Labels.get(R.string.nw_refresh_content),Labels.get(R.string.nw_manage_provider),Labels.get(R.string.nw_channel_lock_pin),Labels.get(R.string.nw_playback),Labels.get(R.string.nw_epg_source),Labels.get(R.string.nw_profile)+Profiles.current(this),Labels.get(R.string.nw_time_zone)+AppTime.zone().getId(),Labels.get(R.string.nw_privacy_security),Labels.get(R.string.nw_switch_provider),Labels.get(R.string.nw_home_screen),Labels.get(R.string.nw_backup_restore),"Updates",Labels.get(R.string.nw_series_recordings)};
        new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_settings)).setItems(options,(d,n)->{
            if(n==0)select("Weiter ansehen");else if(n==1&&provider!=null)load(provider,false);else if(n==2)showSetup(true);
            else if(n==3){
                if(stage!=null)stage.close();
                locks.manage(()->{toast(Labels.get(R.string.nw_channel_lock_updated));render();});
            }else if(n==4)PlayerPreferences.show(this);else if(n==5)guideSettings();
            else if(n==6)switchProfile();
            else if(n==8)Preferences.privacy(this);
            else if(n==9)Preferences.sources(this);
            else if(n==10)Preferences.home(this);
            else if(n==11)Backup.menu(this);
            else if(n==12)Updates.menu(this);
            else if(n==13)Recordings.rules(this);
            else if(n==7)new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_time_zone_alt))
                .setSingleChoiceItems(new String[]{Labels.get(R.string.nw_vienna_berlin_cet_and_cest),Labels.get(R.string.nw_device_time)+java.time.ZoneId.systemDefault().getId()},
                    AppTime.followsDevice()?1:0,(choice,index)->{
                        AppTime.useDevice(this,index==1);
                        choice.dismiss();render();
                    }).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();
        }).show();
    }
    void heading(String title,String sub) {add(body,text(title,tv?30:27,TEXT,true),-1,-2,6);if(!sub.isEmpty())add(body,text(sub,15,MUTED,false),-1,-2,18);}
    void message(String s) {message(body,s);}
    void message(LinearLayout into,String s) {TextView t=text(s,15,MUTED,false);t.setPadding(dp(6),0,dp(6),0);add(into,t,-1,-2,14);}
    void toast(String s) {Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void hideKeyboard() {View v=getCurrentFocus();if(v!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(),0);}
    // ---------- Setup ----------
    void showSetup(boolean editing) {
        generation++; cancelImport();closePairing(true);loading=false; setup=true; detail=false;
        if(editing&&provider!=null) {setupType=provider.type;fileUri=provider.type==Provider.Type.M3U_FILE?provider.address:"";}
        drawSetup(editing,provider!=null&&editing?provider.address:"",provider!=null&&editing?provider.username:"",provider!=null&&editing?provider.password:"");
    }
    EditText field(String hint,String value,int type) {
        EditText e=new EditText(this);e.setSingleLine(true);e.setTextColor(TEXT);e.setHintTextColor(MUTED);
        e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);e.setHint(hint);e.setText(value);e.setInputType(type);e.setPadding(dp(16),dp(10),dp(16),dp(10));e.setBackground(focusBackground(PANEL2,14));return e;
    }
    void drawSetup(boolean editing,String a,String u,String p) {
        shell(false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        heading(editing?Labels.get(R.string.nw_your_iptv_provider):Labels.get(R.string.nw_welcome_to_nightwave),Labels.get(R.string.nw_connect_your_own_iptv_subscription_nightwave_does));
        add(body,button(Labels.get(R.string.nw_switch_provider),()->Preferences.sources(this),false),-1,-2,8);
        add(body,button(Labels.get(R.string.nw_privacy_security),()->Preferences.privacy(this),false),-1,-2,8);
        add(body,button("Updates",()->Updates.menu(this),false),-1,-2,8);
        add(body,button(Labels.get(R.string.nw_backup_restore),()->Backup.menu(this),false),-1,-2,8);
        if(Preferences.row(this,0)){
            TextView notice=text(Labels.get(R.string.nw_sports_calendar_on_espn_and_thesportsdb_receive),14,MUTED,false);
            add(body,notice,-1,-2,8);
            TextView disable=button(Labels.get(R.string.nw_disable_sports_calendar),null,false);
            disable.setOnClickListener(v->{
                device().edit().putBoolean("sports",false).apply();
                notice.setVisibility(View.GONE);disable.setVisibility(View.GONE);
            });
            add(body,disable,-1,-2,8);
        }
        add(body,button(Labels.get(R.string.nw_set_up_with_phone_qr_code),()->showPairing(editing),true),-1,-2,10);
        message(Labels.get(R.string.nw_you_can_also_enter_the_details_with));
        LinearLayout modes=horizontal();open(modes);modes.setPadding(dp(4),dp(6),dp(4),dp(6));
        HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);open(hs);
        for(Provider.Type type:Provider.Type.values()) {
            String label=type==Provider.Type.XTREAM?"Xtream Codes":type==Provider.Type.M3U_URL?Labels.get(R.string.nw_m3u_link):Labels.get(R.string.nw_m3u_file);
            TextView b=button(label,()->{if(type!=setupType){setupType=type;drawSetup(editing,"","","");}},false);
            if(type==setupType)b.setSelected(true);beside(modes,b,-2,-2);
        }
        hs.addView(modes);add(body,hs,-1,-2,18);
        if(setupType==Provider.Type.M3U_FILE) {
            add(body,button(Labels.get(R.string.nw_choose_m3u_file),()->{
                Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try {startActivityForResult(i,OPEN_M3U);}catch(Exception e){toast(Labels.get(R.string.nw_no_file_picker_installed));}
            },false),-1,-2,8);
            message(fileUri.isEmpty()?Labels.get(R.string.nw_no_file_selected_large_m3u_m3u8_and):Labels.get(R.string.nw_file_selected_large_playlists_may_take_a));
            address=null;user=null;pass=null;
        } else {
            add(body,text(setupType==Provider.Type.XTREAM?Labels.get(R.string.nw_server_address):Labels.get(R.string.nw_m3u_playlist_url),14,TEXT,true),-1,-2,6);
            address=field(setupType==Provider.Type.XTREAM?"https://server.example:443":"https://server.example/playlist.m3u",a,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
            add(body,address,-1,56,10);
            if(setupType==Provider.Type.M3U_URL){
                address.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
                address.setContentDescription(Labels.get(R.string.nw_m3u_playlist_url_hidden));
                final boolean[] reveal={false};
                final TextView[] toggle={null};
                toggle[0]=button(Labels.get(R.string.nw_show_m3u_link),()->{
                    reveal[0]=!reveal[0];
                    address.setTransformationMethod(reveal[0]?android.text.method.SingleLineTransformationMethod.getInstance():android.text.method.PasswordTransformationMethod.getInstance());
                    toggle[0].setText(reveal[0]?Labels.get(R.string.nw_hide_m3u_link):Labels.get(R.string.nw_show_m3u_link));
                    address.setContentDescription(reveal[0]?Labels.get(R.string.nw_m3u_playlist_url):Labels.get(R.string.nw_m3u_playlist_url_hidden));
                },false);
                add(body,toggle[0],-1,-2,8);
                add(body,button(Labels.get(R.string.nw_import_xtream_details_from_m3u_link),()->{
                    Network.XtreamLogin credentials=Network.xtreamFromM3u(address.getText().toString().trim());
                    if(credentials==null){toast(Labels.get(R.string.nw_no_xtream_credentials_found_in_this_link));return;}
                    hideKeyboard();setupType=Provider.Type.XTREAM;
                    drawSetup(editing,credentials.server,credentials.user,credentials.password);
                    toast(Labels.get(R.string.nw_details_imported_confirm_the_connection));
                },false),-1,-2,14);
            }
            if(setupType==Provider.Type.XTREAM) {
                add(body,text(Labels.get(R.string.nw_username),14,TEXT,true),-1,-2,6);
                user=field(Labels.get(R.string.nw_username),u,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);add(body,user,-1,56,14);
                add(body,text(Labels.get(R.string.nw_password),14,TEXT,true),-1,-2,6);
                pass=field(Labels.get(R.string.nw_password),p,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);add(body,pass,-1,56,14);
            } else {user=null;pass=null;}
        }
        message(Labels.get(R.string.nw_https_recommended_credentials_are_encrypted_on_this));
        add(body,button(Labels.get(R.string.nw_connect_and_load_content),()->{
            String adr=setupType==Provider.Type.M3U_FILE?fileUri:address.getText().toString().trim();
            String usr=user==null?"":user.getText().toString(),pwd=pass==null?"":pass.getText().toString();
            if(adr.isEmpty()||(setupType!=Provider.Type.M3U_FILE&&!Network.webUrl(adr))){toast(Labels.get(R.string.nw_enter_a_valid_address_or_select_a));return;}
            if(setupType==Provider.Type.XTREAM&&(usr.trim().isEmpty()||pwd.isEmpty())){toast(Labels.get(R.string.nw_enter_your_username_and_password));return;}
            if(setupType==Provider.Type.XTREAM&&(Uri.parse(adr).getQuery()!=null||Uri.parse(adr).getFragment()!=null)){toast(Labels.get(R.string.nw_enter_only_the_server_address_without_credentials));return;}
            Provider candidate=new Provider(setupType,adr,usr,pwd);
            hideKeyboard();
            if(provider!=null&&!sameProvider(provider,candidate)){
                new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_replace_provider)).setMessage(Labels.get(R.string.nw_replacing_this_account_deletes_its_recordings_timers))
                    .setPositiveButton(Labels.get(R.string.nw_replace),(d,w)->connect(candidate,adr)).setNegativeButton(Labels.get(R.string.nw_cancel),null).show();
            }else connect(candidate,adr);
        },true),-1,-2,12);
        if(provider!=null) {
            add(body,button(Labels.get(R.string.nw_refresh_content),()->load(provider,false),false),-1,-2,10);
            if(!items.isEmpty())message(catalogStatus());
            add(body,button(Labels.get(R.string.nw_back_to_app),()->{setup=false;render();},false),-1,-2,10);
            add(body,button(Labels.get(R.string.nw_remove_provider),()->new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_remove_provider_alt)).setMessage(Labels.get(R.string.nw_all_recordings_timers_credentials_catalog_entries_favorites)).setNegativeButton(Labels.get(R.string.nw_cancel),null).setPositiveButton(Labels.get(R.string.nw_remove),(d,w)->{provider=null;Recordings.purge(this,Store.slot(this));store.clearProvider();Network.allowHttp=false;customGuide="";CatalogCache removed=catalogCache;catalogCache=new CatalogCache(this);cacheWorker.execute(removed::clear);items.clear();catalog=new Content.Catalog();localSeries.clear();catalogTimestamp=0;cacheStatus="";resetNavigation();showSetup(false);}).show(),false),-1,-2,0);
        }
    }
    private void connect(Provider candidate,String adr){
                if(adr.toLowerCase(Locale.ROOT).startsWith("http://")) new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_unencrypted_connection)).setMessage(Labels.get(R.string.nw_this_provider_uses_http_credentials_and_streams)).setNegativeButton(Labels.get(R.string.nw_cancel),null).setPositiveButton(Labels.get(R.string.nw_connect),(d,w)->{load(candidate,true,true);}).show();
            else load(candidate,true);
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==Phone.PICK){if(result==RESULT_OK&&data!=null&&data.getData()!=null)Phone.read(this,data.getData());return;}
        if(Backup.result(this,request,result,data))return;
        if(request==OPEN_M3U&&result==RESULT_OK&&data!=null&&data.getData()!=null) {
            Uri uri=data.getData();
            try {getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            catch(SecurityException e){toast(Labels.get(R.string.nw_file_access_may_be_temporary));}
            fileUri=uri.toString();setupType=Provider.Type.M3U_FILE;drawSetup(provider!=null,"","","");
        }
    }
    void load(Provider candidate,boolean save) {
        load(candidate,save,Network.allowHttp && (provider==null||sameProvider(provider,candidate)));
    }
    private void load(Provider candidate,boolean save,boolean http) {
        cancelImport();final int request=++generation;loading=true;setup=false;detail=false;
        loadingScreen();
        Network.ImportSession session=new Network.ImportSession((phase,bytes,length)->{});
        session.http=http;
        importSession=session;
        importTask=worker.submit(()->{
            try {
                Content.Catalog result=candidate.load(this,session);session.check();
                if(result.items.isEmpty())throw new java.io.IOException(Labels.get(R.string.nw_the_playlist_contains_no_playable_entries));
                session.report(Labels.get(R.string.nw_sorting_and_preparing_content),0,-1);
                Prepared prepared=prepareItems(result,candidate);session.check();
                ui.post(()->{
                    if(request!=generation||isFinishing())return;
                    try{
                        if(sameProvider(provider,candidate)&&!items.isEmpty()&&catalog.warnings.isEmpty()&&!result.warnings.isEmpty()){
                            importSession=null;importTask=null;loading=false;setup=false;render();
                            new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_refresh_incomplete)).setMessage(Labels.get(R.string.nw_your_previous_catalog_has_been_kept)+String.join(" ",result.warnings)).setPositiveButton("OK",null).show();
                            return;
                        }
                        if(save){
                            boolean changed=provider!=null&&!sameProvider(provider,candidate);
                            store.saveProvider(candidate,changed);Preferences.http(this,http);
                            if(changed){CatalogCache old=catalogCache;catalogCache=new CatalogCache(this);cacheWorker.execute(old::clear);Recordings.purge(this,Store.slot(this));customGuide="";}
                        }
                        importSession=null;importTask=null;
                        candidate.cache=catalogCache;provider=candidate;catalog=result;items=prepared.items;localSeries.clear();localSeries.putAll(prepared.series);loading=false;setup=false;resetNavigation();
                        catalogTimestamp=System.currentTimeMillis();saveCatalog(candidate,result,catalogTimestamp);render();
                    }catch(Exception e){showSetup(provider!=null);toast(Labels.get(R.string.nw_could_not_securely_save_the_account));}
                });
            }catch(Exception e){ui.post(()->{if(request==generation&&!isFinishing()){
                importSession=null;importTask=null;loading=false;
                if(sameProvider(provider,candidate)&&!items.isEmpty()){
                    setup=false;render();
                    new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_catalog_still_available)).setMessage(Labels.get(R.string.nw_refresh_failed_your_previous_catalog_has_been)+Labels.error(e)).setPositiveButton(Labels.get(R.string.nw_try_again),(d,w)->load(candidate,save,http)).setNegativeButton(Labels.get(R.string.nw_close),null).show();
                    return;
                }
                setup=true;setupType=candidate.type;
                if(candidate.type==Provider.Type.M3U_FILE)fileUri=candidate.address;
                drawSetup(provider!=null,candidate.address,candidate.username,candidate.password);
                String msg=Labels.error(e);
                AlertDialog.Builder alert=new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_connection_failed)).setMessage(msg).setPositiveButton(Labels.get(R.string.nw_try_again),(d,w)->load(candidate,save,http)).setNegativeButton(Labels.get(R.string.nw_close),null);
                Network.XtreamLogin alternative=candidate.type==Provider.Type.M3U_URL?Network.xtreamFromM3u(candidate.address):null;
                if(alternative!=null)alert.setNeutralButton("Xtream Codes",(d,w)->{setupType=Provider.Type.XTREAM;drawSetup(provider!=null,alternative.server,alternative.user,alternative.password);});
                alert.show();
            }});}
        });
    }
    static final class Prepared {
        final List<Content> items=new ArrayList<>();
        final Map<String,List<Content>> series=new LinkedHashMap<>();
    }
    Prepared prepareItems(Content.Catalog result,Provider candidate) throws java.io.InterruptedIOException {
        Prepared ready=new Prepared();
        Map<String,Content> series=new LinkedHashMap<>();
        for(Content item:result.items) {
            if(Thread.currentThread().isInterrupted())throw new java.io.InterruptedIOException(Labels.get(R.string.nw_import_cancelled));
            if(item.kind==Content.Kind.EPISODE&&candidate.type!=Provider.Type.XTREAM) {
                String name=M3uParser.seriesName(item);
                String id="m3u:"+item.group+":"+name;
                ready.series.computeIfAbsent(id,k->new ArrayList<>()).add(item);
                if(!series.containsKey(id))series.put(id,new Content(Content.Kind.SERIES,id,name,item.group,item.image,"","","","","","",0,0));
            } else ready.items.add(item);
        }
        ready.items.addAll(series.values());
        for(List<Content> list:ready.series.values())list.sort(Comparator.comparingInt((Content i)->i.season).thenComparingInt(i->i.episode));
        return ready;
    }
    // ---------- Navigation state ----------
    String screenKey() {
        if(detail&&displayedDetail!=null)return "detail|"+displayedDetail.key()+"|"+selectedSeason;
        return "tab|"+tab+"|"+category+"|"+query;
    }
    void forgetScreen(String key) {
        scrollMemory.remove(key);
        Iterator<String> it=shownMemory.keySet().iterator();
        while(it.hasNext())if(it.next().startsWith(key+"#"))it.remove();
    }
    void rememberFocus() {
        if(root==null||screen==null)return;
        View f=menu==null?getCurrentFocus():menu.findFocus();
        if(f!=null&&f.getTag() instanceof String&&((String)f.getTag()).startsWith("f:"))focusMemory.put(screen,(String)f.getTag());
        if(scroll!=null)scrollMemory.put(screen,scroll.getScrollY());
    }
    void restoreFocus() {
        final String key=screen;final String tag=focusMemory.get(key);final Integer y=scrollMemory.get(key);
        body.setAlpha(0f);body.setTranslationY(dp(9));body.animate().alpha(1f).translationY(0).setDuration(230).start();
        root.post(()->{
            if(!key.equals(screen)||isFinishing())return;
            if(y!=null)scroll.scrollTo(0,y);
            View v=tag==null?null:root.findViewWithTag(tag);
            if(v==null||!v.isShown()||!v.requestFocus()){if(!body.requestFocus())root.requestFocus();}
        });
    }
    void select(String s) {
        generation++;tab=s;category="Alle";query="";detail=false;setup=false;
        String key=screenKey();focusMemory.remove(key);forgetScreen(key);render();
    }
    void switchCategory(String name,String focusTag) {
        category=name;String key=screenKey();forgetScreen(key);
        if(focusTag==null)focusMemory.remove(key);else focusMemory.put(key,focusTag);
        render();
    }
    void openCategory(String name,List<Content> list) {
        String first=list.isEmpty()?null:tag("cat:"+name,list.get(0));
        switchCategory(name,first);
    }
    void categoryDialog(List<String> groups) {
        new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_choose_category)).setItems(Labels.display(groups.toArray(new String[0])),(d,n)->switchCategory(groups.get(n),null)).show();
    }
    List<Content> kind(Content.Kind k) {List<Content> r=new ArrayList<>();for(Content i:items)if(i.kind==k)r.add(i);return r;}
    List<Content> favorites() {List<Content> r=new ArrayList<>();if(!store.hasFavorites())return r;for(Content i:items)if(store.favorite(i.key()))r.add(i);return r;}
    List<Content> progress() {
        List<Content> r=new ArrayList<>();if(!store.hasProgress())return r;
        for(Content i:items)if(store.position(i.key())>0||(i.kind==Content.Kind.SERIES&&store.seriesProgress(i.key())))r.add(i);
        for(List<Content> list:localSeries.values())for(Content i:list)if(store.position(i.key())>0)r.add(i);
        return r;
    }
    static Map<String,List<Content>> groupsOf(List<Content> list) {
        Map<String,List<Content>> g=new LinkedHashMap<>();
        for(Content i:list)g.computeIfAbsent(i.group,k->new ArrayList<>()).add(i);
        return g;
    }
    static String tag(String section,Content i) { return "f:"+section+":"+i.key(); }
    // ---------- Screens ----------
    void render() {
        if(chooseAfterLoad && provider!=null && !loading){
            if(profiles!=null)return;
            setup=false;detail=false;
            // Keep the previous user's home screen out of the loading transition.
            shell(false);
            if(intro==null)openStartupProfiles();
            return;
        }
        rememberFocus();
        detail=false;setup=false;shell(true);screen=screenKey();
        if(!catalog.warnings.isEmpty()){
            TextView w=text(String.join(" ",catalog.warnings),14,Ui.TEXT2,false);w.setBackground(Ui.round(this,PANEL,14));w.setPadding(dp(16),dp(12),dp(16),dp(12));add(body,w,-1,-2,16);
        }
        if(tab.equals("Aktuelles")) renderStart();
        else if(tab.equals("Live-TV")) renderLive();
        else if(tab.equals("Filme")) renderLibrary(Content.Kind.MOVIE);
        else if(tab.equals("Serien")) renderLibrary(Content.Kind.SERIES);
        else if(tab.equals("Favoriten")) renderFavorites();
        else if(tab.equals("Suche")) renderSearch();
        else {
            List<Content> list=progress();
            pageTitle(Labels.get(R.string.nw_continue_watching),list.size()+Labels.get(R.string.nw_titles));
            posterGrid(body,list,"progress");
        }
        restoreFocus();
    }
    private void fixturesRow(){
        LinearLayout panel=vertical();open(panel);add(body,panel,-1,-2,0);
        sectionTitle(panel,Labels.get(R.string.nw_sports_calendar),Labels.get(R.string.nw_today_tomorrow));
        add(panel,text(Labels.get(R.string.nw_loading_events),14,Ui.MUTED,false),-1,132,12);
        refreshFixtures=new Runnable(){
            String shown="";
            public void run(){
                Runnable again=this;
                fixtureScan=worker.submit(()->{
                    List<Fixtures> games=Fixtures.upcoming(java.time.ZonedDateTime.now(AppTime.zone()));
                    if(Thread.currentThread().isInterrupted())return;
                    runOnUiThread(()->{
                        if(refreshFixtures!=again)return;
                        games.sort(Comparator.comparingInt(f->(f.live?0:f.score.isEmpty()?2:4)+(favoriteTeam(f)?0:1)));
                        java.time.LocalDate today=java.time.LocalDate.now(AppTime.zone());
                        StringBuilder key=new StringBuilder(today.toString());
                        for(Fixtures f:games)key.append('/').append(f.id).append(f.clock()).append(f.score);
                        if(!shown.contentEquals(key)){
                            shown=key.toString();
                            View old=panel.findFocus();
                            Object tag=old==null?null:old.getTag();
                            panel.removeAllViews();
                            sectionTitle(panel,Labels.get(R.string.nw_sports_calendar),Labels.get(R.string.nw_today_tomorrow));
                            if(games.isEmpty()){
                                add(panel,text(Labels.get(R.string.nw_no_online_events_available),14,Ui.MUTED,false),-1,-2,14);
                            }else{
                                LinearLayout row=rowStrip(panel);
                                int width=Math.min(374,contentWidthDp()-32);
                                for(Fixtures game:games)addCard(row,fixtureCard(game,today),width);
                                lockEdges(row);
                                if(old!=null){
                                    View next=panel.findViewWithTag(tag);
                                    (next==null?row.getChildAt(0):next).requestFocus();
                                }
                            }
                        }
                        sportClock.postDelayed(again,60000);
                    });
                });
            }
        };
        refreshFixtures.run();
    }
    private LinearLayout fixtureCard(Fixtures f,java.time.LocalDate today){
        LinearLayout card=vertical();
        card.setTag("f:fixture:"+f.id);card.setFocusable(true);
        int accent=f.darts?0xffefb890:Ui.ACCENT;
        GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{f.darts?0xff392a24:0xff18332e,0xff141619,0xff111214});
        surface.setCornerRadius(dp(18));surface.setStroke(dp(1),0x24ffffff);
        card.setBackground(surface);card.setForeground(Ui.focusForeground(this,18));
        Ui.bindFocus(card,card,1.035f,2);
        card.setPadding(dp(15),dp(13),dp(15),dp(13));
        String league=(f.darts?"DARTS":Labels.get(R.string.nw_football))+(f.league.isEmpty()?"":"   /   "+f.league);
        TextView header=text((favoriteTeam(f)?"★  ":"")+league,12,accent,true);
        header.setSingleLine();header.setEllipsize(TextUtils.TruncateAt.END);
        add(card,header,-1,-2,10);
        LinearLayout line=horizontal(),teams=vertical();
        line.addView(teams,new LinearLayout.LayoutParams(0,-2,1));
        fixtureTeam(teams,f.home,f.homeBadge,f.away.isEmpty()?2:1);
        if(!f.away.isEmpty())fixtureTeam(teams,f.away,f.awayBadge,1);
        LinearLayout date=vertical();date.setGravity(Gravity.CENTER_HORIZONTAL);
        date.addView(text(f.score.isEmpty()?(f.day.equals(today)?Labels.get(R.string.nw_today):Labels.get(R.string.nw_tomorrow)):f.score,12,f.live?Ui.ACCENT:Ui.MUTED,true));
        date.addView(text(f.clock(),17,Ui.TEXT,true));
        line.addView(date,dp(f.score.isEmpty()?80:110),-2);
        card.addView(line);
        card.setOnClickListener(v->{
            String title=f.home+(f.away.isEmpty()?"":"  –  "+f.away);
            String timing=f.day.format(java.time.format.DateTimeFormatter.ofPattern("EEE, dd.MM.",Locale.getDefault()))
                +(f.kickoff==null?Labels.get(R.string.nw_time_pending):"   ·   "+f.clock()+Labels.get(R.string.nw_time_suffix));
            List<String> options=new ArrayList<>();
            options.add(Labels.get(R.string.nw_find_tv_coverage));
            options.add(teamOption(f.home));if(!f.away.isEmpty())options.add(teamOption(f.away));
            if(f.kickoff!=null&&f.kickoff.toInstant().toEpochMilli()>System.currentTimeMillis())options.add(Labels.get(R.string.nw_5_minutes_before_kickoff_remind_me));
            new AlertDialog.Builder(this).setTitle(title+"\n"+timing+" · "+f.source()+" "+f.score+(f.venue.isEmpty()?"":"\n"+f.venue))
                .setItems(options.toArray(new String[0]),(d,n)->{
                    if(n==0){broadcasts(f);return;}
                    if(options.get(n).startsWith("5 ")){Reminder.set(this,title,f.kickoff.toInstant().toEpochMilli());return;}
                    String key=Fixtures.teamKey(n==1?f.home:f.away);
                    store.p.edit().putBoolean(key,!store.p.getBoolean(key,false)).apply();render();
                }).setNegativeButton(Labels.get(R.string.nw_back),null).show();
        });
        return card;
    }
    private boolean favoriteTeam(Fixtures f){
        return store.p.getBoolean(Fixtures.teamKey(f.home),false)||store.p.getBoolean(Fixtures.teamKey(f.away),false);
    }
    private String teamOption(String team){return team+(store.p.getBoolean(Fixtures.teamKey(team),false)?Labels.get(R.string.nw_unfollow):Labels.get(R.string.nw_follow));}
    private void broadcasts(Fixtures f){
        Provider source=provider;String url=guideUrl();List<Content> channels=kind(Content.Kind.LIVE);
        toast(Labels.get(R.string.nw_searching_tv_guide));int request=generation;
        guideWorker.submit(()->{
            List<String> labels=new ArrayList<>();List<Runnable> actions=new ArrayList<>();
            try{
                Guide guide=source.schedule(url);
                if(guide!=null)for(Content c:channels){
                    if(locks.locked(c))continue;
                    for(Content.Program p:guide.list(c)){
                        if(p.end<=System.currentTimeMillis()||f.kickoff!=null&&Math.abs(p.start-f.kickoff.toInstant().toEpochMilli())>7200000)continue;
                        String title=p.title+" "+p.description;
                        if(!Fixtures.match(f.home,title)&&!Fixtures.match(f.away,title))continue;
                        labels.add(c.title+" · "+Guide.label(p.start,p.end,p.title));actions.add(()->programInfo(c,p,true));
                    }
                    if(actions.size()>=30)break;
                }
            }catch(Exception ignored){}
            ui.post(()->{
                if(request!=generation||isDestroyed())return;
                if(labels.isEmpty()){toast(Labels.get(R.string.nw_no_matching_broadcast_in_your_tv_guide));return;}
                new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_possible_broadcasts))
                    .setItems(labels.toArray(new String[0]),(d,i)->actions.get(i).run()).setNegativeButton(Labels.get(R.string.nw_close),null).show();
            });
        });
    }
    private void fixtureTeam(LinearLayout into,String name,String badge,int lines){
        LinearLayout row=horizontal();
        if(!badge.isEmpty()){
            ImageView image=new ImageView(this);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            row.addView(image,dp(24),dp(24));Art.load(image,badge,dp(24),dp(24));
        }
        TextView title=text(name,16,Ui.TEXT,true);title.setMaxLines(lines);
        title.setPadding(dp(badge.isEmpty()?0:9),0,dp(6),0);title.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(title,new LinearLayout.LayoutParams(0,-2,1));into.addView(row,-1,dp(34*lines));
    }
    private void sportRow(List<Content> live){
        Provider source=provider;
        String url=guideUrl();
        List<Content> channels=new ArrayList<>(live);
        LinearLayout holder=vertical();open(holder);add(body,holder,-1,-2,0);
        sectionTitle(holder,Labels.get(R.string.nw_on_tv_today),Labels.get(R.string.nw_loading_tv_guide));
        refreshSport=new Runnable(){
            String signature="";
            boolean filtered;
            @Override public void run(){
                Runnable again=this;
                sportScan=guideWorker.submit(()->{
                    if(!filtered){channels.removeIf(locks::locked);filtered=true;}
                    List<Sports> events=Sports.today(source,url,channels,System.currentTimeMillis());
                    if(Thread.currentThread().isInterrupted())return;
                    runOnUiThread(()->{
                        if(refreshSport!=again)return;
                        long now=System.currentTimeMillis();
                        StringBuilder stamp=new StringBuilder("today");
                        for(Sports event:events)stamp.append(event.key()).append(event.program.current(now));
                        if(!signature.contentEquals(stamp)){
                            signature=stamp.toString();
                            drawSports(holder,events,now,24);
                        }
                        sportClock.postDelayed(again,60000);
                    });
                });
            }
        };
        refreshSport.run();
    }
    private void drawSports(LinearLayout holder,List<Sports> events,long now,int limit){
        View focus=holder.findFocus();
        Object tag=focus==null?null:focus.getTag();
        holder.removeAllViews();
        sectionTitle(holder,Labels.get(R.string.nw_on_tv_today),events.isEmpty()?"":events.size()==1?Labels.get(R.string.nw_1_broadcast):events.size()+Labels.get(R.string.nw_broadcasts));
        if(events.isEmpty()){
            TextView empty=button(Labels.get(R.string.nw_no_sports_in_guide_check_source),this::guideSettings,false);
            empty.setTag("f:sport:empty");add(holder,empty,-2,-2,14);
        }else{
            LinearLayout row=rowStrip(holder);
            for(Sports event:events.subList(0,Math.min(limit,events.size()))){
                Content.Program p=event.program;
                boolean running=p.current(now);
                LinearLayout card=vertical();card.setFocusable(true);card.setTag("f:sport:"+event.key());
                card.setPadding(dp(16),dp(13),dp(16),dp(13));
                card.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{running?0xff183c34:0xff2a292e,Ui.SURFACE}));
                card.setForeground(Ui.focusForeground(this,15));
                ((GradientDrawable)card.getBackground()).setCornerRadius(dp(15));
                Ui.bindFocus(card,card,1.035f,2);
                String label=running?Labels.get(R.string.nw_now_until)+AppTime.clock(p.end):AppTime.clock(p.start)+Labels.get(R.string.nw_time_suffix);
                add(card,text(label,14,running?Ui.ACCENT:0xffedc499,true),-1,-2,7);
                TextView title=text(p.title,17,Ui.TEXT,true);
                title.setLines(2);title.setEllipsize(TextUtils.TruncateAt.END);add(card,title,-1,-2,6);
                TextView station=text(event.channel.title,14,Ui.TEXT2,false);
                station.setSingleLine();station.setEllipsize(TextUtils.TruncateAt.END);card.addView(station);
                card.setOnClickListener(v->{
                    if(p.end<=System.currentTimeMillis()){toast(Labels.get(R.string.nw_broadcast_ended));return;}
                    programInfo(event.channel,p,true);
                });
                addCard(row,card,Math.min(290,contentWidthDp()-36));
            }
            if(events.size()>limit){
                TextView more=button(Labels.get(R.string.nw_more_events),()->{
                    drawSports(holder,events,System.currentTimeMillis(),limit+24);
                    View next=holder.findViewWithTag("f:sport:"+events.get(limit).key());
                    if(next!=null)next.requestFocus();
                },false);
                more.setTag("f:sport:more");row.addView(more);
            }
            lockEdges(row);
        }
        if(focus!=null){
            View next=holder.findViewWithTag(tag);
            if(next!=null)next.requestFocus();else holder.requestFocus();
        }
    }
    void renderStart() {
        List<Content> movies=kind(Content.Kind.MOVIE),series=kind(Content.Kind.SERIES),live=kind(Content.Kind.LIVE);
        List<Content> prog=progress(),favs=favorites();
        Content featured=null;
        for(Content c:prog)if(c.kind==Content.Kind.MOVIE||c.kind==Content.Kind.SERIES){featured=c;break;}
        if(featured==null)featured=!movies.isEmpty()?movies.get(0):!series.isEmpty()?series.get(0):!live.isEmpty()?live.get(0):null;
        if(provider!=null){
            if(Preferences.row(this,0))fixturesRow();
            if(Preferences.row(this,1)&&!live.isEmpty())sportRow(live);
        }
        if(Preferences.row(this,2)&&featured!=null)hero(featured,prog.contains(featured));
        if(Preferences.row(this,3))wideRow(body,Labels.get(R.string.nw_continue_watching_alt),prog,()->select("Weiter ansehen"),"continue");
        List<Content> favLive=new ArrayList<>(),favOther=new ArrayList<>();
        for(Content c:favs)(c.kind==Content.Kind.LIVE?favLive:favOther).add(c);
        if(Preferences.row(this,4))wideRow(body,Labels.get(R.string.nw_favorite_channels),favLive,()->select("Favoriten"),"favlive");
        if(Preferences.row(this,4))posterRow(body,Labels.get(R.string.nw_favorites),favOther,()->select("Favoriten"),"fav");
        if(Preferences.row(this,5))posterRow(body,Labels.get(R.string.nw_movies),movies,()->select("Filme"),"movies");
        if(Preferences.row(this,6))posterRow(body,Labels.get(R.string.nw_series),series,()->select("Serien"),"series");
        if(featured==null)message(Labels.get(R.string.nw_no_content_available_yet));
        LinearLayout statusRow=horizontal();statusRow.setPadding(dp(6),dp(10),0,0);open(statusRow);
        cacheLabel=text(catalogStatus(),13,Ui.SUBTLE,false);
        statusRow.addView(cacheLabel,new LinearLayout.LayoutParams(0,-2,1));
        if(provider!=null){TextView u=button(Labels.get(R.string.nw_refresh),()->load(provider,false),false);u.setTag("f:start:refresh");statusRow.addView(u);}
        add(body,statusRow,-1,-2,0);
    }
    private int sortMode(String key){return getSharedPreferences("library",MODE_PRIVATE).getInt(key,0);}
    private TextView sortButton(boolean live){
        String key=live?"channels":"movies";
        String[] options=live?LibraryOrder.LIVE:LibraryOrder.MODES;
        TextView sort=button(Labels.get(R.string.nw_sort),()->new AlertDialog.Builder(this)
            .setTitle(live?Labels.get(R.string.nw_live_categories):Labels.get(R.string.nw_sort_movies))
            .setSingleChoiceItems(Labels.display(options),sortMode(key),(dialog,index)->{
                dialog.dismiss();
                getSharedPreferences("library",MODE_PRIVATE).edit().putInt(key,index).apply();
                category="Alle";render();
            }).setNegativeButton(Labels.get(R.string.nw_cancel),null).show(),false);
        sort.setTag("f:sort:"+key);
        return sort;
    }
    void renderLive() {
        List<Content> live=kind(Content.Kind.LIVE);
        Map<String,List<Content>> groups=groupsOf(live);
        List<String> categories=LibraryOrder.categories(groups,sortMode("channels"));
        List<String> choices=new ArrayList<>(categories);choices.add(0,"Alle");
        List<Content> shownList=category.equals("Alle")?live:groups.getOrDefault(category,Collections.emptyList());
        TextView picker=button(Labels.get(R.string.nw_categories),()->new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_live_tv_categories))
            .setSingleChoiceItems(Labels.display(choices.toArray(new String[0])),choices.indexOf(category),(d,n)->{
                d.dismiss();switchCategory(choices.get(n),null);
            }).setNeutralButton(Labels.get(R.string.nw_sort),(d,w)->sortButton(true).performClick())
            .setNegativeButton(Labels.get(R.string.nw_close),null).show(),true);
        picker.setTag("f:live:categories");
        pageTitle("Live TV",shownList.size()+Labels.get(R.string.nw_channels)+Labels.display(category),picker);
        timeline=new Timeline(this);
        stage.column.addView(timeline.ruler,0,new LinearLayout.LayoutParams(-1,dp(32)));
        stage.column.addView(timeline.summary,0,new LinearLayout.LayoutParams(-1,dp(25)));
        View header=body.getChildAt(body.getChildCount()-1);
        body.removeView(header);
        root.addView(header,root.getChildCount()-1);
        if(!shownList.isEmpty())focusMemory.putIfAbsent(screen,tag("live",shownList.get(0)));
        guideList(body,shownList,"live");
    }
    void renderLibrary(Content.Kind k) {
        List<Content> source=kind(k);
        if(k!=Content.Kind.MOVIE){drawLibrary(k,groupsOf(source),source);return;}
        LinearLayout target=body;
        Intro loadingBar=new Intro(this,false);
        add(body,loadingBar,-1,52,6);
        int mode=sortMode("movies");
        worker.execute(()->{
            LibraryOrder.sort(source,mode);
            Map<String,List<Content>> groups=LibraryOrder.shelves(source,mode);
            groupsOf(source).forEach((name,entries)->groups.put(groups.containsKey(name)?name+Labels.get(R.string.nw_provider):name,entries));
            ui.post(()->{
                if(body!=target || isDestroyed() || isFinishing())return;
                target.removeView(loadingBar);
                drawLibrary(k,groups,source);
                restoreFocus();
            });
        });
    }
    private void drawLibrary(Content.Kind k,Map<String,List<Content>> groups,List<Content> source){
        List<String> names=new ArrayList<>();names.add("Alle");names.addAll(groups.keySet());
        if(category.equals("Alle")) {
            TextView cats=button(Labels.get(R.string.nw_categories),()->categoryDialog(names),false);cats.setTag("f:lib:cats");
            if(k==Content.Kind.MOVIE)pageTitle(Labels.display(tab),source.size()+Labels.get(R.string.nw_titles_alt)+Labels.display(LibraryOrder.MODES[sortMode("movies")]),cats,sortButton(false));
            else pageTitle(Labels.display(tab),source.size()+Labels.get(R.string.nw_titles),cats);
            List<Content> cont=new ArrayList<>();
            for(Content c:progress())if(c.kind==k||(k==Content.Kind.SERIES&&c.kind==Content.Kind.EPISODE))cont.add(c);
            if(k!=Content.Kind.MOVIE)wideRow(body,Labels.get(R.string.nw_continue_watching_alt),cont,()->select("Weiter ansehen"),"continue");
            if(groups.isEmpty()){message(Labels.get(R.string.nw_no_content_available));return;}
            if(k==Content.Kind.MOVIE && sortMode("movies")<=1 && source.stream().noneMatch(c->c.added>0)){
                TextView hint=button(Labels.get(R.string.nw_no_dates_supplied_refresh_catalog),()->load(provider,false),false);
                add(body,hint,-2,-2,14);
            }
            List<String> rows=new ArrayList<>(groups.keySet());
            if(k==Content.Kind.MOVIE){
                for(String label:new ArrayList<>(rows)){
                    if(!Arrays.asList(LibraryOrder.NEW,LibraryOrder.TOP,LibraryOrder.RATED,"Titel A–Z","Titel Z–A","Bewertung").contains(label))break;
                    List<Content> shelf=groups.get(label);
                    posterRow(body,label,shelf,()->openCategory(label,shelf),"row:"+label);
                    rows.remove(label);
                }
                wideRow(body,Labels.get(R.string.nw_continue_watching_alt),cont,()->select("Weiter ansehen"),"continue");
            }
            incremental(body,rows.size(),CATEGORY_STEP,"rows",(holder,from,to)->{
                for(int n=from;n<to;n++){String name=rows.get(n);List<Content> list=groups.get(name);posterRow(holder,name,list,()->openCategory(name,list),"row:"+name);}
            });
        } else {
            TextView back=button(Labels.get(R.string.nw_all_categories),()->switchCategory("Alle",null),false);back.setTag("f:lib:back");
            TextView cats=button(Labels.get(R.string.nw_switch_category),()->categoryDialog(names),false);cats.setTag("f:lib:cats");
            List<Content> list=groups.containsKey(category)?groups.get(category):new ArrayList<>();
            if(k==Content.Kind.MOVIE)pageTitle(Labels.display(category),list.size()+Labels.get(R.string.nw_titles),back,cats,sortButton(false));
            else pageTitle(Labels.display(category),list.size()+Labels.get(R.string.nw_titles),back,cats);
            if(list.size()>80)recyclingGrid(list,"cat:"+category);
            else posterGrid(body,list,"cat:"+category);
        }
    }
    void renderFavorites() {
        List<Content> favs=favorites(),favLive=new ArrayList<>(),favOther=new ArrayList<>();
        for(Content c:favs)(c.kind==Content.Kind.LIVE?favLive:favOther).add(c);
        pageTitle(Labels.get(R.string.nw_favorites),favs.size()+Labels.get(R.string.nw_items));
        if(favs.isEmpty()){message(Labels.get(R.string.nw_no_favorites_yet_open_a_title_and));return;}
        if(!favLive.isEmpty()){sectionTitle(body,Labels.get(R.string.nw_favorite_channels),favLive.size()+Labels.get(R.string.nw_channels_alt));guideList(body,favLive,"favlive");}
        if(!favOther.isEmpty()){sectionTitle(body,Labels.get(R.string.nw_movies_series),favOther.size()+Labels.get(R.string.nw_titles));posterGrid(body,favOther,"fav");}
    }
    void renderSearch() {
        pageTitle(Labels.get(R.string.nw_search),Labels.get(R.string.nw_search_channels_movies_series_and_the_tv));
        LinearLayout line=horizontal();open(line);line.setPadding(dp(6),0,dp(6),0);
        EditText e=field(Labels.get(R.string.nw_title_or_category),query,InputType.TYPE_CLASS_TEXT);e.setTag("f:search:field");
        line.addView(e,new LinearLayout.LayoutParams(0,dp(52),1));
        Runnable run=()->{query=e.getText().toString().trim();hideKeyboard();String key=screenKey();forgetScreen(key);focusMemory.put(key,"f:search:go");render();};
        TextView go=button(Labels.get(R.string.nw_search_alt),run,true);go.setTag("f:search:go");
        LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-2,-2);gp.leftMargin=dp(12);line.addView(go,gp);
        add(body,line,-1,-2,18);
        e.setOnEditorActionListener((v,a,event)->{run.run();return true;});
        if(query.isEmpty()){message(Labels.get(R.string.nw_enter_a_search_term));return;}
        List<Content> live=new ArrayList<>(),other=new ArrayList<>();
        for(Content i:items)if(i.matches(query))(i.kind==Content.Kind.LIVE?live:other).add(i);
        if(provider!=null)searchGuide(query);
        if(live.isEmpty()&&other.isEmpty()){message(Labels.get(R.string.nw_no_matching_catalog_entries));return;}
        if(!other.isEmpty()){sectionTitle(body,Labels.get(R.string.nw_movies_series),other.size()+Labels.get(R.string.nw_matches));posterGrid(body,other,"search");}
        if(!live.isEmpty()){sectionTitle(body,Labels.get(R.string.nw_channels_alt_alt),live.size()+Labels.get(R.string.nw_matches));guideList(body,live,"searchlive");}
    }
    private void searchGuide(String search){
        LinearLayout results=vertical();body.addView(results);
        List<Content> live=kind(Content.Kind.LIVE);
        Provider current=provider;String url=guideUrl();
        guideWorker.submit(()->{
            try{
                Guide guide=current.schedule(url);if(guide==null)return;
                List<Content> channels=new ArrayList<>();List<Content.Program> found=new ArrayList<>();
                String needle=search.toLowerCase(Locale.ROOT);
                outer:for(Content channel:live){
                    if(Thread.currentThread().isInterrupted())return;
                    for(Content.Program p:guide.list(channel))if(p.end>System.currentTimeMillis()&&p.title.toLowerCase(Locale.ROOT).contains(needle)){
                        channels.add(channel);found.add(p);if(found.size()>=20)break outer;
                    }
                }
                ui.post(()->{
                    if(!results.isAttachedToWindow()||found.isEmpty())return;
                    sectionTitle(results,Labels.get(R.string.nw_in_the_tv_guide),Labels.get(R.string.nw_up_to_20_results));
                    for(int i=0;i<found.size();i++){
                        Content c=channels.get(i);Content.Program p=found.get(i);
                        add(results,button(AppTime.clock(p.start)+"   "+p.title+"   ·   "+c.title,()->programInfo(c,p,true),false),-1,-2,8);
                    }
                });
            }catch(Exception unavailable){/* Catalog search is independent of EPG availability. */}
        });
    }
    // ---------- Sections ----------
    void pageTitle(String title,String sub,View... actions) {
        LinearLayout line=horizontal();open(line);line.setPadding(dp(6),dp(4),dp(6),dp(4));
        LinearLayout words=vertical();
        TextView t=text(title,tv?30:26,TEXT,true);t.setMaxLines(1);t.setEllipsize(TextUtils.TruncateAt.END);words.addView(t);
        if(!sub.isEmpty()){
            TextView subtitle=text(sub,14,Ui.TEXT2,false);subtitle.setMaxLines(1);
            subtitle.setEllipsize(TextUtils.TruncateAt.END);words.addView(subtitle);
        }
        line.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        if(!title.equals("Live TV") && actions.length>0 && getResources().getConfiguration().screenWidthDp<960){
            add(body,line,-1,-2,6);line=rowStrip(body);
        }
        for(View a:actions){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.leftMargin=dp(12);line.addView(a,p);}
        if(line.getParent()==null)add(body,line,-1,-2,14);
    }
    void sectionTitle(LinearLayout into,String title,String count) {
        LinearLayout line=horizontal();line.setPadding(dp(6),0,dp(6),0);
        TextView t=text(title,tv?21:19,0xffdedede,true);t.setMaxLines(1);t.setEllipsize(TextUtils.TruncateAt.END);
        line.addView(t,new LinearLayout.LayoutParams(0,-2,1));
        if(!count.isEmpty())line.addView(text(count,13,Ui.SUBTLE,false));
        add(into,line,-1,-2,2);
    }
    LinearLayout rowStrip(LinearLayout into) {
        HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);open(hs);hs.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout r=horizontal();r.setGravity(Gravity.TOP);open(r);r.setPadding(dp(6),dp(12),dp(6),dp(12));
        hs.addView(r);add(into,hs,-1,-2,16);return r;
    }
    void addCard(LinearLayout r,View card,int width) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(dp(width),-2);p.rightMargin=dp(18);r.addView(card,p);
    }
    // Stop focus from jumping into another row at the beginning/end of a horizontal strip.
    void lockEdges(LinearLayout r) {
        int n=r.getChildCount();if(n==0)return;
        View first=r.getChildAt(0),last=r.getChildAt(n-1);
        if(first.getId()==View.NO_ID)first.setId(View.generateViewId());
        if(last.getId()==View.NO_ID)last.setId(View.generateViewId());
        first.setNextFocusLeftId(first.getId());last.setNextFocusRightId(last.getId());
    }
    void posterRow(LinearLayout into,String title,List<Content> list,Runnable all,String section) {
        if(list.isEmpty())return;
        sectionTitle(into,Labels.display(title),list.size()>ROW_LIMIT?list.size()+Labels.get(R.string.nw_titles):"");
        LinearLayout r=rowStrip(into);
        for(int n=0;n<Math.min(ROW_LIMIT,list.size());n++)addCard(r,posterCard(list.get(n),section),posterW());
        if(all!=null)addCard(r,moreCard(all,section,posterW(),posterH()),posterW());
        lockEdges(r);
    }
    void wideRow(LinearLayout into,String title,List<Content> list,Runnable all,String section) {
        if(list.isEmpty())return;
        sectionTitle(into,Labels.display(title),"");
        LinearLayout r=rowStrip(into);
        for(int n=0;n<Math.min(ROW_LIMIT,list.size());n++)addCard(r,wideCard(list.get(n),section),wideW());
        if(all!=null&&list.size()>ROW_LIMIT)addCard(r,moreCard(all,section,wideW(),wideH()),wideW());
        lockEdges(r);
    }
    // Prefetch one page near the bottom, leaving focus on the current poster.
    void incremental(LinearLayout into,int total,int step,String section,Builder builder) {
        LinearLayout holder=vertical();open(holder);add(into,holder,-1,-2,0);
        final String memory=screen+"#"+section;
        final ScrollView viewport=scroll;
        final int[] count={0};
        Runnable grow=()->{
            int from=count[0],to=Math.min(total,from+step);
            builder.build(holder,from,to);count[0]=to;shownMemory.put(memory,to);
        };
        int target=Math.min(total,Math.max(step,shownMemory.getOrDefault(memory,0)));
        while(count[0]<target)grow.run();
        if(count[0]>=total)return;
        class Prefetch implements Runnable {
            boolean queued;
            public void onScrollChanged(){
                if(!queued && count[0]<total){queued=true;holder.post(this);}
            }
            public void run(){
                queued=false;
                if(!holder.isAttachedToWindow() || viewport!=scroll || holder.getHeight()==0 || count[0]>=total)return;
                android.graphics.Rect bounds=new android.graphics.Rect();
                holder.getDrawingRect(bounds);
                viewport.offsetDescendantRectToMyCoords(holder,bounds);
                if(bounds.bottom<=viewport.getScrollY()+viewport.getHeight()+Math.max(dp(160),viewport.getHeight()/2))
                    grow.run();
            }
        }
        Prefetch fetch=new Prefetch();
        holder.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->fetch.onScrollChanged());
        pageChecks.add(fetch::onScrollChanged);
        viewport.setOnScrollChangeListener((v,x,y,oldX,oldY)->{
            if(viewport==scroll)for(Runnable check:pageChecks)check.run();
        });
        holder.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){fetch.onScrollChanged();}
            public void onViewDetachedFromWindow(View v){
                v.removeCallbacks(fetch);
            }
        });
    }
    private void recyclingGrid(List<Content> items,String section){
        RecyclerView grid=new RecyclerView(this);
        int width=posterW(),height=posterH();
        int columns=Math.max(2,contentWidthDp()/(width+20));
        grid.setLayoutManager(new GridLayoutManager(this,columns));
        grid.setHasFixedSize(true);grid.setItemAnimator(null);
        grid.setPadding(dp(6),dp(8),dp(6),dp(12));grid.setClipToPadding(false);
        class Cell extends RecyclerView.ViewHolder {
            final LinearLayout card;
            final FrameLayout frame;
            final ImageView cover=new ImageView(MainActivity.this);
            final TextView label=cardTitle("",2),sub=cardSub(""),rating=text("",12,TEXT,true);
            Cell(){
                super(vertical());card=(LinearLayout)itemView;
                card.setFocusable(true);card.setGravity(Gravity.CENTER_HORIZONTAL);open(card);
                card.setPadding(0,dp(12),0,dp(12));
                frame=artFrame(PANEL2,12);cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
                frame.addView(cover,-1,-1);rating.setBackground(Ui.round(MainActivity.this,Ui.BADGE,8));
                rating.setPadding(dp(6),dp(3),dp(6),dp(3));
                frame.addView(rating,new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END));
                card.addView(frame,dp(width),dp(height));label.setLines(2);card.addView(label,dp(width),-2);card.addView(sub,dp(width),-2);
                Ui.bindFocus(card,frame,1.055f,dp(4));
            }
            void bind(Content item){
                card.setTag(tag(section,item));card.setOnClickListener(v->showDetail(item));
                label.setText(item.title);sub.setText(item.group);rating.setText(ratingLabel(item.rating));
                rating.setVisibility(rating.length()==0?View.GONE:View.VISIBLE);
                if(frame.getChildCount()>2)frame.removeViews(2,frame.getChildCount()-2);
                progressOverlay(frame,item);
                cover.animate().cancel();cover.setAlpha(1f);Art.load(cover,item.image,dp(width),dp(height));
            }
        }
        grid.setAdapter(new RecyclerView.Adapter<Cell>(){
            public int getItemCount(){return items.size();}
            public Cell onCreateViewHolder(ViewGroup parent,int type){return new Cell();}
            public void onBindViewHolder(Cell holder,int index){holder.bind(items.get(index));}
        });
        String previous=focusMemory.get(screen);
        if(previous!=null&&previous.startsWith("f:"+section+":"))for(int i=0;i<items.size();i++){
            if(previous.equals(tag(section,items.get(i)))){grid.scrollToPosition(i);break;}
        }
        add(body,grid,-1,Math.max(240,getResources().getConfiguration().screenHeightDp-125),0);
    }
    void posterGrid(LinearLayout into,List<Content> list,String section) {
        if(list.isEmpty()){message(into,Labels.get(R.string.nw_no_matching_content));return;}
        int gap=18,w=posterW();
        int cols=Math.max(2,(contentWidthDp()+gap)/(w+gap));
        incremental(into,list.size(),cols*GRID_ROWS_STEP,section,(holder,from,to)->{
            for(int n=from;n<to;){
                LinearLayout r=horizontal();r.setGravity(Gravity.TOP);open(r);r.setPadding(dp(6),dp(12),0,dp(10));
                for(int c=0;c<cols&&n<to;c++,n++)addCard(r,posterCard(list.get(n),section),w);
                holder.addView(r,new LinearLayout.LayoutParams(-1,-2));
            }
        });
    }
    void guideList(LinearLayout into,List<Content> list,String section) {
        if(list.isEmpty()){message(into,Labels.get(R.string.nw_no_channels_available));return;}
        incremental(into,list.size(),LIST_STEP,section,(holder,from,to)->{
            for(int n=from;n<to;n++)guideRow(holder,list.get(n),section);
        });
    }
    // ---------- Cards ----------
    static String kindLabel(Content i) {
        return i.kind==Content.Kind.LIVE?"LIVE":i.kind==Content.Kind.SERIES?Labels.get(R.string.nw_series_alt):i.kind==Content.Kind.EPISODE?Labels.get(R.string.nw_episode):Labels.get(R.string.nw_movie);
    }
    static String ratingLabel(String raw) {
        String s=raw==null?"":raw.trim().replace(',','.');
        if(s.isEmpty())return "";
        try{double r=Double.parseDouble(s);return r>0&&r<=10?String.format(Locale.US,"%.1f",r):"";}
        catch(NumberFormatException e){return s.length()<=4?s:"";}
    }
    String remainingLabel(Content i) {
        long pos=store.position(i.key()),dur=store.duration(i.key());
        if(pos>0&&dur>pos)return Labels.get(R.string.nw_remaining)+Math.max(1,(dur-pos)/60000)+Labels.get(R.string.nw_min);
        return i.kind==Content.Kind.SERIES?Labels.get(R.string.nw_continue_watching_alt):Labels.get(R.string.nw_resume);
    }
    static String joinMeta(String... parts) {
        StringBuilder b=new StringBuilder();
        for(String p:parts)if(p!=null&&!p.trim().isEmpty()){if(b.length()>0)b.append("  ·  ");b.append(p.trim());}
        return b.toString();
    }
    LinearLayout cardShell(String tag,Runnable click) {
        LinearLayout card=vertical();open(card);card.setFocusable(true);card.setClickable(true);
        card.setTag(tag);card.setOnClickListener(v->click.run());return card;
    }
    FrameLayout artFrame(int fill,float radius) {
        FrameLayout f=new FrameLayout(this);f.setBackground(Ui.round(this,fill,radius));f.setClipToOutline(true);
        f.setDuplicateParentStateEnabled(true);f.setForeground(Ui.focusForeground(this,radius));return f;
    }
    TextView cardTitle(String s,int lines) {
        TextView t=text(s,tv?15:14,TEXT,true);t.setTextColor(Ui.textStates(Ui.TEXT2,TEXT,TEXT));t.setDuplicateParentStateEnabled(true);
        t.setMaxLines(lines);t.setEllipsize(TextUtils.TruncateAt.END);return t;
    }
    TextView cardSub(String s) {
        TextView t=text(s.toUpperCase(Locale.getDefault()),11,MUTED,false);t.setMaxLines(1);t.setEllipsize(TextUtils.TruncateAt.END);t.setLetterSpacing(0.04f);return t;
    }
    TextView placeholder(String s) {
        TextView t=text(s,13,Ui.SUBTLE,true);t.setGravity(Gravity.CENTER);return t;
    }
    void progressOverlay(FrameLayout frame,Content i) {
        long pos=store.position(i.key()),dur=store.duration(i.key());
        if(pos<=0||dur<=0)return;
        int pct=(int)Math.max(2,Math.min(100,pos*100/dur));
        LinearLayout bar=horizontal();bar.setBackground(Ui.round(this,0x66ffffff,2));bar.setClipToOutline(true);
        View fill=new View(this);fill.setBackground(Ui.round(this,ACCENT,2));bar.addView(fill,new LinearLayout.LayoutParams(0,-1,pct));
        if(pct<100)bar.addView(new View(this),new LinearLayout.LayoutParams(0,-1,100-pct));
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-1,dp(4),Gravity.BOTTOM);p.leftMargin=dp(10);p.rightMargin=dp(10);p.bottomMargin=dp(10);
        frame.addView(bar,p);
    }
    View posterCard(Content i,String section) {
        int w=posterW(),h=posterH();
        LinearLayout card=cardShell(tag(section,i),()->showDetail(i));
        FrameLayout frame=artFrame(PANEL2,12);
        frame.addView(placeholder(kindLabel(i)),new FrameLayout.LayoutParams(-1,-1));
        ImageView art=new ImageView(this);
        if(i.kind==Content.Kind.LIVE){art.setScaleType(ImageView.ScaleType.FIT_CENTER);art.setPadding(dp(16),dp(16),dp(16),dp(16));}
        else art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(art,new FrameLayout.LayoutParams(-1,-1));Art.load(art,i.image,dp(w),dp(h));
        String rating=ratingLabel(i.rating);
        if(!rating.isEmpty()){
            TextView b=text(rating,12,TEXT,true);b.setBackground(Ui.round(this,Ui.BADGE,8));b.setPadding(dp(7),dp(2),dp(7),dp(2));
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.END);p.topMargin=dp(7);p.rightMargin=dp(7);frame.addView(b,p);
        }
        progressOverlay(frame,i);
        card.addView(frame,new LinearLayout.LayoutParams(dp(w),dp(h)));
        TextView title=cardTitle(i.title,2);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(10);card.addView(title,tp);
        card.addView(cardSub(i.group),new LinearLayout.LayoutParams(-1,-2));
        Ui.bindFocus(card,frame,1.08f,dp(8));
        card.setContentDescription(i.title+", "+i.group);
        return card;
    }
    View wideCard(Content i,String section) {
        int w=wideW(),h=wideH();
        LinearLayout card=cardShell(tag(section,i),()->showDetail(i));
        FrameLayout frame;
        if(i.kind==Content.Kind.LIVE){
            frame=artFrame(Ui.LOGO_TILE,14);
            frame.addView(placeholder("TV"),new FrameLayout.LayoutParams(-1,-1));
            ImageView logo=new ImageView(this);logo.setScaleType(ImageView.ScaleType.FIT_CENTER);logo.setPadding(dp(36),dp(24),dp(36),dp(24));
            frame.addView(logo,new FrameLayout.LayoutParams(-1,-1));Art.load(logo,i.image,dp(w),dp(h));
        } else {
            frame=artFrame(PANEL2,14);
            LinearLayout inner=horizontal();inner.setGravity(Gravity.TOP);
            FrameLayout thumb=new FrameLayout(this);thumb.setBackgroundColor(Ui.SURFACE3);
            thumb.addView(placeholder(kindLabel(i)),new FrameLayout.LayoutParams(-1,-1));
            ImageView art=new ImageView(this);art.setScaleType(ImageView.ScaleType.CENTER_CROP);thumb.addView(art,new FrameLayout.LayoutParams(-1,-1));
            Art.load(art,i.image,dp(posterW()),dp(posterH()));
            inner.addView(thumb,new LinearLayout.LayoutParams(dp(h*2/3),-1));
            LinearLayout info=vertical();info.setPadding(dp(14),dp(14),dp(12),dp(22));
            String label=i.kind==Content.Kind.EPISODE&&i.episode>0?"S"+i.season+" · E"+i.episode:kindLabel(i);
            TextView k=text(label,12,ACCENT,true);k.setLetterSpacing(0.06f);info.addView(k);
            TextView remain=text(remainingLabel(i),tv?16:15,TEXT,true);remain.setPadding(0,dp(6),0,0);remain.setMaxLines(2);info.addView(remain);
            TextView play=text("▶",15,Ui.TEXT2,true);play.setPadding(0,dp(8),0,0);info.addView(play);
            inner.addView(info,new LinearLayout.LayoutParams(0,-1,1));
            frame.addView(inner,new FrameLayout.LayoutParams(-1,-1));
            progressOverlay(frame,i);
        }
        card.addView(frame,new LinearLayout.LayoutParams(dp(w),dp(h)));
        TextView title=cardTitle(i.title,1);LinearLayout.LayoutParams tp=new LinearLayout.LayoutParams(-1,-2);tp.topMargin=dp(10);card.addView(title,tp);
        card.addView(cardSub(i.group),new LinearLayout.LayoutParams(-1,-2));
        Ui.bindFocus(card,frame,1.06f,dp(8));
        if(i.kind==Content.Kind.LIVE)stage.bind(card,i);
        card.setContentDescription(i.title+", "+i.group);
        return card;
    }
    View moreCard(Runnable all,String section,int w,int h) {
        LinearLayout card=cardShell("f:more:"+section,all);
        FrameLayout frame=artFrame(PANEL,12);
        TextView t=text(Labels.get(R.string.nw_show_all),15,TEXT,true);t.setGravity(Gravity.CENTER);
        frame.addView(t,new FrameLayout.LayoutParams(-1,-1));
        card.addView(frame,new LinearLayout.LayoutParams(dp(w),dp(h)));
        Ui.bindFocus(card,frame,1.08f,dp(8));
        card.setContentDescription(Labels.get(R.string.nw_show_all_alt));
        return card;
    }
    private void watchPrograms(View row,Content item,java.util.function.BiConsumer<List<Content.Program>,String> display){
        Provider source=provider;String url=guideUrl();
        row.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            volatile boolean detached;
            boolean pending;
            final Runnable refresh=()->{pending=false;check();};
            final ViewTreeObserver.OnScrollChangedListener scrollListener=this::check;
            final ViewTreeObserver.OnGlobalLayoutListener layoutListener=this::check;
            public void onViewAttachedToWindow(View v){
                detached=false;
                v.getViewTreeObserver().addOnScrollChangedListener(scrollListener);
                v.getViewTreeObserver().addOnGlobalLayoutListener(layoutListener);
                v.post(this::check);
            }
            boolean visible(){return row.isAttachedToWindow() && row.isShown() && row.getGlobalVisibleRect(new android.graphics.Rect());}
            void check(){
                if(pending || !visible())return;
                pending=true;
                row.postDelayed(()->{
                    if(!visible() || isDestroyed()){pending=false;return;}
                    if(source==null || source.type!=Provider.Type.XTREAM && url.isEmpty()){
                        display.accept(Collections.emptyList(),Labels.get(R.string.nw_no_epg_source_open_guide));return;
                    }
                    guideWorker.execute(()->{
                        if(detached)return;
                        List<Content.Program> programs=new ArrayList<>();
                        String empty=Labels.get(R.string.nw_no_listings_record);
                        try{programs.addAll(source.programs(item,url));}
                        catch(Exception e){empty=Labels.get(R.string.nw_guide_unavailable);}
                        String hint=empty;
                        ui.post(()->{
                            if(!row.isAttachedToWindow())return;
                            display.accept(programs,hint);
                            row.postDelayed(refresh,30000);
                        });
                    });
                },45);
            }
            public void onViewDetachedFromWindow(View v){
                detached=true;
                if(v.getViewTreeObserver().isAlive()){
                    v.getViewTreeObserver().removeOnScrollChangedListener(scrollListener);
                    v.getViewTreeObserver().removeOnGlobalLayoutListener(layoutListener);
                }
                v.removeCallbacks(refresh);pending=false;
            }
        });
    }
    void guideRow(LinearLayout into,Content i,String section) {
        if(section.equals("live")){
            Timeline.Row row=timeline.new Row(i,locks.locked(i),store.favorite(i.key()));
            row.setTag(tag(section,i));stage.bind(row,i);
            watchPrograms(row,i,row.strip::setPrograms);
            add(into,row,-1,62,7);
            return;
        }
        LinearLayout r=horizontal();r.setTag(tag(section,i));r.setFocusable(true);r.setClickable(true);
        r.setBackground(Ui.row(this,16));r.setPadding(dp(8),dp(8),dp(18),dp(8));
        FrameLayout logo=new FrameLayout(this);logo.setBackground(Ui.round(this,Ui.LOGO_TILE,11));logo.setClipToOutline(true);
        logo.addView(placeholder("TV"),new FrameLayout.LayoutParams(-1,-1));
        ImageView im=new ImageView(this);im.setScaleType(ImageView.ScaleType.FIT_CENTER);im.setPadding(dp(12),dp(7),dp(12),dp(7));
        logo.addView(im,new FrameLayout.LayoutParams(-1,-1));Art.load(im,i.image,dp(128),dp(72));
        r.addView(logo,new LinearLayout.LayoutParams(dp(tv?92:68),dp(tv?60:50)));
        LinearLayout words=vertical();words.setPadding(dp(18),0,dp(10),0);
        TextView name=text((locks.locked(i)?"🔒  ":"")+i.title,tv?17:16,TEXT,true);name.setMaxLines(1);name.setEllipsize(TextUtils.TruncateAt.END);words.addView(name);
        TextView group=text(i.group,13,MUTED,false);group.setMaxLines(1);group.setEllipsize(TextUtils.TruncateAt.END);words.addView(group);
        if(i.kind==Content.Kind.LIVE){
            TextView epg=new TextView(this);
            watchPrograms(r,i,(programs,hint)->{
                String label=Guide.summary(programs,System.currentTimeMillis());
                epg.setText(label.isEmpty()?hint:label);
            });
            epg.setText(Labels.get(R.string.nw_loading_guide));epg.setTextSize(tv?14:13);
            epg.setTextColor(ACCENT);epg.setMaxLines(2);epg.setEllipsize(TextUtils.TruncateAt.END);
            words.addView(epg);
            group.setVisibility(View.GONE);
        }
        r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        if(store.favorite(i.key())){TextView star=text("★",16,ACCENT,false);star.setPadding(0,0,dp(14),0);r.addView(star);}
        TextView guide=button("EPG",()->showPrograms(i),false);
        guide.setContentDescription(Labels.get(R.string.nw_guide_and_recording)+i.title);
        guide.setPadding(dp(13),0,dp(13),0);guide.setTextSize(13);
        guide.setFocusable(false);r.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        r.setOnKeyListener((v,code,event)->{
            if(code!=KeyEvent.KEYCODE_DPAD_RIGHT && code!=KeyEvent.KEYCODE_GUIDE)return false;
            if(event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0)showPrograms(i);
            return true;
        });
        r.addView(guide);
        Ui.bindFocus(r,r,1.015f,dp(4));
        stage.bind(r,i);
        r.setContentDescription(i.title+", "+i.group);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(10);into.addView(r,p);
    }
    void hero(Content i,boolean resume) {
        FrameLayout h=new FrameLayout(this);h.setBackground(Ui.round(this,PANEL,24));h.setClipToOutline(true);h.setMinimumHeight(dp(tv?280:220));
        ImageView back=new ImageView(this);back.setScaleType(ImageView.ScaleType.CENTER_CROP);h.addView(back,new FrameLayout.LayoutParams(-1,-1));
        if(i.kind!=Content.Kind.LIVE)Art.load(back,i.image,dp(posterW()),dp(posterH()));
        View scrim=new View(this);scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xf4050505,0xe0050505,0x8c050505}));
        h.addView(scrim,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout content=horizontal();open(content);content.setPadding(dp(32),dp(28),dp(32),dp(28));
        LinearLayout info=vertical();open(info);
        String label=i.kind==Content.Kind.LIVE?"LIVE TV":resume?Labels.get(R.string.nw_continue_watching_alt_alt):Labels.get(R.string.nw_recommended)+kindLabel(i);
        TextView k=text(label,13,ACCENT,true);k.setLetterSpacing(0.08f);add(info,k,-1,-2,6);
        TextView title=text(i.title,tv?34:28,TEXT,true);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);add(info,title,-1,-2,6);
        String meta=joinMeta(i.group,i.year,ratingLabel(i.rating).isEmpty()?"":"★ "+ratingLabel(i.rating),i.duration);
        if(!meta.isEmpty()){TextView m=text(meta,14,MUTED,false);m.setMaxLines(1);m.setEllipsize(TextUtils.TruncateAt.END);add(info,m,-1,-2,10);}
        if(!i.description.isEmpty()){TextView d=text(i.description,15,Ui.TEXT2,false);d.setMaxLines(3);d.setEllipsize(TextUtils.TruncateAt.END);d.setLineSpacing(0,1.15f);add(info,d,-1,-2,14);}
        LinearLayout actions=horizontal();open(actions);actions.setPadding(0,dp(6),0,dp(6));
        TextView openBtn=button(i.kind==Content.Kind.LIVE?Labels.get(R.string.nw_open_channel):resume?"▶  "+remainingLabel(i):Labels.get(R.string.nw_view_details),()->showDetail(i),true);
        if(i.kind==Content.Kind.LIVE)stage.bind(openBtn,i);
        openBtn.setTag("f:hero:open");beside(actions,openBtn,-2,-2);
        TextView fav=button(store.favorite(i.key())?Labels.get(R.string.nw_favorite):Labels.get(R.string.nw_add_to_favorites),null,false);
        fav.setOnClickListener(v->{boolean now=!store.favorite(i.key());store.favorite(i.key(),now);fav.setText(now?Labels.get(R.string.nw_favorite):Labels.get(R.string.nw_add_to_favorites));});
        fav.setTag("f:hero:fav");beside(actions,fav,-2,-2);
        info.addView(actions);
        content.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        FrameLayout poster=new FrameLayout(this);poster.setBackground(Ui.round(this,i.kind==Content.Kind.LIVE?Ui.LOGO_TILE:PANEL2,16));poster.setClipToOutline(true);poster.setElevation(dp(12));
        poster.addView(placeholder(kindLabel(i)),new FrameLayout.LayoutParams(-1,-1));
        ImageView pi=new ImageView(this);
        if(i.kind==Content.Kind.LIVE){pi.setScaleType(ImageView.ScaleType.FIT_CENTER);pi.setPadding(dp(22),dp(22),dp(22),dp(22));}else pi.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.addView(pi,new FrameLayout.LayoutParams(-1,-1));Art.load(pi,i.image,dp(posterW()),dp(posterH()));
        int pw=tv?150:110;
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(pw),dp(i.kind==Content.Kind.LIVE?pw*9/16:pw*3/2));pp.leftMargin=dp(28);
        content.addView(poster,pp);
        h.addView(content,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL));
        add(body,h,-1,-2,26);
    }
    // ---------- Details ----------
    void showDetail(Content i) {
        detail=true;setup=false;displayedDetail=i;selectedSeason="Alle";
        int request=++generation;
        Content.Details initial=new Provider.DetailsBuilder(null,i).d;
        if(i.kind==Content.Kind.SERIES&&localSeries.containsKey(i.id))initial.episodes.addAll(localSeries.get(i.id));
        detailData=initial;drawDetail(i,initial,i.kind==Content.Kind.SERIES&&provider.type==Provider.Type.XTREAM?Labels.get(R.string.nw_loading_seasons):"");
        if(provider.type==Provider.Type.XTREAM&&(i.kind==Content.Kind.MOVIE||i.kind==Content.Kind.SERIES))worker.execute(()->{
            try {Content.Details d=provider.details(i);ui.post(()->{if(request==generation&&!isFinishing()){detailData=d;drawDetail(i,d,"");}});}
            catch(Exception e){ui.post(()->{if(request==generation&&!isFinishing())drawDetail(i,initial,Labels.get(R.string.nw_provider_details_unavailable));});}
        });
    }
    void drawDetail(Content i,Content.Details d,String status) {
        rememberFocus();
        detail=true;shell(true);screen=screenKey();
        TextView backBtn=button(Labels.get(R.string.nw_back_to_overview),()->{generation++;render();},false);backBtn.setTag("f:detail:back");
        add(body,backBtn,-2,-2,14);
        boolean live=i.kind==Content.Kind.LIVE;
        FrameLayout hero=new FrameLayout(this);hero.setBackground(Ui.round(this,PANEL,24));hero.setClipToOutline(true);hero.setMinimumHeight(dp(tv?300:240));
        ImageView backdrop=new ImageView(this);backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);hero.addView(backdrop,new FrameLayout.LayoutParams(-1,-1));
        if(!live&&!getSystemService(ActivityManager.class).isLowRamDevice()){
            backdrop.setScaleX(1.055f);backdrop.setScaleY(1.055f);backdrop.animate().scaleX(1f).scaleY(1f).setDuration(4500).start();
        }
        if(!live){android.util.DisplayMetrics m=getResources().getDisplayMetrics();Art.load(backdrop,d.image,m.widthPixels/2,m.heightPixels/2);}
        View scrim=new View(this);scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xf4050505,0xdc050505,0x80050505}));
        hero.addView(scrim,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout content=horizontal();content.setGravity(Gravity.TOP);open(content);content.setPadding(dp(28),dp(26),dp(28),dp(26));
        int pw=tv?170:130;
        boolean compact=getResources().getConfiguration().screenWidthDp<560;
        if(compact)content.setPadding(dp(16),dp(18),dp(16),dp(18));
        FrameLayout poster=new FrameLayout(this);poster.setBackground(Ui.round(this,live?Ui.LOGO_TILE:PANEL2,16));poster.setClipToOutline(true);poster.setElevation(dp(12));
        poster.addView(placeholder(kindLabel(i)),new FrameLayout.LayoutParams(-1,-1));
        ImageView pi=new ImageView(this);
        if(live){pi.setScaleType(ImageView.ScaleType.FIT_CENTER);pi.setPadding(dp(22),dp(22),dp(22),dp(22));}else pi.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.addView(pi,new FrameLayout.LayoutParams(-1,-1));
        Art.load(pi,Provider.first(i.image,d.image),dp(posterW()),dp(posterH()));
        if(!compact)content.addView(poster,new LinearLayout.LayoutParams(dp(pw),dp(live?pw*9/16:pw*3/2)));
        LinearLayout info=vertical();open(info);info.setPadding(dp(28),0,0,0);
        if(compact)info.setPadding(0,0,0,0);
        TextView k=text(live?"LIVE TV":kindLabel(i),13,ACCENT,true);k.setLetterSpacing(0.08f);add(info,k,-1,-2,6);
        TextView title=text(d.title,tv?32:27,TEXT,true);title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);add(info,title,-1,-2,8);
        String meta=joinMeta(i.group,d.year,ratingLabel(d.rating).isEmpty()?"":"★ "+ratingLabel(d.rating),d.duration);
        if(!meta.isEmpty())add(info,text(meta,14,MUTED,false),-1,-2,12);
        String extra=joinMeta(d.genre,d.age.isEmpty()?"":Labels.get(R.string.nw_rated)+d.age,d.director.isEmpty()?"":Labels.get(R.string.nw_directed_by)+d.director);
        if(!extra.isEmpty())add(info,text(extra,14,Ui.ACCENT,false),-1,-2,8);
        if(!d.cast.isEmpty()){TextView cast=text(d.cast,14,MUTED,false);cast.setMaxLines(2);cast.setEllipsize(TextUtils.TruncateAt.END);add(info,cast,-1,-2,10);}
        if(!d.description.isEmpty()){TextView desc=text(d.description,15,Ui.TEXT2,false);desc.setMaxLines(6);desc.setEllipsize(TextUtils.TruncateAt.END);desc.setLineSpacing(0,1.15f);add(info,desc,-1,-2,16);}
        LinearLayout actions=horizontal();open(actions);actions.setPadding(0,dp(6),0,dp(6));
        String primary=null;
        if(i.kind==Content.Kind.SERIES){
            final int resume=store.resumeEpisode(i.key(),d.episodes);
            if(resume>=0){
                    TextView r=button(Labels.get(R.string.nw_resume_alt)+d.episodes.get(resume).title,()->play(d.episodes,resume),true);
                    r.setTag("f:detail:resume");r.setMaxLines(1);r.setEllipsize(TextUtils.TruncateAt.END);r.setMaxWidth(dp(360));beside(actions,r,-2,-2);primary="f:detail:resume";
            }
        } else {
            String label=store.position(i.key())>0?Labels.get(R.string.nw_resume_alt_alt):Labels.get(R.string.nw_play);
            TextView play=button(label,()->play(Collections.singletonList(i),0),true);play.setTag("f:detail:play");beside(actions,play,-2,-2);primary="f:detail:play";
            if(store.position(i.key())>0){
                TextView restart=button(Labels.get(R.string.nw_play_from_beginning),()->{store.progress(i.key(),0,store.duration(i.key()));play(Collections.singletonList(i),0);},false);
                restart.setTag("f:detail:restart");beside(actions,restart,-2,-2);
            }
        }
        TextView fav=button(store.favorite(i.key())?Labels.get(R.string.nw_remove_from_favorites):Labels.get(R.string.nw_add_to_favorites),()->{store.favorite(i.key(),!store.favorite(i.key()));drawDetail(i,d,status);},false);
        fav.setTag("f:detail:fav");beside(actions,fav,-2,-2);
        if(live){
            for(boolean group:new boolean[]{false,true}){
                String label=group?(locks.marked(i,true)?Labels.get(R.string.nw_unlock_category):Labels.get(R.string.nw_lock_category)):(locks.marked(i,false)?Labels.get(R.string.nw_unlock_channel):Labels.get(R.string.nw_lock_channel));
                TextView lock=button(label,()->locks.toggle(i,group,()->drawDetail(i,d,status)),false);
                lock.setTag(group?"f:lock:group":"f:lock:channel");
                beside(actions,lock,-2,-2);
            }
        }
        if(primary==null)primary="f:detail:fav";
        HorizontalScrollView actionScroll=new HorizontalScrollView(this);actionScroll.setHorizontalScrollBarEnabled(false);open(actionScroll);
        actionScroll.addView(actions);info.addView(actionScroll);
        content.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        hero.addView(content,new FrameLayout.LayoutParams(-1,-2));
        add(body,hero,-1,-2,22);
        if(!live && d.trailer.matches("[a-zA-Z0-9_-]{11}")){
            add(body,button(Labels.get(R.string.nw_watch_trailer_on_youtube),()->{
                try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com/watch?v="+d.trailer)));}
                catch(Exception unavailable){toast(Labels.get(R.string.nw_no_browser_available));}
            },false),-2,-2,12);
        }
        if(!status.isEmpty())message(status);
        if(i.kind==Content.Kind.SERIES) {
            if(d.episodes.isEmpty()){if(status.isEmpty())message(Labels.get(R.string.nw_no_episodes_available_from_provider));}
            else episodes(d.episodes,i,d);
        }
        if(live) {
            sectionTitle(body,Labels.get(R.string.nw_tv_guide),"");
            message(Labels.get(R.string.nw_program_times_depend_on_your_provider_and));
            LinearLayout r=horizontal();open(r);r.setPadding(dp(6),dp(4),dp(6),dp(8));
            TextView epg=button(Labels.get(R.string.nw_guide_record),()->showPrograms(i),false);epg.setTag("f:detail:epg");beside(r,epg,-2,-2);
            List<Content> all=kind(Content.Kind.LIVE);int index=all.indexOf(i);
            if(index>=0&&all.size()>1) {
                if(index>0){TextView prev=button(Labels.get(R.string.nw_previous_channel),()->showDetail(all.get(index-1)),false);prev.setTag("f:detail:prev");beside(r,prev,-2,-2);}
                if(index+1<all.size()){TextView next=button(Labels.get(R.string.nw_next_channel),()->showDetail(all.get(index+1)),false);next.setTag("f:detail:next");beside(r,next,-2,-2);}
            }
            add(body,r,-1,-2,8);
        }
        if(!live&&!i.group.isEmpty()){
            ArrayList<Content> related=new ArrayList<>();
            for(Content other:items)if(other!=i&&other.kind==i.kind&&other.group.equals(i.group)){
                related.add(other);if(related.size()==12)break;
            }
            if(!related.isEmpty())posterRow(body,Labels.get(R.string.nw_more_from)+i.group,related,null,"related");
        }
        if(!focusMemory.containsKey(screen))focusMemory.put(screen,primary);
        restoreFocus();
    }
    void episodes(List<Content> list,Content i,Content.Details d) {
        TreeSet<Integer> set=new TreeSet<>();for(Content e:list)set.add(e.season);
        List<String> options=new ArrayList<>();options.add("Alle");for(int s:set)options.add(s==0?Labels.get(R.string.nw_other):Labels.get(R.string.nw_season)+s);
        if(options.size()>2){
            LinearLayout chips=rowStrip(body);chips.setGravity(Gravity.CENTER_VERTICAL);chips.setPadding(dp(6),dp(6),dp(6),dp(8));
            for(String opt:options){
                TextView c=button(opt.equals("Alle")?Labels.get(R.string.nw_all_seasons):opt,()->{selectedSeason=opt;focusMemory.put(screenKey(),"f:season:"+opt);drawDetail(i,d,"");},false);
                c.setSelected(opt.equals(selectedSeason));c.setTag("f:season:"+opt);c.setMinHeight(dp(40));
                LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-2,-2);p.rightMargin=dp(10);chips.addView(c,p);
            }
            lockEdges(chips);
        }
        for(int n=0;n<list.size();n++) {
            Content e=list.get(n);String season=e.season==0?Labels.get(R.string.nw_other):Labels.get(R.string.nw_season)+e.season;
            if(!selectedSeason.equals("Alle")&&!selectedSeason.equals(season))continue;
            episodeRow(list,n);
        }
    }
    void episodeRow(List<Content> list,int index) {
        Content e=list.get(index);
        LinearLayout r=horizontal();r.setTag("f:ep:"+e.key());r.setFocusable(true);r.setClickable(true);
        r.setBackground(Ui.row(this,16));r.setPadding(dp(8),dp(8),dp(18),dp(8));
        FrameLayout thumb=new FrameLayout(this);thumb.setBackground(Ui.round(this,PANEL2,11));thumb.setClipToOutline(true);
        thumb.addView(placeholder(Labels.get(R.string.nw_episode)),new FrameLayout.LayoutParams(-1,-1));
        ImageView im=new ImageView(this);im.setScaleType(ImageView.ScaleType.CENTER_CROP);thumb.addView(im,new FrameLayout.LayoutParams(-1,-1));
        Art.load(im,e.image,dp(176),dp(99));
        progressOverlay(thumb,e);
        r.addView(thumb,new LinearLayout.LayoutParams(dp(tv?176:140),dp(tv?99:79)));
        LinearLayout words=vertical();words.setPadding(dp(18),0,dp(8),0);
        if(e.episode>0){TextView k=text("S"+e.season+" · E"+e.episode,12,ACCENT,true);k.setLetterSpacing(0.06f);words.addView(k);}
        TextView t=text(e.title,tv?17:16,TEXT,true);t.setMaxLines(2);t.setEllipsize(TextUtils.TruncateAt.END);words.addView(t);
        String sub=store.position(e.key())>0?Labels.get(R.string.nw_resume_alt_alt_alt)+remainingLabel(e):e.duration.isEmpty()?Labels.get(R.string.nw_play_alt):e.duration;
        words.addView(text(sub,13,MUTED,false));
        r.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        r.addView(text("▶",16,MUTED,false));
        r.setOnClickListener(v->play(list,index));
        Ui.bindFocus(r,r,1.015f,dp(4));
        r.setContentDescription(e.title);
        add(body,r,-1,-2,10);
    }
    Future<?> nowPlaying(Content item,java.util.function.Consumer<String> display){
        Provider source=provider;
        String url=guideUrl();
        if(source==null || source.type!=Provider.Type.XTREAM && url.isEmpty())return null;
        return worker.submit(()->{
            try{
                Thread.sleep(90);
                String title=source.currentTitle(item,url);
                if(!Thread.currentThread().isInterrupted())ui.post(()->display.accept(title));
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            catch(Exception unavailable){ /* Keep channel group as fallback. */ }
        });
    }
    void closePreview(){if(stage!=null)stage.close();}
    private String customGuide="";
    private String guideUrl(){return customGuide.isEmpty()?catalog.epgUrl:customGuide;}
    void guideSettings(){
        EditText url=field("https://…/guide.xml","",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        url.setSaveEnabled(false);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_epg_source))
            .setMessage((customGuide.isEmpty()?Labels.get(R.string.nw_automatic_source_active):Labels.get(R.string.nw_custom_source_active))+
                Labels.get(R.string.nw_enter_an_xmltv_address_to_replace_the))
            .setView(url).setNegativeButton(Labels.get(R.string.nw_cancel),null)
            .setNeutralButton(Labels.get(R.string.nw_automatic),(d,w)->{
                store.p.edit().remove("xmltv").apply();customGuide="";render();
            }).setPositiveButton(Labels.get(R.string.nw_save),null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String value=url.getText().toString().trim();
            if(!Network.webUrl(value)){url.setError(Labels.get(R.string.nw_http_or_https_address_required));return;}
            try{
                store.p.edit().putString("xmltv",store.seal(value)).apply();
                customGuide=value;dialog.dismiss();render();
            }catch(Exception e){toast(Labels.get(R.string.nw_could_not_securely_save_the_source));}
        });
    }
    void programInfo(Content item,Content.Program p){programInfo(item,p,false);}
    private void programInfo(Content item,Content.Program p,boolean sport){
        boolean live=p.current(System.currentTimeMillis());
        LinearLayout card=vertical();card.setPadding(dp(24),dp(22),dp(24),dp(8));
        card.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff242424,0xff151515,Ui.SURFACE}));
        String date=p.start>0?Recordings.time(p.start).split("  ")[0]:"";
        add(card,text((live?"LIVE   ·   ":"")+item.title,14,Ui.ACCENT,true),-1,-2,8);
        add(card,text(p.title,23,Ui.TEXT,true),-1,-2,6);
        add(card,text(date+"   "+Guide.label(p.start,p.end,""),14,0xffdddddd,true),-1,-2,12);
        if(!p.description.isEmpty())add(card,text(p.description,15,Ui.TEXT2,false),-1,-2,12);
        ScrollView details=new ScrollView(this);details.addView(card);
        AlertDialog.Builder info=new AlertDialog.Builder(this).setView(details)
            .setNegativeButton(Labels.get(R.string.nw_back),null)
            .setNeutralButton(Labels.get(R.string.nw_guide),(d,w)->showPrograms(item));
        if(sport && live)info.setNeutralButton(Labels.get(R.string.nw_watch),(d,w)->play(Collections.singletonList(item),0));
        if(!locks.locked(item))add(card,button(store.p.contains(Recordings.rule(item,p.title))?Labels.get(R.string.nw_stop_series_rule):Labels.get(R.string.nw_record_series),()->Recordings.toggle(this,item,p.title),false),-2,-2,8);
        add(card,button(Labels.get(R.string.nw_multiview_catch_up),()->tvOptions(item),false),-2,-2,8);
        if(p.end>p.start && p.start>0)info.setPositiveButton(live?Labels.get(R.string.nw_record):Labels.get(R.string.nw_schedule_recording),
            (ok,w)->Recordings.confirm(this,item,p.title,p.start,p.end));
        AlertDialog dialog=info.show();
        dialog.getWindow().setBackgroundDrawable(Ui.round(this,Ui.SURFACE,18));
        card.setTranslationY(dp(10));card.setAlpha(0f);
        card.animate().translationY(0).alpha(1).setDuration(200).start();
    }
    void refreshRules(){
        Set<String> channels=new HashSet<>();
        for(String key:store.p.getAll().keySet())if(key.startsWith("seriesTimer.")&&key.length()==141)channels.add(key.substring(12,76));
        if(channels.isEmpty()||provider==null)return;
        Provider source=provider;String url=guideUrl();List<Content> all=kind(Content.Kind.LIVE);
        guideWorker.submit(()->{
            for(Content c:all){
                if(Thread.currentThread().isInterrupted())return;
                if(channels.contains(Store.hash(c.key())))try{
                    List<Content.Program> entries=source.programs(c,url);
                    ui.post(()->{if(!isDestroyed()&&source==provider)Recordings.scan(this,c,entries);});
                }catch(Exception ignored){}
            }
        });
    }
    void tvOptions(Content item){
        new AlertDialog.Builder(this).setTitle(item.title)
            .setItems(new String[]{Labels.get(R.string.nw_multiview_up_to_4_channels),"Catch-up · "+(item.archiveDays>0?item.archiveDays+Labels.get(R.string.nw_days):Labels.get(R.string.nw_no_archive_reported)),Labels.get(R.string.nw_epg_source)},(d,n)->{
                if(n==0){closePreview();MultiView.choose(this,kind(Content.Kind.LIVE),item);}
                if(n==1){
                    if(item.archiveDays==0){toast(Labels.get(R.string.nw_no_xtream_archive_for_this_channel));return;}
                    Provider current=provider;int request=generation;
                    toast(Labels.get(R.string.nw_loading_archive));
                    worker.submit(()->{
                        try{
                            List<Content.Program> archive=current.archive(item,System.currentTimeMillis());
                            ui.post(()->{
                                if(isDestroyed()||generation!=request)return;
                                if(archive.isEmpty()){toast(Labels.get(R.string.nw_no_past_programs_available));return;}
                                String[] names=new String[archive.size()];
                                for(int j=0;j<names.length;j++)names[j]=Recordings.time(archive.get(j).start)+"   "+archive.get(j).title;
                                new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_catch_up)+item.title)
                                    .setItems(names,(b,j)->locks.allow(item,()->play(Collections.singletonList(current.replay(item,archive.get(j))),0),()->{}))
                                    .setNegativeButton(Labels.get(R.string.nw_back),null).show();
                            });
                        }catch(Exception unavailable){ui.post(()->toast(Labels.get(R.string.nw_archive_unavailable)));}
                    });
                }
                if(n==2)guideSettings();
            }).setNegativeButton(Labels.get(R.string.nw_back),null).show();
    }
    void showPrograms(Content item) {
        final int request=generation;
        Provider source=provider;String url=guideUrl();
        AlertDialog dialog=new AlertDialog.Builder(this).setMessage(Labels.get(R.string.nw_loading_guide))
            .setNeutralButton(Labels.get(R.string.nw_record_now),(d,w)->Recordings.manual(this,item))
            .setNegativeButton(Labels.get(R.string.nw_close),null).show();
        worker.execute(()->{
            List<Content.Program> entries=new ArrayList<>();
            String empty=Labels.get(R.string.nw_no_listings_for_this_channel_check_the);
            try{entries.addAll(source.programs(item,url));}catch(Exception e){empty=Labels.get(R.string.nw_guide_unavailable_check_your_connection_and_source);}
            String hint=empty;
            ui.post(()->{
                if(isDestroyed()||isFinishing()||request!=generation||!dialog.isShowing()){dialog.dismiss();return;}
                dialog.dismiss();
                AlertDialog.Builder list=new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_guide_alt)+item.title)
                    .setNeutralButton(Labels.get(R.string.nw_record_now),(d,w)->Recordings.manual(this,item))
                    .setNegativeButton(Labels.get(R.string.nw_close),null);
                long now=System.currentTimeMillis();
                Recordings.scan(this,item,entries);
                entries.removeIf(p->p.end>0 && p.end<=now);
                if(entries.isEmpty())list.setMessage(hint).setPositiveButton(Labels.get(R.string.nw_epg_source),(d,w)->guideSettings());
                else{
                    String[] labels=new String[entries.size()];
                    for(int n=0;n<labels.length;n++){
                        Content.Program p=entries.get(n);
                        labels[n]=(p.current(now)?Labels.get(R.string.nw_now):p.start>0?Recordings.time(p.start).split("  ")[0]+"  ·  ":"")+Guide.label(p.start,p.end,p.title);
                    }
                    list.setItems(labels,(d,n)->programInfo(item,entries.get(n)));
                }
                list.setPositiveButton(Labels.get(R.string.nw_tv_options),(d,w)->tvOptions(item));
                list.show();
            });
        });
    }
    void play(List<Content> list,int index) {
        if(stage!=null)stage.close();
        Content item=list.get(index);
        if(item.kind==Content.Kind.LIVE){List<Content> all=kind(Content.Kind.LIVE);int found=all.indexOf(item);if(found>=0){list=all;index=found;}}if(!Network.webUrl(item.url)){toast(Labels.get(R.string.nw_no_valid_stream_address));return;}
        Intent intent=new Intent(this,PlayerActivity.class);
        // Keep queue in-process; single-item intent fallback for Android process recreation.
        PlayerActivity.setQueue(list,index);
        if(item.kind==Content.Kind.EPISODE&&displayedDetail!=null&&displayedDetail.kind==Content.Kind.SERIES)intent.putExtra("seriesKey",displayedDetail.key());
        intent.putExtra("group",item.group).putExtra("url",item.url).putExtra("key",item.key()).putExtra("title",item.title).putExtra("live",item.kind==Content.Kind.LIVE);
        startActivity(intent);
    }
    @Override public void onBackPressed() {
        if(menu!=null && menu.close())return;
        if(stage!=null && stage.back())return;
        generation++;
        if(loading){cancelImport();loading=false;if(provider!=null&&!items.isEmpty())render();else showSetup(provider!=null);}
        else if(setup&&provider!=null&&!items.isEmpty())render();
        else if(detail){detail=false;render();}
        else if(!setup&&!"Alle".equals(category)&&(tab.equals("Filme")||tab.equals("Serien")||tab.equals("Live-TV")))switchCategory("Alle",null);
        else if(!"Aktuelles".equals(tab)&&!setup)select("Aktuelles");
        else confirmExit();
    }
    void confirmExit(){
            AlertDialog exit=new AlertDialog.Builder(this).setTitle(Labels.get(R.string.nw_exit_nightwave))
                .setMessage(Labels.get(R.string.nw_do_you_want_to_close_the_app))
                .setNegativeButton(Labels.get(R.string.nw_stay),null)
                .setPositiveButton(Labels.get(R.string.nw_close),(d,w)->finish()).show();
            exit.getButton(AlertDialog.BUTTON_NEGATIVE).requestFocus();
    }
}

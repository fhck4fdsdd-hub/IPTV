package at.nightwave.iptv;

import android.app.*;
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
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    static final int BG=0xff0b111c, PANEL=0xff142130, PANEL2=0xff1a2b3b, TEXT=0xfff0f5f8, MUTED=0xff9aafbf, ACCENT=0xff42e8d0;
    private static final int OPEN_M3U=81, PAGE_SIZE=36;
    private final ExecutorService worker=Executors.newFixedThreadPool(3);
    private final Handler ui=new Handler(Looper.getMainLooper());
    private PairingServer pairing; private AlertDialog pairDialog; private Future<?> importTask; private Network.ImportSession importSession;
    private Store store; private CatalogCache catalogCache; private final ExecutorService cacheWorker=Executors.newSingleThreadExecutor();
    private long catalogTimestamp=0; private String cacheStatus="";
    private Provider provider; private Content.Catalog catalog=new Content.Catalog();
    private final Map<String,List<Content>> localSeries=new LinkedHashMap<>();
    private List<Content> items=new ArrayList<>();
    private LinearLayout root, body; private ScrollView scroll;
    private String tab="Start", category="Alle", query=""; private int page=0, generation=0;
    private boolean detail=false, setup=false, loading=false, tv=false;
    private Provider.Type setupType=Provider.Type.XTREAM;
    private EditText address,user,pass; private String fileUri="";
    private Content displayedDetail; private Content.Details detailData;
    private String selectedSeason="Alle";
    private int dp(float v) { return (int)(getResources().getDisplayMetrics().density*v+0.5f); }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        tv=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_TYPE_MASK)==Configuration.UI_MODE_TYPE_TELEVISION;
        store=new Store(this);catalogCache=new CatalogCache(this);provider=store.provider();
        if(provider==null)showSetup(false);else restoreOrLoad(provider);
    }
    @Override protected void onResume() {
        super.onResume();
        if(root!=null&&!setup&&!loading) {if(detail&&displayedDetail!=null&&detailData!=null)drawDetail(displayedDetail,detailData,"");else render();}
    }
    @Override protected void onStop() { closePairing(true);super.onStop(); }
    @Override protected void onDestroy() { generation++;closePairing(true);cancelImport();worker.shutdownNow();cacheWorker.shutdown();super.onDestroy(); }
    void cancelImport(){if(importSession!=null){importSession.cancel();importSession=null;}if(importTask!=null){importTask.cancel(true);importTask=null;}}
    static boolean sameProvider(Provider a,Provider b){
        return a!=null&&b!=null&&a.type==b.type&&a.address.equals(b.address)&&a.username.equals(b.username)&&a.password.equals(b.password);
    }
    void restoreOrLoad(Provider candidate){
        cancelImport();final int request=++generation;loading=true;setup=false;detail=false;
        shell(false);heading("NightWave wird gestartet","Gespeicherte Inhalte werden geöffnet …");
        ProgressBar bar=new ProgressBar(this);add(body,bar,40,40,14);
        add(body,button("Abbrechen",()->{generation++;cancelImport();loading=false;showSetup(true);},false),-2,-2,0);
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
                catalogTimestamp=result.timestamp;cacheStatus="Gespeicherter Katalog";setup=false;tab="Start";category="Alle";query="";page=0;render();
            });
        });
    }
    void saveCatalog(Provider candidate,Content.Catalog result,long timestamp){
        cacheStatus="Katalog wird lokal gespeichert …";
        cacheWorker.execute(()->{
            boolean ok=false;
            try{catalogCache.save(candidate,result,timestamp);ok=true;}catch(Exception ignored){}
            final boolean saved=ok;
            ui.post(()->{
                if(isDestroyed()||isFinishing()||!sameProvider(provider,candidate)||catalog!=result)return;
                cacheStatus=saved?"Lokal gespeichert":"Lokale Speicherung fehlgeschlagen";
                if(!setup&&!detail&&!loading&&tab.equals("Start")&&cacheLabel!=null)cacheLabel.setText(catalogStatus());
                if(!saved)toast("Katalog konnte nicht gespeichert werden. Beim nächsten Start muss er neu geladen werden.");
            });
        });
    }
    private TextView cacheLabel;
    String catalogStatus(){
        String count=String.format(Locale.GERMAN,"%,d Inhalte",items.size());
        String stamp=catalogTimestamp>0?new java.text.SimpleDateFormat("dd.MM.yyyy HH:mm",Locale.GERMANY).format(new java.util.Date(catalogTimestamp)):"";
        return count+(stamp.isEmpty()?"":" · Stand "+stamp)+(cacheStatus.isEmpty()?"":" · "+cacheStatus);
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
        hideKeyboard();closePairing(true);
        LinearLayout panel=vertical();panel.setPadding(dp(20),dp(10),dp(20),dp(10));panel.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView status=text("Lokale Verbindung wird vorbereitet …",16,TEXT,true);status.setGravity(Gravity.CENTER);
        add(panel,status,-1,-2,10);
        ImageView code=new ImageView(this);code.setScaleType(ImageView.ScaleType.FIT_CENTER);code.setContentDescription("QR-Code für die Eingabe am Handy");code.setVisibility(View.GONE);
        add(panel,code,tv?238:224,tv?238:224,12);
        TextView info=text("Handy und TV müssen im selben Heimnetz sein. Scanne den Code mit der Handy-Kamera, wähle Xtream oder M3U und sende die Daten. Bestätige anschließend am TV. Die lokale HTTP-Verbindung ist unverschlüsselt; nutze nur dein vertrauenswürdiges Heimnetz.",14,MUTED,false);
        add(panel,info,-1,-2,0);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Mit Handy einrichten").setView(panel).setNegativeButton("Schließen",null).create();
        pairDialog=dialog;dialog.setOnDismissListener(d->{if(pairDialog==dialog)closePairing(false);});dialog.show();
        worker.execute(()->{
            PairingServer newServer=null;
            try{
                Inet4Address ip=localAddress();
                if(ip==null)throw new java.io.IOException("Keine private IPv4-Adresse im WLAN/LAN gefunden. Verbinde den TV mit deinem Heimnetz.");
                newServer=new PairingServer(ip);Bitmap bmp=qrBitmap(newServer.url());final PairingServer server=newServer;
                ui.post(()->{
                    if(pairDialog!=dialog||!dialog.isShowing()||isFinishing()){server.close();return;}
                    pairing=server;code.setImageBitmap(bmp);code.setVisibility(View.VISIBLE);
                    status.setText("QR-Code scannen · 5 Minuten gültig");
                    code.setOnClickListener(v->toast("Scanne den Code mit der Kamera deines Handys."));
                    worker.execute(()->server.serve(entry->ui.post(()->{
                        if(pairDialog!=dialog||!dialog.isShowing()||isFinishing())return;
                        closePairing(true);setupType="xtream".equals(entry.mode)?Provider.Type.XTREAM:Provider.Type.M3U_URL;
                        drawSetup(editing,entry.address,entry.user,entry.password);
                        toast("Daten übernommen. Bitte am TV mit Verbinden bestätigen.");
                    }),()->ui.post(()->{
                        if(pairDialog==dialog&&dialog.isShowing()){pairing=null;code.setVisibility(View.GONE);status.setText("QR-Code abgelaufen. Schließe das Fenster und öffne einen neuen Code.");}
                    })));
                });
            }catch(Exception e){
                if(newServer!=null)newServer.close();
                ui.post(()->{if(pairDialog==dialog&&dialog.isShowing()){String m=e instanceof java.io.IOException?e.getMessage():null;status.setText(m!=null&&!m.contains("://")&&m.length()<180?m:"QR-Code konnte nicht erstellt werden. Prüfe dein Heimnetz.");}});
            }
        });
    }
    GradientDrawable rounded(int fill,float radius,int stroke) {
        GradientDrawable d=new GradientDrawable(); d.setColor(fill); d.setCornerRadius(dp(radius)); if(stroke!=0)d.setStroke(dp(2),stroke); return d;
    }
    StateListDrawable focusBackground(int fill,float radius) {
        StateListDrawable s=new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused},rounded(PANEL2,radius,ACCENT));
        s.addState(new int[]{android.R.attr.state_pressed},rounded(PANEL2,radius,ACCENT));
        s.addState(new int[]{},rounded(fill,radius,0)); return s;
    }
    TextView text(String value,int sp,int color,boolean bold) {
        TextView t=new TextView(this); t.setText(value); t.setTextColor(color); t.setTextSize(sp);
        if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD); t.setIncludeFontPadding(true); return t;
    }
    TextView button(String title,Runnable action,boolean primary) {
        TextView t=text(title,tv?17:15,primary?BG:TEXT,true); t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(48)); t.setPadding(dp(18),dp(10),dp(18),dp(10)); t.setBackground(focusBackground(primary?ACCENT:PANEL2,9));
        if(primary)t.setOnFocusChangeListener((v,f)->t.setTextColor(f?TEXT:BG));
        t.setFocusable(true); t.setClickable(true); t.setOnClickListener(v->action.run()); return t;
    }
    LinearLayout vertical() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l; }
    LinearLayout horizontal() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l; }
    void add(LinearLayout l,View child,int w,int h,int bottom) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(w<0?w:dp(w),h<0?h:dp(h));p.bottomMargin=dp(bottom);l.addView(child,p);
    }
    void beside(LinearLayout l,View v,int width,int h) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(width<0?width:dp(width),h<0?h:dp(h));p.rightMargin=dp(8);l.addView(v,p);
    }
    void gap(LinearLayout l,int n) { add(l,new View(this),1,n,0); }
    void shell(boolean nav) {
        root=vertical(); root.setBackgroundColor(BG); root.setPadding(dp(tv?38:14),dp(tv?18:12),dp(tv?38:14),0);
        setContentView(root);
        LinearLayout bar=horizontal();
        TextView logo=text("NIGHTWAVE",tv?27:23,ACCENT,true); logo.setLetterSpacing(0.095f);
        bar.addView(logo,new LinearLayout.LayoutParams(0,-2,1));
        if(nav) beside(bar,button("Einstellungen",()->showSetup(true),false),-2,-2);
        add(root,bar,-1,-2,12);
        if(nav) {
            HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);
            LinearLayout buttons=horizontal();
            for(String s:new String[]{"Start","Live-TV","Filme","Serien","Favoriten","Weiter ansehen","Suche"}) {
                TextView b=button(s,()->select(s),false);
                if(s.equals(tab)&&!detail) {b.setTextColor(ACCENT);}
                beside(buttons,b,-2,-2);
            }
            hs.addView(buttons);add(root,hs,-1,-2,12);
        }
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setClipToPadding(false);scroll.setVerticalScrollBarEnabled(true);
        body=vertical();body.setPadding(0,0,0,dp(22)); scroll.addView(body,new ScrollView.LayoutParams(-1,-2));root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
    }
    void heading(String title,String sub) {add(body,text(title,tv?29:27,TEXT,true),-1,-2,4);if(!sub.isEmpty())add(body,text(sub,15,MUTED,false),-1,-2,16);}
    void message(String s) {add(body,text(s,16,MUTED,false),-1,-2,14);}
    void toast(String s) {Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void hideKeyboard() {View v=getCurrentFocus();if(v!=null)((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(),0);}
    void showSetup(boolean editing) {
        generation++; cancelImport();closePairing(true);loading=false; setup=true; detail=false;
        if(editing&&provider!=null) {setupType=provider.type;fileUri=provider.type==Provider.Type.M3U_FILE?provider.address:"";}
        drawSetup(editing,provider!=null&&editing?provider.address:"",provider!=null&&editing?provider.username:"",provider!=null&&editing?provider.password:"");
    }
    EditText field(String hint,String value,int type) {
        EditText e=new EditText(this);e.setSingleLine(true);e.setTextColor(TEXT);e.setHintTextColor(MUTED);
        e.setHint(hint);e.setText(value);e.setInputType(type);e.setPadding(dp(13),dp(10),dp(13),dp(10));e.setBackground(focusBackground(PANEL,8));return e;
    }
    void drawSetup(boolean editing,String a,String u,String p) {
        shell(false);
        heading(editing?"Dein IPTV-Anbieter":"Willkommen bei NightWave","Verbinde deinen eigenen IPTV-Zugang. NightWave liefert selbst keine TV-Sender, Filme oder Serien.");
        add(body,button("Mit Handy einrichten · QR-Code",()->showPairing(editing),true),-1,-2,10);
        message("Alternativ kannst du die Daten mit der Fernbedienung eingeben.");
        LinearLayout modes=horizontal();HorizontalScrollView hs=new HorizontalScrollView(this);hs.setHorizontalScrollBarEnabled(false);
        for(Provider.Type type:Provider.Type.values()) {
            String label=type==Provider.Type.XTREAM?"Xtream Codes":type==Provider.Type.M3U_URL?"M3U-Link":"M3U-Datei";
            TextView b=button(label,()->{if(type!=setupType){setupType=type;drawSetup(editing,"","","");}},false);
            if(type==setupType)b.setTextColor(ACCENT);beside(modes,b,-2,-2);
        }
        hs.addView(modes);add(body,hs,-1,-2,20);
        if(setupType==Provider.Type.M3U_FILE) {
            add(body,button("M3U-Datei auswählen",()->{
                Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.setType("*/*");i.addCategory(Intent.CATEGORY_OPENABLE);
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                try {startActivityForResult(i,OPEN_M3U);}catch(Exception e){toast("Kein Dateiauswahldienst vorhanden.");}
            },false),-1,-2,8);
            message(fileUri.isEmpty()?"Noch keine Datei ausgewählt. Auch große M3U/M3U8- und gzip-Listen werden zeilenweise gelesen.":"Datei ausgewählt. Große Listen können einige Minuten benötigen.");
            address=null;user=null;pass=null;
        } else {
            add(body,text(setupType==Provider.Type.XTREAM?"Serveradresse":"M3U-Playlist-Adresse",14,TEXT,true),-1,-2,4);
            address=field(setupType==Provider.Type.XTREAM?"https://server.example:443":"https://server.example/playlist.m3u",a,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
            add(body,address,-1,58,8);
            if(setupType==Provider.Type.M3U_URL){
                address.setTransformationMethod(android.text.method.PasswordTransformationMethod.getInstance());
                address.setContentDescription("M3U-Playlist-Adresse, verborgen");
                final boolean[] reveal={false};
                final TextView[] toggle={null};
                toggle[0]=button("M3U-Link anzeigen",()->{
                    reveal[0]=!reveal[0];
                    address.setTransformationMethod(reveal[0]?android.text.method.SingleLineTransformationMethod.getInstance():android.text.method.PasswordTransformationMethod.getInstance());
                    toggle[0].setText(reveal[0]?"M3U-Link verbergen":"M3U-Link anzeigen");
                    address.setContentDescription(reveal[0]?"M3U-Playlist-Adresse":"M3U-Playlist-Adresse, verborgen");
                },false);
                add(body,toggle[0],-1,-2,8);
                add(body,button("Xtream-Daten aus M3U-Link übernehmen",()->{
                    Network.XtreamLogin credentials=Network.xtreamFromM3u(address.getText().toString().trim());
                    if(credentials==null){toast("Dieser Link enthält keine erkennbaren Xtream-Zugangsdaten.");return;}
                    hideKeyboard();setupType=Provider.Type.XTREAM;
                    drawSetup(editing,credentials.server,credentials.user,credentials.password);
                    toast("Daten übernommen. Bitte Verbindung bestätigen.");
                },false),-1,-2,14);
            }
            if(setupType==Provider.Type.XTREAM) {
                add(body,text("Benutzername",14,TEXT,true),-1,-2,4);
                user=field("Benutzername",u,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);add(body,user,-1,58,14);
                add(body,text("Passwort",14,TEXT,true),-1,-2,4);
                pass=field("Passwort",p,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);add(body,pass,-1,58,14);
            } else {user=null;pass=null;}
        }
        message("HTTPS empfohlen. Zugangsdaten werden verschlüsselt auf dem Gerät gespeichert. Bei HTTP können Daten unverschlüsselt übertragen werden.");
        add(body,button("Verbinden und Inhalte laden",()->{
            String adr=setupType==Provider.Type.M3U_FILE?fileUri:address.getText().toString().trim();
            String usr=user==null?"":user.getText().toString(),pwd=pass==null?"":pass.getText().toString();
            if(adr.isEmpty()||(setupType!=Provider.Type.M3U_FILE&&!Network.webUrl(adr))){toast("Bitte eine gültige Adresse oder Datei angeben.");return;}
            if(setupType==Provider.Type.XTREAM&&(usr.trim().isEmpty()||pwd.isEmpty())){toast("Bitte Benutzername und Passwort eingeben.");return;}
            if(setupType==Provider.Type.XTREAM&&(Uri.parse(adr).getQuery()!=null||Uri.parse(adr).getFragment()!=null)){toast("Bitte nur die Serveradresse ohne Zugangsdaten oder URL-Parameter eingeben.");return;}
            Provider candidate=new Provider(setupType,adr,usr,pwd);
            hideKeyboard();
            if(adr.toLowerCase(Locale.ROOT).startsWith("http://")) new AlertDialog.Builder(this).setTitle("Unverschlüsselte Verbindung").setMessage("Dieser Anbieter verwendet HTTP. Deine Zugangsdaten und Streams können unverschlüsselt übertragen werden. Trotzdem verbinden?").setNegativeButton("Abbrechen",null).setPositiveButton("Verbinden",(d,w)->load(candidate,true)).show();
            else load(candidate,true);
        },true),-1,-2,12);
        if(provider!=null) {
            add(body,button("Inhalte aktualisieren",()->load(provider,false),false),-1,-2,9);
            if(!items.isEmpty())message(catalogStatus());
            add(body,button("Zurück zur App",()->{setup=false;render();},false),-1,-2,9);
            add(body,button("Anbieter entfernen",()->new AlertDialog.Builder(this).setTitle("Anbieter entfernen?").setMessage("Zugangsdaten, gespeicherter Katalog, Favoriten und Wiedergabefortschritt werden auf diesem Gerät gelöscht.").setNegativeButton("Abbrechen",null).setPositiveButton("Entfernen",(d,w)->{provider=null;store.clearProvider();cacheWorker.execute(()->catalogCache.clear());items.clear();catalog=new Content.Catalog();localSeries.clear();catalogTimestamp=0;cacheStatus="";showSetup(false);}).show(),false),-1,-2,0);
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==OPEN_M3U&&result==RESULT_OK&&data!=null&&data.getData()!=null) {
            Uri uri=data.getData();
            try {getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION);}
            catch(SecurityException e){toast("Dateizugriff ist möglicherweise nur vorübergehend verfügbar.");}
            fileUri=uri.toString();setupType=Provider.Type.M3U_FILE;drawSetup(provider!=null,"","","");
        }
    }
    void load(Provider candidate,boolean save) {
        cancelImport();final int request=++generation;loading=true;setup=false;detail=false;shell(false);
        heading("Inhalte werden geladen","Große Senderlisten können einige Minuten benötigen.");
        TextView status=text("Verbindung wird vorbereitet …",18,TEXT,true);add(body,status,-1,-2,12);
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setIndeterminate(true);bar.setMax(1000);add(body,bar,-1,12,16);
        TextView elapsed=text("Seit 0 Sekunden",14,MUTED,false);add(body,elapsed,-1,-2,18);
        message(candidate.type==Provider.Type.M3U_FILE?"Du kannst den Import jederzeit abbrechen.":"Die App wartet jetzt bis zu drei Minuten auf eine Serverantwort oder weitere Daten. Bei einem Verbindungs-Timeout wird einmal automatisch erneut versucht.");
        final long started=SystemClock.elapsedRealtime();
        final long[] received={0},total={-1};
        Runnable ticker=new Runnable(){@Override public void run(){
            if(request!=generation||!loading||isFinishing())return;
            long seconds=(SystemClock.elapsedRealtime()-started)/1000;
            String time=seconds>=60?(seconds/60)+" Min. "+(seconds%60)+" Sek.":seconds+" Sek.";
            String data=received[0]>0?String.format(Locale.GERMAN," · %.1f MiB empfangen",received[0]/1048576d):"";
            elapsed.setText("Seit "+time+data);ui.postDelayed(this,1000);
        }};
        ui.post(ticker);
        Network.ImportSession session=new Network.ImportSession((phase,bytes,length)->ui.post(()->{if(request==generation&&loading&&!isFinishing()){
            status.setText(phase);received[0]=bytes;total[0]=length;
            boolean known=length>0&&bytes>0;bar.setIndeterminate(!known);
            if(known)bar.setProgress((int)Math.min(1000,bytes*1000d/length));
        }}));
        importSession=session;
        add(body,button("Abbrechen",()->{generation++;cancelImport();loading=false;if(provider!=null&&!items.isEmpty())render();else showSetup(provider!=null);},false),-2,-2,0);
        importTask=worker.submit(()->{
            try {
                Content.Catalog result=candidate.load(this,session);session.check();
                if(result.items.isEmpty())throw new java.io.IOException("Die Liste enthält keine abspielbaren Einträge.");
                session.report("Inhalte werden sortiert und vorbereitet …",0,-1);
                Prepared prepared=prepareItems(result,candidate);session.check();
                ui.post(()->{
                    if(request!=generation||isFinishing())return;
                    try{
                        if(sameProvider(provider,candidate)&&!items.isEmpty()&&catalog.warnings.isEmpty()&&!result.warnings.isEmpty()){
                            importSession=null;importTask=null;loading=false;setup=false;render();
                            new AlertDialog.Builder(this).setTitle("Aktualisierung unvollständig").setMessage("Der bisherige vollständige Katalog bleibt erhalten. "+String.join(" ",result.warnings)).setPositiveButton("OK",null).show();
                            return;
                        }
                        if(save){
                            boolean changed=provider!=null&&!sameProvider(provider,candidate);
                            store.saveProvider(candidate,changed);
                        }
                        importSession=null;importTask=null;
                        provider=candidate;catalog=result;items=prepared.items;localSeries.clear();localSeries.putAll(prepared.series);loading=false;setup=false;tab="Start";category="Alle";query="";page=0;
                        catalogTimestamp=System.currentTimeMillis();saveCatalog(candidate,result,catalogTimestamp);render();
                    }catch(Exception e){showSetup(provider!=null);toast("Zugang konnte nicht sicher gespeichert werden.");}
                });
            }catch(Exception e){ui.post(()->{if(request==generation&&!isFinishing()){
                importSession=null;importTask=null;loading=false;
                if(sameProvider(provider,candidate)&&!items.isEmpty()){
                    setup=false;render();
                    new AlertDialog.Builder(this).setTitle("Katalog bleibt verfügbar").setMessage("Aktualisierung nicht möglich. Der bisherige Katalog bleibt erhalten. "+Network.errorMessage(e)).setPositiveButton("Erneut versuchen",(d,w)->load(candidate,save)).setNegativeButton("Schließen",null).show();
                    return;
                }
                setup=true;setupType=candidate.type;
                if(candidate.type==Provider.Type.M3U_FILE)fileUri=candidate.address;
                drawSetup(provider!=null,candidate.address,candidate.username,candidate.password);
                String msg=Network.errorMessage(e);
                AlertDialog.Builder alert=new AlertDialog.Builder(this).setTitle("Verbindung fehlgeschlagen").setMessage(msg).setPositiveButton("Erneut versuchen",(d,w)->load(candidate,save)).setNegativeButton("Schließen",null);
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
            if(Thread.currentThread().isInterrupted())throw new java.io.InterruptedIOException("Import abgebrochen.");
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
    void select(String s) {generation++;tab=s;category="Alle";query="";page=0;detail=false;setup=false;render();}
    List<Content> kind(Content.Kind k) {List<Content> r=new ArrayList<>();for(Content i:items)if(i.kind==k)r.add(i);return r;}
    List<Content> favorites() {List<Content> r=new ArrayList<>();if(!store.hasFavorites())return r;for(Content i:items)if(store.favorite(i.key()))r.add(i);return r;}
    List<Content> progress() {
        List<Content> r=new ArrayList<>();if(!store.hasProgress())return r;
        for(Content i:items)if(store.position(i.key())>0||(i.kind==Content.Kind.SERIES&&store.seriesProgress(i.key())))r.add(i);
        for(List<Content> list:localSeries.values())for(Content i:list)if(store.position(i.key())>0)r.add(i);
        return r;
    }
    void render() {
        detail=false;setup=false;shell(true);
        if(!catalog.warnings.isEmpty())message(String.join(" ",catalog.warnings));
        if(tab.equals("Start")) {
            LinearLayout statusRow=horizontal();cacheLabel=text(catalogStatus(),14,MUTED,false);
            statusRow.addView(cacheLabel,new LinearLayout.LayoutParams(0,-2,1));
            if(provider!=null)beside(statusRow,button("Aktualisieren",()->load(provider,false),false),-2,-2);
            add(body,statusRow,-1,-2,12);
            List<Content> movies=kind(Content.Kind.MOVIE),series=kind(Content.Kind.SERIES),live=kind(Content.Kind.LIVE);
            Content featured=!movies.isEmpty()?movies.get(0):!series.isEmpty()?series.get(0):!live.isEmpty()?live.get(0):null;
            if(featured!=null)hero(featured);
            row("Weiter ansehen",progress(),false,()->select("Weiter ansehen"));
            row("Favoriten",favorites(),false,()->select("Favoriten"));
            row("Filme",movies,false,()->select("Filme"));
            row("Serien",series,false,()->select("Serien"));
            row("Live-TV",live,true,()->select("Live-TV"));
            if(featured==null)message("Noch keine Inhalte verfügbar.");
        } else if(tab.equals("Suche")) {
            heading("Suche","Durchsuche Sender, Filme und Serien.");
            EditText e=field("Titel oder Kategorie",query,InputType.TYPE_CLASS_TEXT);add(body,e,-1,56,8);
            Runnable run=()->{query=e.getText().toString().trim();page=0;hideKeyboard();render();};
            add(body,button("Suchen",run,true),-1,-2,14);e.setOnEditorActionListener((v,a,event)->{run.run();return true;});
            List<Content> r=new ArrayList<>(); if(!query.isEmpty())for(Content i:items)if(i.matches(query))r.add(i);
            if(query.isEmpty())message("Gib einen Suchbegriff ein.");else grid(r,false);
        } else {
            List<Content> source=tab.equals("Filme")?kind(Content.Kind.MOVIE):tab.equals("Serien")?kind(Content.Kind.SERIES):tab.equals("Live-TV")?kind(Content.Kind.LIVE):tab.equals("Favoriten")?favorites():progress();
            heading(tab,source.size()+" Inhalte");
            if(tab.equals("Filme")||tab.equals("Serien")||tab.equals("Live-TV")) {
                TreeSet<String> cats=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);for(Content i:source)cats.add(i.group);
                List<String> groups=new ArrayList<>();groups.add("Alle");groups.addAll(cats);
                add(body,button("Kategorie: "+category,()->new AlertDialog.Builder(this).setTitle("Kategorie wählen").setItems(groups.toArray(new String[0]),(d,n)->{category=groups.get(n);page=0;render();}).show(),false),-1,-2,12);
                if(!category.equals("Alle")){List<Content> filtered=new ArrayList<>();for(Content i:source)if(i.group.equalsIgnoreCase(category))filtered.add(i);source=filtered;}
            }
            grid(source,tab.equals("Live-TV"));
        }
    }
    void hero(Content i) {
        LinearLayout h=vertical(); h.setBackground(rounded(PANEL,15,0)); h.setClipToOutline(true);
        FrameLayout art=new FrameLayout(this); art.setBackgroundColor(PANEL2);
        ImageView im=new ImageView(this);im.setScaleType(ImageView.ScaleType.FIT_CENTER);art.addView(im,new FrameLayout.LayoutParams(-1,-1));Art.load(im,i.image,1000,600);
        add(h,art,-1,tv?210:170,0);
        LinearLayout info=vertical();info.setPadding(dp(18),dp(12),dp(18),dp(18));
        add(info,text(i.kind==Content.Kind.LIVE?"Live-TV":i.kind==Content.Kind.SERIES?"Serie":"Film",14,ACCENT,true),-1,-2,4);
        TextView title=text(i.title,tv?31:26,TEXT,true);title.setMaxLines(2);add(info,title,-1,-2,8);
        if(!i.description.isEmpty()){TextView d=text(i.description,15,MUTED,false);d.setMaxLines(3);add(info,d,-1,-2,12);}
        add(info,button(i.kind==Content.Kind.LIVE?"Sender öffnen":"Details ansehen",()->showDetail(i),true),-2,-2,0);
        add(h,info,-1,-2,0);add(body,h,-1,-2,22);
    }
    View tile(Content i,boolean live,int width) {
        LinearLayout t=vertical();t.setPadding(dp(5),dp(5),dp(5),dp(8));t.setBackground(focusBackground(PANEL,11));
        t.setClickable(true);t.setFocusable(true);
        FrameLayout img=new FrameLayout(this);img.setBackground(rounded(PANEL2,8,0));img.setClipToOutline(true);
        TextView placeholder=text(i.kind==Content.Kind.LIVE?"TV":i.kind==Content.Kind.SERIES?"SERIE":"FILM",14,MUTED,true);placeholder.setGravity(Gravity.CENTER);
        img.addView(placeholder,new FrameLayout.LayoutParams(-1,-1));
        ImageView art=new ImageView(this);art.setScaleType(live?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);img.addView(art,new FrameLayout.LayoutParams(-1,-1));Art.load(art,i.image,400,600);
        add(t,img,-1,live?90:(int)(width*1.35),5);
        TextView title=text(i.title,tv?16:14,TEXT,true);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);add(t,title,-1,-2,3);
        TextView group=text(i.group,12,MUTED,false);group.setMaxLines(1);group.setEllipsize(android.text.TextUtils.TruncateAt.END);add(t,group,-1,-2,0);
        long pos=store.position(i.key()),dur=store.duration(i.key());
        if(pos>0&&dur>0){ProgressBar p=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);p.setMax(100);p.setProgress((int)Math.min(100,pos*100/dur));add(t,p,-1,5,0);}
        t.setContentDescription(i.title+", "+i.group);t.setOnClickListener(v->showDetail(i));return t;
    }
    void row(String title,List<Content> list,boolean live,Runnable all) {
        if(list.isEmpty())return;
        LinearLayout line=horizontal();TextView name=text(title,22,TEXT,true);line.addView(name,new LinearLayout.LayoutParams(0,-2,1));beside(line,button("Alle",all,false),-2,-2);add(body,line,-1,-2,8);
        HorizontalScrollView s=new HorizontalScrollView(this);s.setHorizontalScrollBarEnabled(false);LinearLayout r=horizontal();r.setGravity(Gravity.TOP);
        int width=tv?160:120;
        for(int n=0;n<Math.min(14,list.size());n++)beside(r,tile(list.get(n),live,width),width,-2);
        s.addView(r);add(body,s,-1,-2,20);
    }
    void grid(List<Content> list,boolean live) {
        if(list.isEmpty()){message("Keine passenden Inhalte vorhanden.");return;}
        int pages=(list.size()+PAGE_SIZE-1)/PAGE_SIZE;page=Math.max(0,Math.min(page,pages-1));int start=page*PAGE_SIZE,end=Math.min(start+PAGE_SIZE,list.size());
        if(live) {
            for(int n=start;n<end;n++) {
                Content i=list.get(n);LinearLayout r=horizontal();r.setPadding(dp(10),dp(8),dp(10),dp(8));r.setBackground(focusBackground(PANEL,8));r.setFocusable(true);r.setClickable(true);
                ImageView im=new ImageView(this);im.setScaleType(ImageView.ScaleType.FIT_CENTER);Art.load(im,i.image,160,100);beside(r,im,65,46);
                LinearLayout words=vertical();add(words,text(i.title,17,TEXT,true),-1,-2,0);add(words,text(i.group,12,MUTED,false),-1,-2,0);r.addView(words,new LinearLayout.LayoutParams(0,-2,1));r.setOnClickListener(v->showDetail(i));add(body,r,-1,-2,6);
            }
        } else {
            int w=(int)(getResources().getDisplayMetrics().widthPixels/getResources().getDisplayMetrics().density)-(tv?76:28);
            int cols=Math.max(2,Math.min(tv?7:4,w/(tv?164:128)));
            int width=(w-8*(cols-1))/cols;
            for(int n=start;n<end;) {
                LinearLayout r=horizontal();r.setGravity(Gravity.TOP);
                for(int c=0;c<cols&&n<end;c++,n++) {LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.rightMargin=c==cols-1?0:dp(8);r.addView(tile(list.get(n),list.get(n).kind==Content.Kind.LIVE,width),lp);}
                int remainder=(n-start)%cols; if(n==end&&remainder!=0)for(int c=remainder;c<cols;c++)r.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
                add(body,r,-1,-2,10);
            }
        }
        LinearLayout controls=horizontal();
        if(page>0)beside(controls,button("Zurück",()->{page--;render();},false),-2,-2);
        beside(controls,text((page+1)+" / "+pages,14,MUTED,false),-2,-2);
        if(page+1<pages)beside(controls,button("Weiter",()->{page++;render();},false),-2,-2);
        add(body,controls,-1,-2,10);
    }
    void showDetail(Content i) {
        detail=true;setup=false;displayedDetail=i;selectedSeason="Alle";
        int request=++generation;
        Content.Details initial=new Provider.DetailsBuilder(null,i).d;
        if(i.kind==Content.Kind.SERIES&&localSeries.containsKey(i.id))initial.episodes.addAll(localSeries.get(i.id));
        detailData=initial;drawDetail(i,initial,i.kind==Content.Kind.SERIES&&provider.type==Provider.Type.XTREAM?"Staffeln werden geladen …":"");
        if(provider.type==Provider.Type.XTREAM&&(i.kind==Content.Kind.MOVIE||i.kind==Content.Kind.SERIES))worker.execute(()->{
            try {Content.Details d=provider.details(i);ui.post(()->{if(request==generation&&!isFinishing()){detailData=d;drawDetail(i,d,"");}});}
            catch(Exception e){ui.post(()->{if(request==generation&&!isFinishing())drawDetail(i,initial,"Details des Anbieters waren nicht verfügbar.");});}
        });
    }
    void drawDetail(Content i,Content.Details d,String status) {
        detail=true;shell(true);
        add(body,button("‹  Zurück zur Übersicht",()->{generation++;render();},false),-2,-2,10);
        LinearLayout hero=vertical();hero.setBackground(rounded(PANEL,14,0));hero.setClipToOutline(true);
        ImageView image=new ImageView(this);image.setBackgroundColor(PANEL2);image.setScaleType(ImageView.ScaleType.FIT_CENTER);Art.load(image,d.image,1000,600);
        add(hero,image,-1,tv?225:205,0);LinearLayout info=vertical();info.setPadding(dp(18),dp(16),dp(18),dp(16));
        add(info,text(d.title,28,TEXT,true),-1,-2,7);
        String meta=String.join("  ·  ",java.util.Arrays.asList(i.group,d.year,d.rating.isEmpty()?"":"Bewertung "+d.rating,d.duration).stream().filter(v->!v.isEmpty()).toArray(String[]::new));
        add(info,text(meta,14,ACCENT,false),-1,-2,12);
        if(!d.description.isEmpty())add(info,text(d.description,16,TEXT,false),-1,-2,16);
        if(i.kind!=Content.Kind.SERIES) {
            String label=store.position(i.key())>0?"Fortsetzen":"▶  Abspielen";
            add(info,button(label,()->play(Collections.singletonList(i),0),true),-1,-2,8);
            if(store.position(i.key())>0)add(info,button("Von Anfang an",()->{store.progress(i.key(),0,store.duration(i.key()));play(Collections.singletonList(i),0);},false),-1,-2,8);
        }
        add(info,button(store.favorite(i.key())?"★  Aus Favoriten entfernen":"☆  Zu Favoriten",()->{store.favorite(i.key(),!store.favorite(i.key()));drawDetail(i,d,status);},false),-1,-2,8);
        add(hero,info,-1,-2,0);add(body,hero,-1,-2,18);
        if(!status.isEmpty())message(status);
        if(i.kind==Content.Kind.SERIES) {
            if(d.episodes.isEmpty()){if(status.isEmpty())message("Keine Episoden vom Anbieter verfügbar.");}
            else {for(int ep=0;ep<d.episodes.size();ep++){if(store.position(d.episodes.get(ep).key())>0){final int resume=ep;add(body,button("▶  Fortsetzen: "+d.episodes.get(ep).title,()->play(d.episodes,resume),true),-1,-2,10);break;}}episodes(d.episodes,i,d);}
        }
        if(i.kind==Content.Kind.LIVE) {
            add(body,text("TV-Programm",22,TEXT,true),-1,-2,5);
            add(body,button("Programm laden",()->showPrograms(i),false),-1,-2,10);
            message("Programmzeiten hängen vom Anbieter und dessen EPG ab.");
            List<Content> live=kind(Content.Kind.LIVE);int index=live.indexOf(i);
            if(index>=0&&live.size()>1) {
                LinearLayout r=horizontal();if(index>0)beside(r,button("‹ Vorheriger Sender",()->showDetail(live.get(index-1)),false),-2,-2);
                if(index+1<live.size())beside(r,button("Nächster Sender ›",()->showDetail(live.get(index+1)),false),-2,-2);add(body,r,-1,-2,8);
            }
        }
    }
    void episodes(List<Content> list,Content i,Content.Details d) {
        TreeSet<Integer> set=new TreeSet<>();for(Content e:list)set.add(e.season);
        List<String> options=new ArrayList<>();options.add("Alle");for(int s:set)options.add(s==0?"Andere":"Staffel "+s);
        add(body,button(selectedSeason.equals("Alle")?"Alle Staffeln":selectedSeason,()->new AlertDialog.Builder(this).setTitle("Staffel wählen").setItems(options.toArray(new String[0]),(dialog,n)->{selectedSeason=options.get(n);drawDetail(i,d,"");}).show(),false),-1,-2,12);
        for(int n=0;n<list.size();n++) {
            Content e=list.get(n);String season=e.season==0?"Andere":"Staffel "+e.season;
            if(!selectedSeason.equals("Alle")&&!selectedSeason.equals(season))continue;
            final int index=n;
            LinearLayout episode=horizontal();episode.setPadding(dp(10),dp(10),dp(10),dp(10));episode.setBackground(focusBackground(PANEL,9));episode.setClickable(true);episode.setFocusable(true);
            ImageView image=new ImageView(this);image.setScaleType(ImageView.ScaleType.CENTER_CROP);image.setBackgroundColor(PANEL2);Art.load(image,e.image,260,150);beside(episode,image,112,65);
            LinearLayout words=vertical();add(words,text((e.episode>0?"S"+e.season+" E"+e.episode+"  ":"")+e.title,16,TEXT,true),-1,-2,4);
            add(words,text(store.position(e.key())>0?"Fortsetzen":e.duration.isEmpty()?"Abspielen":e.duration,13,MUTED,false),-1,-2,0);episode.addView(words,new LinearLayout.LayoutParams(0,-2,1));
            episode.setOnClickListener(v->play(list,index));add(body,episode,-1,-2,8);
        }
    }
    void showPrograms(Content item) {
        final int request=generation;ProgressDialog dialog=new ProgressDialog(this);dialog.setMessage("Programm wird geladen …");dialog.setCancelable(true);dialog.show();
        worker.execute(()->{
            List<Content.Program> p;try{p=provider.programs(item,catalog.epgUrl);}catch(Exception e){p=Collections.emptyList();}
            final List<Content.Program> result=p;
            ui.post(()->{if(isFinishing()||request!=generation||!dialog.isShowing()){dialog.dismiss();return;}dialog.dismiss();StringBuilder b=new StringBuilder();
                for(Content.Program program:result)b.append(program.time).append("\n").append(program.title).append("\n").append(program.description).append("\n\n");
                new AlertDialog.Builder(this).setTitle("Programm · "+item.title).setMessage(result.isEmpty()?"Kein EPG für diesen Sender verfügbar.":b.toString()).setPositiveButton("Schließen",null).show();
            });
        });
    }
    void play(List<Content> list,int index) {
        Content item=list.get(index);
        if(item.kind==Content.Kind.LIVE){List<Content> all=kind(Content.Kind.LIVE);int found=all.indexOf(item);if(found>=0){list=all;index=found;}}if(!Network.webUrl(item.url)){toast("Keine gültige Stream-Adresse vorhanden.");return;}
        Intent intent=new Intent(this,PlayerActivity.class);
        // Keep queue in-process; single-item intent fallback for Android process recreation.
        PlayerActivity.setQueue(list,index);
        if(item.kind==Content.Kind.EPISODE&&displayedDetail!=null&&displayedDetail.kind==Content.Kind.SERIES)intent.putExtra("seriesKey",displayedDetail.key());
        intent.putExtra("url",item.url).putExtra("key",item.key()).putExtra("title",item.title).putExtra("live",item.kind==Content.Kind.LIVE);
        startActivity(intent);
    }
    @Override public void onBackPressed() {
        generation++;
        if(loading){cancelImport();loading=false;showSetup(provider!=null);}
        else if(setup&&provider!=null&&!items.isEmpty())render();
        else if(detail){detail=false;render();}
        else if(!"Start".equals(tab)&&!setup)select("Start");
        else super.onBackPressed();
    }
}

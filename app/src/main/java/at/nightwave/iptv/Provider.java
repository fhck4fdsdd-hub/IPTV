package at.nightwave.iptv;

import android.content.Context;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;

final class Provider {
    enum Type { XTREAM, M3U_URL, M3U_FILE }
    final Type type; final String address, username, password;
    Provider(Type type,String address,String username,String password) {
        this.type=type; this.address=address.trim(); this.username=username.trim(); this.password=password;
    }
    JSONObject json() throws JSONException { return new JSONObject().put("type",type.name()).put("address",address).put("user",username).put("pass",password); }
    static Provider from(JSONObject j) throws JSONException { return new Provider(Type.valueOf(j.getString("type")),j.getString("address"),j.optString("user"),j.optString("pass")); }
    String base() {
        String s=address;
        while(s.endsWith("/")) s=s.substring(0,s.length()-1);
        for(String suffix:new String[]{"/player_api.php","/get.php","/xmltv.php"}) if(s.endsWith(suffix)) s=s.substring(0,s.length()-suffix.length());
        return s;
    }
    String api(String action) { return base()+"/player_api.php?username="+Network.encode(username)+"&password="+Network.encode(password)+(action.isEmpty()?"":"&action="+action); }
    String stream(String type,String id,String ext) {
        return base()+"/"+type+"/"+Network.segment(username)+"/"+Network.segment(password)+"/"+Network.segment(id)+"."+Network.segment(ext);
    }
    Content.Catalog load(Context ctx,Network.ImportSession session) throws Exception {
        session.check();
        if(type!=Type.XTREAM) {
            InputStream source=type==Type.M3U_URL?Network.open(address,session,"M3U-Liste"):ctx.getContentResolver().openInputStream(Uri.parse(address));
            if(source==null)throw new IOException("Datei nicht verfügbar. Bitte erneut auswählen.");
            String base=source instanceof Network.Response?((Network.Response)source).effectiveUrl:"";
            if(type==Type.M3U_FILE)session.report("M3U-Datei wird gelesen …",0,-1);
            try(InputStream raw=source; Reader r=new InputStreamReader(Network.catalog(raw),StandardCharsets.UTF_8)) {
                return M3uParser.parse(r,base,M3uParser.deviceEntryLimit());
            }
        }
        JSONObject login=new JSONObject(Network.text(api(""),2*1024*1024,session,"Xtream-Anmeldung"));
        JSONObject ui=login.optJSONObject("user_info");
        if(ui==null||!"1".equals(ui.optString("auth")))throw new IOException("Anmeldung fehlgeschlagen. Zugangsdaten prüfen.");
        String status=ui.optString("status");
        if(!status.isEmpty()&&!status.equalsIgnoreCase("Active"))throw new IOException("Das Anbieterkonto ist nicht aktiv.");
        Content.Catalog c=new Content.Catalog();
        loadKind(c,Content.Kind.LIVE,"get_live_categories","get_live_streams","stream_id",session,"Live-TV");
        loadKind(c,Content.Kind.MOVIE,"get_vod_categories","get_vod_streams","stream_id",session,"Filme");
        loadKind(c,Content.Kind.SERIES,"get_series_categories","get_series","series_id",session,"Serien");
        session.check();
        if(c.items.isEmpty()&&!c.warnings.isEmpty())throw new IOException("Der Anbieter konnte keine Inhalte laden. "+c.warnings.get(0));
        return c;
    }
    void loadKind(Content.Catalog c,Content.Kind kind,String categoryAction,String listAction,String idKey,Network.ImportSession session,String label) throws IOException {
        session.check();
        Map<String,String> groups=new HashMap<>();
        try {
            JSONArray a=new JSONArray(Network.text(api(categoryAction),50*1024*1024,session,label+"-Kategorien"));
            for(int i=0;i<a.length();i++) {
                JSONObject o=a.optJSONObject(i); if(o!=null) groups.put(o.optString("category_id"),o.optString("category_name"));
            }
        } catch(Exception ignored) {session.check();}
        try {
            try(InputStream raw=Network.open(api(listAction),session,label);
                android.util.JsonReader json=new android.util.JsonReader(new InputStreamReader(Network.catalog(raw),StandardCharsets.UTF_8))) {
                int limit=M3uParser.deviceEntryLimit();
                json.beginArray();
                while(json.hasNext()) {
                    session.check();
                    if(c.items.size()>=limit||(c.items.size()>0&&c.items.size()%512==0&&M3uParser.memoryTight())) {
                        c.warnings.add("Speichergrenze erreicht. "+c.items.size()+" Einträge geladen; die Liste ist nicht vollständig.");
                        return;
                    }
                    if(json.peek()!=android.util.JsonToken.BEGIN_OBJECT){json.skipValue();continue;}
                    Map<String,String> o=new HashMap<>();
                    json.beginObject();
                    while(json.hasNext()){
                        String k=json.nextName();
                        android.util.JsonToken token=json.peek();
                        if((k.equals(idKey)||k.equals("container_extension")||k.equals("cover")||k.equals("stream_icon")||k.equals("name")||k.equals("category_id")||k.equals("epg_channel_id")||k.equals("plot")||k.equals("releaseDate")||k.equals("added")||k.equals("rating_5based")||k.equals("rating")||k.equals("duration"))
                           &&(token==android.util.JsonToken.STRING||token==android.util.JsonToken.NUMBER))o.put(k,json.nextString());
                        else json.skipValue();
                    }
                    json.endObject();
                    String id=o.getOrDefault(idKey,""); if(id.isEmpty()) continue;
                    String ext=o.getOrDefault("container_extension",""); if(ext.isEmpty()) ext=kind==Content.Kind.LIVE?"ts":"mp4";
                    String art=o.getOrDefault(kind==Content.Kind.SERIES?"cover":"stream_icon","");
                    String url=kind==Content.Kind.SERIES?"":stream(kind==Content.Kind.LIVE?"live":"movie",id,ext);
                    if(Content.ratingValue(o.get("rating"))==0 && Content.ratingValue(o.get("rating_5based"))>0)
                        o.put("rating",Double.toString(2*Content.ratingValue(o.get("rating_5based"))));
                    c.items.add(new Content(kind,id,o.getOrDefault("name",""),groups.get(o.getOrDefault("category_id","")),art,url,
                        o.getOrDefault("epg_channel_id",""),o.getOrDefault("plot",""),o.getOrDefault("releaseDate",""),o.getOrDefault("rating",""),o.getOrDefault("duration",""),0,0,Content.timestamp(o.get("added"))));
                }
                json.endArray();
            }
        } catch(Exception e) {session.check();c.warnings.add(label+": "+Network.errorMessage(e));}
    }
    JSONArray array(String action) throws Exception { return new JSONArray(Network.text(api(action),50*1024*1024)); }
    static String str(JSONObject obj,String k) { if(obj==null||obj.isNull(k)) return ""; String s=obj.optString(k,""); return "null".equalsIgnoreCase(s)?"":s; }
    DetailsBuilder detailFields(JSONObject o,Content item) {
        return new DetailsBuilder(o,item);
    }
    static final class DetailsBuilder {
        final Content.Details d=new Content.Details();
        DetailsBuilder(JSONObject o,Content item) {
            d.title=item.title; d.image=first(str(o,"movie_image"),str(o,"cover"),item.image);
            JSONArray backdrop=o==null?null:o.optJSONArray("backdrop_path");
            if(backdrop!=null && backdrop.length()>0) d.image=first(backdrop.optString(0),d.image);
            d.description=first(str(o,"plot"),str(o,"description"),item.description);
            d.year=first(str(o,"releasedate"),str(o,"releaseDate"),str(o,"year"),item.year);
            d.rating=first(str(o,"rating"),item.rating);
            d.duration=first(str(o,"duration"),item.duration);
        }
    }
    static String first(String... values) { for(String s:values) if(s!=null&&!s.trim().isEmpty()) return s; return ""; }
    Content.Details details(Content item) throws Exception {
        if(type!=Type.XTREAM) return detailFields(null,item).d;
        if(item.kind==Content.Kind.MOVIE) {
            JSONObject r=new JSONObject(Network.text(api("get_vod_info&vod_id="+Network.encode(item.id)),4*1024*1024));
            return detailFields(r.optJSONObject("info"),item).d;
        }
        if(item.kind!=Content.Kind.SERIES) return detailFields(null,item).d;
        JSONObject r=new JSONObject(Network.text(api("get_series_info&series_id="+Network.encode(item.id)),12*1024*1024));
        Content.Details d=detailFields(r.optJSONObject("info"),item).d;
        JSONObject seasons=r.optJSONObject("episodes");
        if(seasons!=null) {
            Iterator<String> keys=seasons.keys();
            while(keys.hasNext()) {
                String k=keys.next(); JSONArray episodes=seasons.optJSONArray(k); if(episodes==null) continue;
                for(int i=0;i<episodes.length();i++) {
                    JSONObject e=episodes.optJSONObject(i); if(e==null) continue;
                    String id=str(e,"id"); if(id.isEmpty()) continue;
                    JSONObject info=e.optJSONObject("info"); int season=e.optInt("season",safeInt(k)); int episode=e.optInt("episode_num",i+1);
                    d.episodes.add(new Content(Content.Kind.EPISODE,id,first(str(e,"title"),"Folge "+episode),item.title,
                        first(str(info,"movie_image"),item.image),stream("series",id,first(str(e,"container_extension"),"mp4")),"",str(info,"plot"),
                        "",str(info,"rating"),str(info,"duration"),season,episode));
                }
            }
        }
        d.episodes.sort(Comparator.comparingInt((Content i)->i.season).thenComparingInt(i->i.episode));
        return d;
    }
    static int safeInt(String s) { try{return Integer.parseInt(s);}catch(Exception e){return 0;} }
    static String decode(String s) {
        try { String t=new String(android.util.Base64.decode(s,android.util.Base64.DEFAULT),StandardCharsets.UTF_8);
            return t.indexOf('\uFFFD')>=0?s:t; } catch(Exception e) { return s; }
    }
    // Share a recent XMLTV download between channel switches. Under memory
    // pressure the VM can reclaim it without waiting for the next tune.
    private java.lang.ref.SoftReference<byte[]> guideData=new java.lang.ref.SoftReference<>(null);
    private String guideUrl="";
    private long guideTime;
    private synchronized byte[] xmlGuide(String url) throws IOException {
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
        byte[] cached=guideData.get();
        if(cached!=null && url.equals(guideUrl) && android.os.SystemClock.elapsedRealtime()-guideTime<300000)return cached;
        byte[] data=Network.bytes(url,32*1024*1024);
        guideData=new java.lang.ref.SoftReference<>(data);
        guideUrl=url;
        guideTime=android.os.SystemClock.elapsedRealtime();
        return data;
    }
    private Guide index;
    private String indexedUrl="";
    private long indexTime;
    private final Map<String,String> shortTitles=new HashMap<>();
    private static long epgTime(JSONObject e,String field,String fallback){
        long t=Content.timestamp(e.optString(field));
        if(t>0)return t*1000;
        try{return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.US).parse(e.optString(fallback)).getTime();}
        catch(Exception ignored){return 0;}
    }
    synchronized String currentTitle(Content item,String url)throws Exception{
        long now=System.currentTimeMillis();
        if(now-indexTime>=60000 || !indexedUrl.equals(url)){
            indexTime=now;indexedUrl=url;index=null;shortTitles.clear();
        }
        if(type!=Type.XTREAM){
            if(url.isEmpty())return "";
            if(index==null){
                try(InputStream input=Network.unzipIfNeeded(xmlGuide(url))){
                    index=Guide.parse(input,now);
                }
            }
            return index.lookup(item);
        }
        if(shortTitles.containsKey(item.id))return shortTitles.get(item.id);
        String title="";
        JSONArray entries=shortGuide(item);
        for(int i=0;i<entries.length();i++){
            JSONObject e=entries.optJSONObject(i);if(e==null)continue;
            long from=epgTime(e,"start_timestamp","start"),to=epgTime(e,"stop_timestamp","end");
            if(to==0)to=epgTime(e,"end_timestamp","stop");
            if(e.optInt("now_playing")==1 || from>0 && from<=now && now<to){
                title=Guide.label(from,to,decode(str(e,"title")));break;
            }
            if(i==0 && (from==0 || to==0))title="Programm  ·  "+decode(str(e,"title"));
            if(title.isEmpty() && from>now)title="Danach  ·  "+Guide.label(from,to,decode(str(e,"title")));
        }
        shortTitles.put(item.id,title);
        return title;
    }
    private JSONArray shortGuide(Content item)throws Exception{
        JSONObject r=new JSONObject(Network.text(api("get_short_epg&stream_id="+Network.encode(item.id)+"&limit=8"),4*1024*1024));
        JSONArray a=r.optJSONArray("epg_listings");return a==null?new JSONArray():a;
    }
    List<Content.Program> programs(Content item, String epgUrl) throws Exception {
        List<Content.Program> p=new ArrayList<>();
        if(type==Type.XTREAM) {
            JSONArray a=shortGuide(item);
            for(int i=0;i<a.length();i++) {
                JSONObject e=a.optJSONObject(i); if(e==null) continue;
                p.add(new Content.Program(decode(str(e,"title")),str(e,"start")+" - "+str(e,"end"),decode(str(e,"description"))));
            }
            return p;
        }
        if(epgUrl.isEmpty()||item.epgId.isEmpty()) return p;
        byte[] b=xmlGuide(epgUrl);
        try(InputStream in=Network.unzipIfNeeded(b)) {
            XmlPullParser x=Xml.newPullParser(); x.setInput(in,"UTF-8");
            String title="",description="",start="",stop=""; boolean wanted=false;
            long now=System.currentTimeMillis();
            int event;
            while((event=x.next())!=XmlPullParser.END_DOCUMENT && p.size()<12) {
                if(Thread.currentThread().isInterrupted())break;
                if(event==XmlPullParser.START_TAG) {
                    if("programme".equals(x.getName())) {
                        wanted=item.epgId.equals(x.getAttributeValue(null,"channel"));
                        start=Content.clean(x.getAttributeValue(null,"start")); stop=Content.clean(x.getAttributeValue(null,"stop"));
                        title=""; description="";
                        if(wanted && (xmlTimestamp(stop)<=now))wanted=false;
                    } else if(wanted&&"title".equals(x.getName())) title=x.nextText();
                    else if(wanted&&"desc".equals(x.getName())) description=x.nextText();
                } else if(event==XmlPullParser.END_TAG && "programme".equals(x.getName())) {
                    if(wanted) p.add(new Content.Program(title,localTime(start)+" – "+localTime(stop),description));
                    wanted=false;
                }
            }
        }
        return p;
    }
    static long xmlTimestamp(String s) {
        try {return new SimpleDateFormat("yyyyMMddHHmmss Z",Locale.US).parse(s).getTime();}
        catch(Exception e) {try{return new SimpleDateFormat("yyyyMMddHHmmss",Locale.US).parse(s).getTime();}catch(Exception ignored){return 0;}}
    }
    static String localTime(String s) { long t=xmlTimestamp(s); return t==0?s:new SimpleDateFormat("dd.MM. HH:mm",Locale.GERMANY).format(new Date(t)); }
}

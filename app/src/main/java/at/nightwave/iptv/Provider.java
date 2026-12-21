package at.nightwave.iptv;

import android.content.Context;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

import java.util.*;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;

final class Provider {
    enum Type { XTREAM, M3U_URL, M3U_FILE }
    CatalogCache cache;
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
        loadKind(c,Content.Kind.MOVIE,"get_vod_categories","get_vod_streams","stream_id",session,Labels.display("Filme"));
        loadKind(c,Content.Kind.SERIES,"get_series_categories","get_series","series_id",session,Labels.display("Serien"));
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
                        if((k.equals("tv_archive_duration")||k.equals("tv_archive")||k.equals(idKey)||k.equals("container_extension")||k.equals("cover")||k.equals("stream_icon")||k.equals("name")||k.equals("category_id")||k.equals("epg_channel_id")||k.equals("plot")||k.equals("releaseDate")||k.equals("added")||k.equals("rating_5based")||k.equals("rating")||k.equals("duration"))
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
                    if(kind==Content.Kind.LIVE && "1".equals(o.get("tv_archive")))
                        c.items.get(c.items.size()-1).archiveDays=(int)Math.min(30,Content.timestamp(o.get("tv_archive_duration")));
                }
                json.endArray();
            }
        } catch(Exception e) {session.check();c.warnings.add(label+": "+Labels.error(e));}
    }
    JSONArray array(String action) throws Exception { return new JSONArray(Network.text(api(action),50*1024*1024)); }
    static String str(JSONObject obj,String k) { if(obj==null||obj.isNull(k)) return ""; String s=obj.optString(k,""); return "null".equalsIgnoreCase(s)?"":s; }
    DetailsBuilder detailFields(JSONObject o,Content item) {
        return new DetailsBuilder(o,item);
    }
    static final class DetailsBuilder {
        final Content.Details d=new Content.Details();
        DetailsBuilder(JSONObject o,Content item) {
            d.cast=first(str(o,"cast"),str(o,"actors"));d.genre=str(o,"genre");
            d.age=first(str(o,"age"),str(o,"mpaa_rating"));d.director=str(o,"director");
            d.trailer=first(str(o,"youtube_trailer"),str(o,"youtube"));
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
                    Content entry=new Content(Content.Kind.EPISODE,id,first(str(e,"title"),"Folge "+episode),item.title,
                        first(str(info,"movie_image"),item.image),stream("series",id,first(str(e,"container_extension"),"mp4")),"",str(info,"plot"),
                        "",str(info,"rating"),first(str(info,"duration"),str(e,"duration")),season,episode);
                    EpisodeMarks.read(entry,e);
                    EpisodeMarks.read(entry,info);
                    d.episodes.add(entry);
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
    private static final class Snapshot {
        final String url;
        final Guide guide;
        final long loaded;
        Snapshot(String url,Guide guide){this.url=url;this.guide=guide;loaded=System.currentTimeMillis();}
    }
    private volatile Snapshot snapshot;
    private String indexedUrl="";
    private long failedUntil;
    private final Map<String,List<Content.Program>> schedules=new LinkedHashMap<>();
    private long cacheTime;
    private final Map<String,java.util.concurrent.FutureTask<List<Content.Program>>> requests=new HashMap<>();
    private static final java.time.format.DateTimeFormatter XTREAM_DATE=
        java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss",Locale.ROOT);
    private static long epgTime(JSONObject e,String field,String fallback){
        long t=Content.timestamp(e.optString(field));
        if(t>0)return t*1000;
        try{return java.time.LocalDateTime.parse(e.optString(fallback),XTREAM_DATE).atZone(AppTime.zone()).toInstant().toEpochMilli();}
        catch(Exception ignored){return 0;}
    }
    String currentTitle(Content item,String url)throws Exception{
        return Guide.summary(programs(item,url),System.currentTimeMillis());
    }
    static List<Content.Program> xtreamPrograms(JSONArray entries,long now){
        List<Content.Program> list=new ArrayList<>();
        for(int i=0;i<entries.length();i++){
            JSONObject e=entries.optJSONObject(i);if(e==null)continue;
            long from=epgTime(e,"start_timestamp","start"),to=epgTime(e,"stop_timestamp","end");
            if(to==0)to=epgTime(e,"end_timestamp","stop");
            if(to<=from && i+1<entries.length() && entries.optJSONObject(i+1)!=null)
                to=epgTime(entries.optJSONObject(i+1),"start_timestamp","start");
            if(to>0 && to<=now)continue;
            String title=decode(str(e,"title"));
            if(!title.isEmpty())list.add(new Content.Program(title,from,to,decode(str(e,"description")),str(e,"category")));
        }
        list.sort(Comparator.comparingLong(p->p.start));
        return list;
    }
    List<Content.Program> shortGuide(Content item,long now)throws Exception{
        java.util.concurrent.FutureTask<List<Content.Program>> task;
        boolean owner;
        synchronized(schedules){
            if(now-cacheTime>300000){schedules.clear();cacheTime=now;}
            if(schedules.containsKey(item.id))return schedules.get(item.id);
            task=requests.get(item.id);
            owner=task==null;
            if(owner){
                task=new java.util.concurrent.FutureTask<>(()->fetchShort(item,now));
                requests.put(item.id,task);
            }
        }
        try{
            if(owner)task.run();
            return task.get();
        }catch(java.util.concurrent.ExecutionException error){
            Throwable cause=error.getCause();
            if(cause instanceof Exception)throw (Exception)cause;
            throw new IllegalStateException(cause);
        }finally{
            if(owner)synchronized(schedules){requests.remove(item.id);}
        }
    }
    private List<Content.Program> fetchShort(Content item,long now)throws Exception{
        String endpoint=api("get_short_epg&stream_id="+Network.encode(item.id)+"&limit=24");
        JSONObject response=new JSONObject(Network.text(endpoint,4*1024*1024));
        JSONArray data=response.optJSONArray("epg_listings");
        List<Content.Program> entries=data==null?Collections.emptyList():xtreamPrograms(data,now);
        synchronized(schedules){
            if(schedules.size()>=128)schedules.remove(schedules.keySet().iterator().next());
            schedules.put(item.id,entries);
        }
        return entries;
    }
    private synchronized Guide xml(String url,long now)throws Exception{
        if(url.equals(indexedUrl)){
            if(snapshot!=null && now-snapshot.loaded<1800000)return snapshot.guide;
            if(now<failedUntil)throw new IOException("EPG nicht erreichbar");
        }
        indexedUrl=url;snapshot=null;failedUntil=0;
        if(cache!=null){
            Guide saved=cache.readGuide(url,now);
            if(saved!=null){snapshot=new Snapshot(url,saved);return saved;}
        }
        try(InputStream input=Network.catalog(Network.open(url))){
            Guide index=Guide.parse(input,now);
            snapshot=new Snapshot(url,index);
            if(cache!=null)cache.saveGuide(url,index);
            failedUntil=0;return index;
        }catch(Exception e){
            if(!Thread.currentThread().isInterrupted())failedUntil=now+60000;
            throw e;
        }
    }
    private String xmlUrl(String url){
        return type==Type.XTREAM && url.isEmpty()?
            base()+"/xmltv.php?username="+Network.encode(username)+"&password="+Network.encode(password):url;
    }
    List<Content.Program> archive(Content channel,long now)throws Exception{
        if(type!=Type.XTREAM||channel.archiveDays<=0)return Collections.emptyList();
        JSONObject body=new JSONObject(Network.text(api("get_simple_data_table")+"&stream_id="+Network.encode(channel.id),6*1024*1024));
        List<Content.Program> list=xtreamPrograms(body.getJSONArray("epg_listings"),now-channel.archiveDays*86400000L);
        list.removeIf(p->p.start<now-channel.archiveDays*86400000L||p.end>now||p.end<=p.start);
        Collections.reverse(list);return list;
    }
    Content replay(Content channel,Content.Program p){
        String minute=java.time.Instant.ofEpochMilli(p.start).atZone(AppTime.zone()).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm",Locale.ROOT));
        String url=base()+"/timeshift/"+Network.segment(username)+"/"+Network.segment(password)+"/"+((p.end-p.start+59999)/60000)+"/"+minute+"/"+Network.segment(channel.id)+".ts";
        return new Content(Content.Kind.MOVIE,"archive-"+channel.id+"-"+p.start,p.title,channel.title,channel.image,url,"",p.description,"","","",0,0);
    }
    Guide schedule(String url)throws Exception{
        String resolved=xmlUrl(url);
        return resolved.isEmpty()?null:xml(resolved,System.currentTimeMillis());
    }
    List<Content.Program> programs(Content item,String url)throws Exception{
        long now=System.currentTimeMillis();
        if(type==Type.XTREAM && url.isEmpty()){
            Snapshot ready=snapshot;
            if(ready!=null && now-ready.loaded<1800000 && ready.url.equals(xmlUrl(url))){
                List<Content.Program> entries=ready.guide.list(item);
                for(Content.Program p:entries)if(p.current(now))return entries;
            }
            try{
                List<Content.Program> result=shortGuide(item,now);
                if(!result.isEmpty())return result;
            }catch(IOException|JSONException ignored){}
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            url=xmlUrl(url);
        }
        return url.isEmpty()?Collections.emptyList():xml(url,now).list(item);
    }
    static long xmlTimestamp(String s){
        if(s.isEmpty())return 0;
        try{
            String date=s.trim();
            int split=date.indexOf(' ');
            String digits=split<0?date:date.substring(0,split);
            String zone=split<0?"+0000":date.substring(split+1).trim().replace(":","");
            if(digits.length()==12)digits+="00";
            return java.time.OffsetDateTime.parse(digits+" "+zone,XML_DATE).toInstant().toEpochMilli();
        }catch(Exception ignored){return 0;}
    }
    private static final java.time.format.DateTimeFormatter XML_DATE=
        java.time.format.DateTimeFormatter.ofPattern("uuuuMMddHHmmss XX",Locale.ROOT);
}

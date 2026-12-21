package at.nightwave.iptv;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;
import org.json.*;

final class Fixtures {
    private static final OkHttpClient client=new OkHttpClient.Builder()
        .callTimeout(5,TimeUnit.SECONDS).followRedirects(false).build();
    private static final Map<String,List<Fixtures>> days=new HashMap<>();
    private static final ExecutorService downloads=Executors.newFixedThreadPool(3);
    private static long expires;
    final String id,league,home,away,homeBadge,awayBadge,venue;
    final LocalDate day;
    final ZonedDateTime kickoff;
    final boolean darts;
    String score="";
    boolean live;
    private static String score(JSONObject c){String v=field(c,"score");return v.matches("[0-9]{1,3}")?v:"";}
    static String teamKey(String team){return "team."+Store.hash(team.toLowerCase(Locale.ROOT));}
    static boolean match(String team,String title){
        String lower=title.toLowerCase(Locale.ROOT);
        for(String word:team.toLowerCase(Locale.ROOT).split("[^\\p{L}]+"))
            if(word.length()>=4&&!Arrays.asList("city","united","club","real","sport","dynamo").contains(word)&&lower.contains(word))return true;
        return team.length()>=3&&lower.contains(team.toLowerCase(Locale.ROOT));
    }
    private static String field(JSONObject obj,String key){
        return obj.isNull(key)?"":obj.optString(key).trim();
    }
    private static String badge(JSONObject obj,String key){
        String url=field(obj,key);
        return url.startsWith("https://r2.thesportsdb.com/images/media/team/badge/")?url+"/tiny":"";
    }
    private Fixtures(JSONObject obj,ZoneId zone){
        id=field(obj,"idEvent");
        darts="Darts".equalsIgnoreCase(field(obj,"strSport"));
        league=field(obj,"strLeague");
        venue=field(obj,"strVenue");
        String team=field(obj,"strHomeTeam");
        home=team.isEmpty()?field(obj,"strEvent"):team;
        away=field(obj,"strAwayTeam");
        homeBadge=badge(obj,"strHomeTeamBadge");awayBadge=badge(obj,"strAwayTeamBadge");
        LocalDate date=LocalDate.parse(field(obj,"dateEvent"));
        String time=field(obj,"strTime").replace("Z","");
        kickoff=time.isEmpty() || (darts && LocalTime.parse(time).equals(LocalTime.MIDNIGHT))
            ?null:date.atTime(LocalTime.parse(time)).atZone(ZoneOffset.UTC).withZoneSameInstant(zone);
        day=kickoff==null?date:kickoff.toLocalDate();
    }
    private static String logo(JSONObject team){
        String url=field(team,"logo");
        return url.startsWith("https://a.espncdn.com/i/teamlogos/soccer/")?url:"";
    }
    private Fixtures(JSONObject event,JSONObject host,JSONObject guest,ZoneId zone) throws JSONException{
        id="espn-"+event.getString("id");darts=false;
        kickoff=OffsetDateTime.parse(event.getString("date")).atZoneSameInstant(zone);
        day=kickoff.toLocalDate();
        home=field(host,"displayName");away=field(guest,"displayName");
        homeBadge=logo(host);awayBadge=logo(guest);
        JSONObject location=event.getJSONArray("competitions").getJSONObject(0).optJSONObject("venue");
        venue=location==null?"":field(location,"fullName");
        JSONObject season=event.optJSONObject("season");
        league=season==null?"":field(season,"slug").replaceFirst("^[0-9-]+","").replace('-',' ').toUpperCase(Locale.ROOT);
    }
    String source(){return id.startsWith("espn-")?"ESPN":"TheSportsDB";}
    static List<Fixtures> football(String json,ZoneId zone)throws JSONException{
        JSONArray events=new JSONObject(json).getJSONArray("events");
        List<Fixtures> result=new ArrayList<>();
        for(int i=0;i<events.length();i++)try{
            JSONObject e=events.getJSONObject(i);
            JSONObject status=e.getJSONObject("status").getJSONObject("type");
            if(!status.optString("state").matches("pre|in|post") || status.optString("name").matches(".*(POSTPONED|CANCELED|TBD).*"))continue;
            JSONObject c=e.getJSONArray("competitions").getJSONObject(0);
            if(!c.optBoolean("timeValid",true))continue;
            JSONArray teams=c.getJSONArray("competitors");
            JSONObject a=teams.getJSONObject(0),b=teams.getJSONObject(1);
            boolean host="home".equals(a.optString("homeAway"));
            Fixtures f=new Fixtures(e,(host?a:b).getJSONObject("team"),(host?b:a).getJSONObject("team"),zone);
            f.live="in".equals(status.optString("state"));
            if(f.live||"post".equals(status.optString("state"))){
                String left=score(host?a:b),right=score(host?b:a);
                String clock=field(e.getJSONObject("status"),"displayClock");
                f.score=(f.live?"LIVE "+clock:"Ende")+(!left.isEmpty()&&!right.isEmpty()?"  "+left+":"+right:"");
            }
            if(!f.home.isEmpty()&&!f.away.isEmpty())result.add(f);
        }catch(JSONException|DateTimeException malformed){/* Skip incomplete draws. */}
        return result;
    }
    private static String download(String url)throws java.io.IOException{
        Request req=new Request.Builder().url(url).build();
        try(Response response=client.newCall(req).execute()){
            if(!response.isSuccessful() || response.body()==null)throw new java.io.IOException("Sportkalender");
            return new String(Network.read(response.body().byteStream(),4000000),java.nio.charset.StandardCharsets.UTF_8);
        }
    }
    String clock(){return kickoff==null?"Offen":kickoff.format(AppTime.CLOCK);}
    static List<Fixtures> parse(String json,ZoneId zone)throws JSONException{
        JSONArray events=new JSONObject(json).optJSONArray("events");
        List<Fixtures> list=new ArrayList<>();
        if(events!=null)for(int i=0;i<events.length();i++){
            JSONObject obj=events.optJSONObject(i);
            if(obj==null || field(obj,"strStatus").matches("(?i)FT|AET|PEN|PST|CANC|ABD|finished|postponed|cancelled"))continue;
            try{
                Fixtures f=new Fixtures(obj,zone);
                if(!f.id.isEmpty() && !f.home.isEmpty())list.add(f);
            }catch(DateTimeException invalid){/* A malformed fixture must not hide the rest. */}
        }
        return list;
    }
    private static List<Fixtures> fetch(LocalDate date,String sport,String query,ZoneId zone){
        if(sport.equals("Soccer"))try{
            String url="https://site.api.espn.com/apis/site/v2/sports/soccer/all/scoreboard?dates="+date.format(DateTimeFormatter.BASIC_ISO_DATE);
            List<Fixtures> entries=football(download(url),zone);
            if(!entries.isEmpty())return entries;
        }catch(Exception unavailable){/* Try the alternative calendar. */}
        if(!Thread.currentThread().isInterrupted())try{
            return parse(download("https://www.thesportsdb.com/api/v1/json/123/eventsday.php?"+query),zone);
        }catch(Exception unavailable){/* Other days may still be available. */}
        return Collections.emptyList();
    }
    static synchronized List<Fixtures> upcoming(ZonedDateTime now){
        long tick=android.os.SystemClock.elapsedRealtime();
        if(tick>=expires){days.clear();expires=tick+120000;}
        LocalDate today=now.toLocalDate();
        Map<String,Fixtures> unique=new LinkedHashMap<>();
        LocalDate start=today.atStartOfDay(now.getZone()).withZoneSameInstant(ZoneOffset.UTC).toLocalDate();
        LocalDate end=today.plusDays(2).atStartOfDay(now.getZone()).minusSeconds(1).withZoneSameInstant(ZoneOffset.UTC).toLocalDate();
        Map<String,Future<List<Fixtures>>> pending=new LinkedHashMap<>();
        List<String> keys=new ArrayList<>();
        for(LocalDate date=start;!date.isAfter(end);date=date.plusDays(1)){
            final LocalDate day=date;
            for(String sport:new String[]{"Darts","Soccer"}){
                String query="d="+date+"&s="+sport,key=query+now.getZone();
                keys.add(key);
                if(!days.containsKey(key))pending.put(key,downloads.submit(()->fetch(day,sport,query,now.getZone())));
            }
        }
        try{
            for(Map.Entry<String,Future<List<Fixtures>>> job:pending.entrySet()){
                try{days.put(job.getKey(),job.getValue().get());}
                catch(ExecutionException unavailable){/* Keep other results. */}
            }
        }catch(InterruptedException stopped){
            for(Future<?> job:pending.values())job.cancel(true);
            Thread.currentThread().interrupt();return Collections.emptyList();
        }
        for(String key:keys)for(Fixtures f:days.getOrDefault(key,Collections.emptyList())){
            if(f.day.isBefore(today)||f.day.isAfter(today.plusDays(1)))continue;
            if(f.score.isEmpty()&&f.kickoff!=null && f.kickoff.isBefore(now))continue;
            unique.put(f.id,f);
        }
        List<Fixtures> list=new ArrayList<>(unique.values());
        list.sort(Comparator.comparing((Fixtures f)->f.day)
            .thenComparing(f->f.kickoff,Comparator.nullsLast(Comparator.naturalOrder())));
        return list;
    }
}

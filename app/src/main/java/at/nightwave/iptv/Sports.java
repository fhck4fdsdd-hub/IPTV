package at.nightwave.iptv;

import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

final class Sports {
    private static final Pattern SPORT=Pattern.compile(
        "(?iu)\\b(fu[ßs]s?ball|soccer|football|bundesliga|dfb.pokal|champions league|premier league|europa league|conference league|serie a|la liga|ligue 1|uefa|fifa|super league|tennis|atp|wta|formel 1|formula 1|motogp|nba|nfl|nhl|basketball|handball|eishockey|hockey|rugby|darts|biathlon|ski alpin|radsport|volleyball|boxen|ufc)\\b");
    private static final Pattern RECAP=Pattern.compile(
        "(?iu)\\b(wiederholung|re-?play|highlights?|zusammenfassung|rückblick|news|magazin|talk|doku|dokumentation|vorschau|analyse|best of|vorbericht|wh)\\b");
    private static final Pattern MATCH=Pattern.compile("(?iu)\\s+(?:vs?\\.?|gegen|[-–—:])\\s+|\\blive\\b");
    private static final Pattern CHANNEL=Pattern.compile("(?iu)sport|dazn|sky bundesliga|fußball|football|soccer|tennis|espn");
    final Content channel;
    final Content.Program program;
    Sports(Content c,Content.Program p){channel=c;program=p;}
    String key(){return program.start+"-"+program.title.toLowerCase(Locale.ROOT);}
    static long midnight(long now,ZoneId zone){
        return Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
    }
    static void collect(Map<String,Sports> results,Content c,List<Content.Program> entries,long now,long until){
        boolean sportChannel=CHANNEL.matcher(c.title).find();
        for(Content.Program p:entries){
            if(p.start<=0 || p.end<=now || p.end<=p.start || p.start>=until || RECAP.matcher(p.title).find())continue;
            String category=p.category.toLowerCase(Locale.ROOT);
            if(!SPORT.matcher(p.title).find() && !SPORT.matcher(category).find()
                && !(category.contains("sport") || sportChannel && MATCH.matcher(p.title).find()))continue;
            Sports event=new Sports(c,p);
            results.putIfAbsent(event.key(),event);
        }
    }
    static List<Sports> today(Provider provider,String url,List<Content> channels,long now){
        long until=midnight(now,ZoneId.systemDefault());
        Map<String,Sports> results=new LinkedHashMap<>();
        Guide guide=null;
        try{guide=provider.schedule(url);}catch(Exception unavailable){/* Try short listings below. */}
        if(guide!=null)for(Content c:channels){
            if(Thread.currentThread().isInterrupted())return Collections.emptyList();
            collect(results,c,guide.list(c),now,until);
        }
        // Some Xtream servers expose only per-channel listings. Bound requests on large playlists.
        if(results.isEmpty() && url.isEmpty() && provider.type==Provider.Type.XTREAM){
            int remaining=12;
            for(Content c:channels){
                if(Thread.currentThread().isInterrupted() || remaining==0)break;
                if(!CHANNEL.matcher(c.title).find())continue;
                remaining--;
                try{collect(results,c,provider.shortGuide(c,now),now,until);}
                catch(Exception unavailable){/* Other channels may still have data. */}
            }
        }
        List<Sports> sorted=new ArrayList<>(results.values());
        sorted.sort(Comparator.comparingLong(e->e.program.start));
        return sorted;
    }
}

package at.nightwave.iptv;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class Content {
    enum Kind { LIVE, MOVIE, SERIES, EPISODE }
    final Kind kind;
    final String id, title, group, image, url, epgId, description;
    final String year, rating, duration;
    final long added;
    int archiveDays;
    long creditsMs,openingMs,openingEndMs,providerDurationMs;
    final double score;
    static long timestamp(String value){
        try{
            long t=Long.parseLong(value);
            return t>100000000000L?t/1000:Math.max(t,0);
        }catch(NumberFormatException ignored){return 0;}
    }
    static double ratingValue(String value){
        try{
            double v=Double.parseDouble(clean(value).replace(',','.'));
            return v>0 && v<=10?v:0;
        }catch(NumberFormatException ignored){return 0;}
    }
    final int season, episode;
    Content(Kind kind, String id, String title, String group, String image, String url,
            String epgId, String description, String year, String rating, String duration, int season, int episode) {
        this(kind,id,title,group,image,url,epgId,description,year,rating,duration,season,episode,0);
    }
    Content(Kind kind, String id, String title, String group, String image, String url,
            String epgId, String description, String year, String rating, String duration, int season, int episode,long added) {
        this.added=added;this.score=ratingValue(rating);
        this.kind=kind; this.id=clean(id); this.title=clean(title).isEmpty()?"Ohne Titel":clean(title);
        this.group=clean(group).isEmpty()?"Sonstiges":clean(group); this.image=clean(image);
        this.url=clean(url); this.epgId=clean(epgId); this.description=clean(description);
        this.year=clean(year); this.rating=clean(rating); this.duration=clean(duration);
        this.season=season; this.episode=episode;
    }
    static String clean(String s) { return s==null?"":s.trim(); }
    String key() { return kind.name()+":"+id; }
    boolean matches(String q) { return (title+" "+group).toLowerCase(Locale.ROOT).contains(q.toLowerCase(Locale.ROOT)); }
    static final class Catalog {
        final List<Content> items = new ArrayList<>();
        String epgUrl = "";
        final List<String> warnings = new ArrayList<>();
    }
    static final class Details {
        String title="", image="", description="", year="", rating="", duration="";
        String cast="",genre="",age="",trailer="",director="";
        final List<Content> episodes=new ArrayList<>();
    }
    static final class Program {
        final String title,description,category;
        final long start,end;
        Program(String title,long start,long end,String description){
            this(title,start,end,description,"");
        }
        Program(String title,long start,long end,String description,String category){
            this.category=clean(category);
            this.title=clean(title);this.start=start;this.end=end;this.description=clean(description);
        }
        boolean current(long now){return start<=now && now<end;}
    }
}

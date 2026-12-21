package at.nightwave.iptv;

import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** Rolling XMLTV index. Keep only the next day and cap the number of records. */
final class Guide {
    private final Map<String,List<Content.Program>> data=new HashMap<>();
    private final Map<String,String> aliases=new HashMap<>();
    private long clock;
    private static String key(String s){return Content.clean(s).toLowerCase(Locale.ROOT);}
    private static final Pattern REGION=Pattern.compile("^(?:de|at|ch|uk|us)[ :|\\-]+");
    private static final Pattern QUALITY=Pattern.compile("\\s+(?:fhd|hd|sd|uhd|4k|hevc)$");
    private static final Pattern SYMBOLS=Pattern.compile("[^\\p{L}\\p{N}+]");
    private static String name(String s){
        String local=REGION.matcher(key(s)).replaceFirst("");
        return SYMBOLS.matcher(QUALITY.matcher(local).replaceFirst("")).replaceAll("");
    }
    List<Content.Program> list(Content item){
        String id=key(item.epgId);
        List<Content.Program> found=data.get(id);
        if(found==null)found=data.get(key(item.title));
        if(found==null)found=data.get(aliases.get(name(item.title)));
        return found==null?Collections.emptyList():found;
    }
    String lookup(Content item){return summary(list(item),clock);}
    static String label(long start,long end,String title){
        if(start<=0 || end<=start)return title;
        return AppTime.clock(start)+" – "+AppTime.clock(end)+"   "+title;
    }
    static String summary(List<Content.Program> entries,long now){
        String first="";
        for(Content.Program p:entries){
            if(p.end>0 && p.end<=now)continue;
            String line=label(p.start,p.end,p.title);
            if(p.current(now) || p.start==0){
                if(first.isEmpty())first=line;
            }else if(p.start>now)return (first.isEmpty()?"Danach   ":first+"\nDanach   ")+line;
        }
        return first;
    }
    // XMLTV repeats the same start/stop times across hundreds of channels.
    private static long timestamp(Map<String,Long> times,String value){
        String key=Content.clean(value);
        Long cached=times.get(key);
        if(cached!=null)return cached;
        long time=Provider.xmlTimestamp(key);
        if(times.size()<4096)times.put(key,time);
        return time;
    }
    static Guide parse(InputStream input,long now)throws Exception{
        Guide result=new Guide();result.clock=now;
        XmlPullParser x=Xml.newPullParser();x.setInput(input,null);
        String channel="",id="",title="",desc="",category="";
        long start=0,end=0;
        int event,records=0;
        Map<String,Long> times=new HashMap<>();
        while((event=x.next())!=XmlPullParser.END_DOCUMENT){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(event==XmlPullParser.END_TAG){
                if("channel".equals(x.getName()))channel="";
                if("programme".equals(x.getName())){
                    if(!id.isEmpty() && !title.isEmpty()){
                        List<Content.Program> entries=result.data.computeIfAbsent(id,k->new ArrayList<>());
                        if(entries.size()<60){
                            entries.add(new Content.Program(title,start,end,desc,category));
                            if(++records>=75000)break;
                        }
                    }
                    id="";
                }
            }
            if(event!=XmlPullParser.START_TAG)continue;
            switch(x.getName()){
                case "channel": channel=key(x.getAttributeValue(null,"id"));break;
                case "display-name":
                    if(!channel.isEmpty())result.aliases.putIfAbsent(name(x.nextText()),channel);
                    break;
                case "programme":
                    title="";desc="";category="";
                    start=timestamp(times,x.getAttributeValue(null,"start"));
                    end=timestamp(times,x.getAttributeValue(null,"stop"));
                    id=start>0 && start<now+86400000L && end>now && end>start?key(x.getAttributeValue(null,"channel")):"";
                    break;
                case "title":
                    if(!id.isEmpty() && title.isEmpty())title=x.nextText();
                    break;
                case "category":
                    if(!id.isEmpty() && category.length()<160)category+=" "+x.nextText();
                    break;
                case "desc":
                    if(!id.isEmpty()){
                        String raw=x.nextText();desc=raw.substring(0,Math.min(400,raw.length()));
                    }
                    break;
            }
        }
        for(List<Content.Program> list:result.data.values())list.sort(Comparator.comparingLong(p->p.start));
        return result;
    }
}

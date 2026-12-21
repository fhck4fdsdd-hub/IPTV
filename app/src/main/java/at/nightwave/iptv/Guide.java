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
            }else if(p.start>now)return (first.isEmpty()?Labels.get(R.string.nw_next):first+Labels.get(R.string.nw_next_alt))+line;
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
    void write(DataOutputStream out)throws IOException{
        out.writeLong(clock);
        out.writeInt(aliases.size());
        for(Map.Entry<String,String> alias:aliases.entrySet()){
            CatalogCodec.string(out,alias.getKey());CatalogCodec.string(out,alias.getValue());
        }
        out.writeInt(data.size());
        for(Map.Entry<String,List<Content.Program>> channel:data.entrySet()){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            CatalogCodec.string(out,channel.getKey());out.writeInt(channel.getValue().size());
            for(Content.Program p:channel.getValue()){
                out.writeLong(p.start);out.writeLong(p.end);CatalogCodec.string(out,p.title);
                CatalogCodec.string(out,p.description);CatalogCodec.string(out,p.category);
            }
        }
    }
    static Guide read(DataInputStream in,long now)throws IOException{
        long age=now-in.readLong();if(age<0||age>=1800000)throw new IOException();
        Guide guide=new Guide();guide.clock=now;
        int aliases=in.readInt();if(aliases<0||aliases>100000)throw new IOException();
        for(int i=0;i<aliases;i++)guide.aliases.put(CatalogCodec.string(in),CatalogCodec.string(in));
        int channels=in.readInt(),remaining=75000;
        if(channels<0||channels>remaining)throw new IOException();
        for(int i=0;i<channels;i++){
            String id=CatalogCodec.string(in);int size=in.readInt();
            if(size<0||size>60||(remaining-=size)<0)throw new IOException();
            List<Content.Program> list=new ArrayList<>(size);
            for(int j=0;j<size;j++){
                long start=in.readLong(),end=in.readLong();
                String title=CatalogCodec.string(in),desc=CatalogCodec.string(in),category=CatalogCodec.string(in);
                if(end>now)list.add(new Content.Program(title,start,end,desc,category));
            }
            if(!list.isEmpty())guide.data.put(id,list);
        }
        if(in.read()!=-1)throw new IOException();
        return guide;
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

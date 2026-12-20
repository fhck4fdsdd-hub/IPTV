package at.nightwave.iptv;

import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.util.*;
import java.text.SimpleDateFormat;

/** A single pass through the XMLTV feed populates every visible channel. */
final class Guide {
    private final Map<String,String> titles=new HashMap<>();
    private final Map<String,String> aliases=new HashMap<>();
    private static String key(String s){return Content.clean(s).toLowerCase(Locale.ROOT);}
    String lookup(Content item){
        String id=key(item.epgId);
        if(titles.containsKey(id))return titles.get(id);
        String name=key(item.title);
        return titles.getOrDefault(aliases.getOrDefault(name,name),"");
    }
    static String label(long start,long end,String title){
        if(start<=0 || end<=start)return title;
        SimpleDateFormat time=new SimpleDateFormat("HH:mm",Locale.GERMANY);
        return time.format(new Date(start))+" – "+time.format(new Date(end))+"   "+title;
    }
    static Guide parse(InputStream input,long now)throws Exception{
        Guide result=new Guide();
        XmlPullParser x=Xml.newPullParser();x.setInput(input,null);
        String channel="",id="";
        long start=0,end=0;
        int event;
        while((event=x.next())!=XmlPullParser.END_DOCUMENT){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(event==XmlPullParser.END_TAG){
                if("channel".equals(x.getName()))channel="";
                if("programme".equals(x.getName()))id="";
            }
            if(event!=XmlPullParser.START_TAG)continue;
            switch(x.getName()){
                case "channel": channel=key(x.getAttributeValue(null,"id"));break;
                case "display-name":
                    if(!channel.isEmpty())result.aliases.putIfAbsent(key(x.nextText()),channel);
                    break;
                case "programme":
                    start=Provider.xmlTimestamp(Content.clean(x.getAttributeValue(null,"start")));
                    end=Provider.xmlTimestamp(Content.clean(x.getAttributeValue(null,"stop")));
                    id=start>0 && start<=now && now<end?key(x.getAttributeValue(null,"channel")):"";
                    break;
                case "title":
                    if(!id.isEmpty())result.titles.putIfAbsent(id,label(start,end,x.nextText()));
                    break;
            }
        }
        return result;
    }
}

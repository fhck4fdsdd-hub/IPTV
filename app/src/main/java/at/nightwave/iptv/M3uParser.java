package at.nightwave.iptv;

import java.io.*;
import java.net.URI;
import java.util.*;
import java.util.regex.*;

final class M3uParser {
    static final Pattern ATTRIBUTE=Pattern.compile("([\\w-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s,]+))");
    static final Pattern EPISODE=Pattern.compile("(?i)^(.*?)\\s*[. _-]*S(\\d{1,2})\\s*E(\\d{1,3})(?:\\b.*)?$");
    static Map<String,String> attrs(String s) {
        Map<String,String> m=new HashMap<>();
        Matcher matcher=ATTRIBUTE.matcher(s);
        while(matcher.find()) m.put(matcher.group(1).toLowerCase(Locale.ROOT), matcher.group(2)!=null?matcher.group(2):matcher.group(3)!=null?matcher.group(3):matcher.group(4));
        return m;
    }
    static String resolve(String base, String url) {
        if (url==null || url.trim().isEmpty()) return "";
        try {
            URI u=new URI(url.trim());
            if(!u.isAbsolute() && base!=null && !base.isEmpty()) u=new URI(base).resolve(u);
            String scheme=u.getScheme();
            return ("http".equalsIgnoreCase(scheme)||"https".equalsIgnoreCase(scheme))&&u.getHost()!=null&&u.getUserInfo()==null?u.toString():"";
        } catch(Exception ignored) { return ""; }
    }
    static int titleComma(String line) {
        char quote=0;
        for(int i=0;i<line.length();i++) {
            char c=line.charAt(i);
            if(quote!=0) { if(c==quote) quote=0; }
            else if(c=='"'||c=='\'') quote=c;
            else if(c==',') return i;
        }
        return -1;
    }
    static Content.Catalog parse(Reader reader, String base) throws IOException { return parse(reader,base,Integer.MAX_VALUE); }
    // Keep at most one bounded line in memory, even for malformed playlists.
    static final class Lines {
        final Reader reader; final char[] chars=new char[8192]; int pos,len;
        Lines(Reader reader){this.reader=reader;}
        String next() throws IOException {
            StringBuilder line=new StringBuilder(160);boolean got=false;
            while(true){
                if(pos>=len){len=reader.read(chars);pos=0;if(len<0)return got?line.toString():null;if(len==0)continue;}
                char ch=chars[pos++];got=true;
                if(ch=='\n')return line.toString();
                if(line.length()>=65536)throw new IOException("Eine Zeile der M3U-Datei ist ungewöhnlich lang.");
                line.append(ch);
            }
        }
    }
    static int deviceEntryLimit() {
        long heap=Runtime.getRuntime().maxMemory();
        return (int)Math.max(20000, Math.min(350000,(heap-24L*1024*1024)/900));
    }
    static boolean memoryTight() {
        Runtime rt=Runtime.getRuntime();return rt.totalMemory()-rt.freeMemory()>rt.maxMemory()*0.76;
    }
    static Content.Catalog parse(Reader reader, String base,int maxEntries) throws IOException {
        Content.Catalog c=new Content.Catalog();
        Lines br=new Lines(reader);
        String line, title=null, groupOverride="",runtime="";
        Map<String,String> a=Collections.emptyMap();
        Set<String> seen=new HashSet<>();
        Map<String,String> groups=new HashMap<>();
        while((line=br.next())!=null) {
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Import abgebrochen.");
            line=line.trim().replace("\uFEFF","");
            if(line.isEmpty()) continue;
            if(line.startsWith("#EXTM3U")) {
                Map<String,String> h=attrs(line);
                String raw=h.getOrDefault("x-tvg-url",h.getOrDefault("url-tvg",""));
                c.epgUrl=resolve(base,raw.split(",")[0]);
            } else if(line.startsWith("#EXTINF:")) {
                int comma=titleComma(line);
                String meta=comma>=0?line.substring(0,comma):line;
                a=attrs(meta);
                int end=8;
                while(end<meta.length() && !Character.isWhitespace(meta.charAt(end)))end++;
                runtime=meta.substring(8,end);
                title=comma>=0?line.substring(comma+1).trim():a.getOrDefault("tvg-name","");
                if(title.isEmpty()) title=a.getOrDefault("tvg-name","Ohne Titel");
                groupOverride="";
            } else if(line.startsWith("#EXTGRP:")) {
                groupOverride=line.substring(8).trim();
            } else if(!line.startsWith("#") && title!=null) {
                String url=resolve(base,line); if(url.isEmpty()) { title=null; continue; }
                String group=a.getOrDefault("group-title",groupOverride);
                if(groups.size()<20000)group=groups.computeIfAbsent(group,k->k);
                String logo=resolve(base,a.getOrDefault("tvg-logo",""));
                String media=(group+" "+a.getOrDefault("type","")).toLowerCase(Locale.ROOT);
                String path=URI.create(url).getPath().toLowerCase(Locale.ROOT);
                Matcher e=EPISODE.matcher(title);
                boolean episode=e.matches();
                Content.Kind kind=episode||path.contains("/series/")||media.matches(".*(serie|series|tv show).*")?Content.Kind.EPISODE:
                    path.contains("/movie/")||media.matches(".*(movie|film|vod|kino).*")||path.matches(".*\\.(mp4|mkv|avi|mov|webm)$")?Content.Kind.MOVIE:Content.Kind.LIVE;
                int s=episode?Integer.parseInt(e.group(2)):0, n=episode?Integer.parseInt(e.group(3)):0;
                String id=url;
                if(seen.add(url)) {
                    if(c.items.size()>=maxEntries||(c.items.size()>0&&c.items.size()%512==0&&memoryTight())) {
                        c.warnings.add("Speichergrenze des Geräts erreicht. "+c.items.size()+" Einträge geladen; die Liste ist nicht vollständig.");
                        break;
                    }
                    String length="";
                    if(kind==Content.Kind.EPISODE && runtime.matches("[0-9]{1,5}(\\.[0-9]+)?")){
                        int sec=(int)Double.parseDouble(runtime);
                        if(sec>0 && sec<86400)length=String.format(Locale.ROOT,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60);
                    }
                    c.items.add(new Content(kind,id,title,group,logo,url,a.getOrDefault("tvg-id",""),"", "",a.getOrDefault("rating",""),length,s,n,Content.timestamp(a.get("added"))));
                }
                title=null;
            }
        }
        return c;
    }
    static String seriesName(Content item) {
        Matcher m=EPISODE.matcher(item.title);
        return m.matches()&&!m.group(1).trim().isEmpty()?m.group(1).trim():item.title;
    }
}
